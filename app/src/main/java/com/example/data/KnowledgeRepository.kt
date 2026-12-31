package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.example.markdown.MarkdownParser
import com.example.search.FullTextSearchEngine
import com.example.search.FullTextSearchResult
import com.example.search.SearchExecutionResult
import com.example.search.SearchSort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

sealed class DocumentReadResult {
    data class Success(val content: String, val warningMessage: String? = null) : DocumentReadResult()
}

class KnowledgeRepository(
    private val context: Context,
    private val dao: DraftpadDao,
) {
    private val docsDir: File = File(context.filesDir, "documents").apply { mkdirs() }
    private val writeMutex = Mutex()
    @Volatile
    private var tasksSyncedThisSession = false
    @Volatile
    var onLocalDataChanged: (() -> Unit)? = null

    private fun notifyLocalChanged() {
        onLocalDataChanged?.invoke()
    }

    val allNotes: Flow<List<NoteEntity>> = dao.observeAllNotes()
    val allLinks: Flow<List<WikiLinkEntity>> = dao.observeAllLinks()
    val allNoteTags: Flow<List<NoteTagEntity>> = dao.observeAllNoteTags()

    val customTemplates: Flow<List<NoteTemplate>> = dao.observeAllTemplates().map { entities ->
        entities.map { it.toDomainTemplate() }
    }

    val allTasksWithNotes: Flow<List<TaskWithNote>> = combine(
        dao.observeAllTasks(),
        allNotes,
    ) { tasks, notes ->
        val notesById = notes.associateBy { it.id }
        tasks.mapNotNull { task ->
            val note = notesById[task.noteId] ?: return@mapNotNull null
            TaskWithNote(
                id = task.id,
                noteId = note.id,
                noteTitle = note.title,
                collection = note.collection,
                lineIndex = task.lineIndex,
                text = task.text,
                isDone = task.isDone,
                indentLevel = task.indentLevel,
            )
        }
    }

    val notesWithStats: Flow<List<NoteWithStats>> = combine(
        allNotes,
        allLinks,
        allNoteTags,
    ) { notes, links, tags ->
        val tagsByDoc = tags.groupBy({ it.docId }, { it.tagPath })
        val outgoingByDoc = links.groupBy { it.sourceDocId }
        val notesById = notes.associateBy { it.id }
        val backlinkCounts = mutableMapOf<String, Int>()
        for (link in links) {
            val resolvedId = link.resolvedTargetDocId
                ?: notes.firstOrNull { it.titleLower == link.targetTitleLower }?.id
            if (resolvedId != null && resolvedId in notesById && resolvedId != link.sourceDocId) {
                backlinkCounts[resolvedId] = (backlinkCounts[resolvedId] ?: 0) + 1
            }
        }
        notes.map { note ->
            NoteWithStats(
                note = note,
                backlinkCount = backlinkCounts[note.id] ?: 0,
                outgoingCount = outgoingByDoc[note.id]?.size ?: 0,
                tags = tagsByDoc[note.id].orEmpty().sorted(),
            )
        }
    }

    fun observeBacklinksFor(noteId: String, title: String): Flow<List<BacklinkItem>> =
        combine(
            dao.observeBacklinks(noteId, title.trim().lowercase()),
            allNotes,
        ) { links, notes ->
            val byId = notes.associateBy { it.id }
            links
                .filter { it.sourceDocId != noteId }
                .mapNotNull { link ->
                    val source = byId[link.sourceDocId] ?: return@mapNotNull null
                    BacklinkItem(
                        sourceDocId = source.id,
                        sourceTitle = source.title,
                        collection = source.collection,
                        snippet = link.snippet,
                    )
                }
                .distinctBy { it.sourceDocId to it.snippet }
        }

    fun observeOutgoingLinksFor(noteId: String): Flow<List<OutgoingLinkItem>> =
        combine(
            dao.observeOutgoingLinks(noteId),
            allNotes,
        ) { links, notes ->
            val byTitle = notes.associateBy { it.titleLower }
            links.map { link ->
                OutgoingLinkItem(
                    targetTitle = link.targetTitleRaw,
                    resolvedDocId = link.resolvedTargetDocId ?: byTitle[link.targetTitleLower]?.id,
                    snippet = link.snippet,
                )
            }.distinctBy { it.targetTitle.lowercase() }
        }

    suspend fun seedStarterWikiIfEmpty() = withContext(Dispatchers.IO) {
        if (dao.countNotes() > 0) return@withContext
        val now = System.currentTimeMillis()
        createNoteInternal(
            title = StarterWikiContent.releaseTitle,
            content = StarterWikiContent.releaseBody,
            collection = StarterWikiContent.releaseCollection,
            pinned = false,
            timestamp = now - 7_200_000L,
        )
        createNoteInternal(
            title = StarterWikiContent.guideTitle,
            content = StarterWikiContent.guideBody,
            collection = StarterWikiContent.guideCollection,
            pinned = false,
            timestamp = now - 3_600_000L,
        )
        createNoteInternal(
            title = StarterWikiContent.welcomeTitle,
            content = StarterWikiContent.welcomeBody,
            collection = StarterWikiContent.welcomeCollection,
            pinned = true,
            timestamp = now,
        )
        // Second pass ensures all cross-links between starter notes resolve cleanly
        reResolveAllLinks()
        ensureFtsIndexSynced()
    }

    suspend fun ensureFtsIndexSynced() = withContext(Dispatchers.IO) {
        val allNotes = dao.getAllNotesOnce()
        val ftsIds = dao.getAllFtsNoteIds().toSet()
        val noteIds = allNotes.map { it.id }.toSet()

        // Remove stale entries for deleted notes
        for (staleId in ftsIds) {
            if (staleId !in noteIds) {
                dao.deleteFtsByNoteId(staleId)
            }
        }
        // Index any note missing from notes_fts (e.g. immediately after v1 -> v2 migration)
        for (note in allNotes) {
            if (note.id !in ftsIds) {
                val body = readLocalFile(note.fileName)
                val tags = dao.getTagsForDoc(note.id).map { it.tagPath }
                upsertFtsEntry(note, body, tags)
            }
        }
    }

    suspend fun ensureTasksIndexSynced() = withContext(Dispatchers.IO) {
        if (tasksSyncedThisSession) return@withContext
        val allNotes = dao.getAllNotesOnce()
        for (note in allNotes) {
            val body = readLocalFile(note.fileName)
            val parsed = MarkdownParser.parse(body)
            val existingTasks = dao.getTasksForDoc(note.id)
            if (note.taskTotal != parsed.stats.taskTotal ||
                note.taskDone != parsed.stats.taskDone ||
                existingTasks.size != parsed.tasks.size
            ) {
                if (note.taskTotal != parsed.stats.taskTotal || note.taskDone != parsed.stats.taskDone) {
                    dao.updateNote(
                        note.copy(
                            taskTotal = parsed.stats.taskTotal,
                            taskDone = parsed.stats.taskDone,
                        )
                    )
                }
                indexTasks(note.id, parsed.tasks)
            }
        }
        tasksSyncedThisSession = true
    }

    suspend fun toggleTaskInNote(noteId: String, lineIndex: Int): Boolean = withContext(Dispatchers.IO) {
        val note = dao.getNoteById(noteId) ?: return@withContext false
        val current = readLocalFile(note.fileName)
        val toggled = MarkdownParser.toggleTaskAtLine(current, lineIndex)
        if (toggled == current) return@withContext false
        saveNoteContent(noteId, note.title, toggled, updateLinksOnRename = false)
        true
    }

    suspend fun fullTextSearch(
        rawQuery: String,
        collectionFilter: String? = null,
        tagFilter: String? = null,
        pinnedOnly: Boolean = false,
        deviceOnly: Boolean = false,
        sort: SearchSort = SearchSort.RELEVANCE,
        maxSnippetsPerNote: Int = 3,
    ): SearchExecutionResult = withContext(Dispatchers.IO) {
        val parsed = FullTextSearchEngine.parseQuery(rawQuery)
        val hasAnyFilter = parsed.hasAnyCriteria ||
            collectionFilter != null ||
            tagFilter != null ||
            pinnedOnly ||
            deviceOnly
        if (!hasAnyFilter) {
            return@withContext SearchExecutionResult(parsed = parsed, items = emptyList(), totalMatches = 0)
        }

        val allStats = notesWithStats.first()
        val statsById = allStats.associateBy { it.note.id }

        val candidateBodies: Map<String, String> = if (parsed.hasTextCriteria) {
            val ftsQuery = FullTextSearchEngine.buildFtsMatchQuery(parsed)
            val ftsMatchedIds = if (ftsQuery != null) {
                runCatching { dao.searchFtsNoteIds(ftsQuery) }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            val entries = if (ftsMatchedIds.isNotEmpty()) {
                // Use FTS4 prefetch results when present; verify exact phrases/exclusions in Kotlin
                dao.getFtsEntriesByNoteIds(ftsMatchedIds)
            } else {
                // Fallback scan for symbol-only, mid-word substring, or punctuation queries
                dao.getAllFtsEntries()
            }
            entries.associate { it.noteId to it.body }
        } else {
            emptyMap()
        }

        val results = mutableListOf<FullTextSearchResult>()
        if (parsed.hasTextCriteria) {
            for ((noteId, body) in candidateBodies) {
                val stats = statsById[noteId] ?: continue
                val evaluated = FullTextSearchEngine.evaluateCandidate(
                    note = stats,
                    body = body,
                    parsed = parsed,
                    effectiveCollection = collectionFilter,
                    effectiveTag = tagFilter,
                    effectivePinnedOnly = pinnedOnly,
                    effectiveDeviceOnly = deviceOnly,
                    maxSnippets = maxSnippetsPerNote,
                )
                if (evaluated != null) results.add(evaluated)
            }
        } else {
            // Filter-only or exclusion-only queries evaluate all notes
            val allBodies = if (parsed.hasExclusionCriteria) {
                dao.getAllFtsEntries().associate { it.noteId to it.body }
            } else {
                emptyMap()
            }
            for (stats in allStats) {
                val body = allBodies[stats.note.id] ?: ""
                val evaluated = FullTextSearchEngine.evaluateCandidate(
                    note = stats,
                    body = body,
                    parsed = parsed,
                    effectiveCollection = collectionFilter,
                    effectiveTag = tagFilter,
                    effectivePinnedOnly = pinnedOnly,
                    effectiveDeviceOnly = deviceOnly,
                    maxSnippets = maxSnippetsPerNote,
                )
                if (evaluated != null) results.add(evaluated)
            }
        }

        val sorted = when (sort) {
            SearchSort.RELEVANCE -> results.sortedWith(
                compareByDescending<FullTextSearchResult> { it.score }
                    .thenByDescending { it.note.note.isPinned }
                    .thenByDescending { it.note.note.updatedAt }
            )
            SearchSort.RECENT -> results.sortedWith(
                compareByDescending<FullTextSearchResult> { it.note.note.updatedAt }
                    .thenByDescending { it.score }
            )
        }
        val totalMatches = sorted.sumOf { it.matchCount }
        SearchExecutionResult(parsed = parsed, items = sorted, totalMatches = totalMatches)
    }

    suspend fun createNote(
        title: String,
        content: String = "",
        collection: String = "Inbox",
        pinned: Boolean = false,
    ): NoteEntity = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            createNoteUnlocked(title, content, collection, pinned)
        }
    }

    private suspend fun createNoteUnlocked(
        title: String,
        content: String = "",
        collection: String = "Inbox",
        pinned: Boolean = false,
    ): NoteEntity {
        val uniqueTitle = ensureUniqueTitle(title.trim().ifEmpty { "Untitled Note" })
        val resolvedContent = if (content.isBlank()) "# $uniqueTitle\n\n" else content
        return createNoteInternal(uniqueTitle, resolvedContent, collection.ifBlank { "Inbox" }, pinned)
    }

    suspend fun createNoteFromTemplate(
        template: NoteTemplate,
        defaultCollection: String,
        nowMs: Long = System.currentTimeMillis(),
    ): NoteEntity = withContext(Dispatchers.IO) {
        val rendered = TemplateEngine.renderNote(
            template = template,
            defaultCollection = defaultCollection,
            nowMs = nowMs,
        )
        writeMutex.withLock {
            createNoteUnlocked(
                title = rendered.title,
                content = rendered.content,
                collection = rendered.collection,
            )
        }
    }

    suspend fun saveCustomTemplate(
        existingId: String? = null,
        name: String,
        description: String,
        defaultTitle: String,
        collection: String,
        content: String,
    ): CustomTemplateEntity = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val existing = existingId?.let { dao.getTemplateById(it) }
        val cleanName = name.trim().take(TemplateEngine.MAX_NAME_LENGTH)
        val cleanTitle = defaultTitle.trim().ifEmpty { cleanName.ifEmpty { "Untitled Note" } }
        val id = existing?.id ?: UUID.randomUUID().toString()
        val entity = CustomTemplateEntity(
            id = id,
            name = cleanName,
            description = description.trim(),
            defaultTitle = cleanTitle,
            collection = collection.trim().ifEmpty { "Inbox" },
            content = content,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            syncId = existing?.syncId?.ifBlank { existing.id } ?: id,
            isConflictCopy = existing?.isConflictCopy ?: false,
        )
        dao.upsertTemplate(entity)
        dao.deleteTombstone(SyncEntityType.TEMPLATE, entity.syncId)
        notifyLocalChanged()
        entity
    }

    suspend fun duplicateTemplateAsCustom(source: NoteTemplate): CustomTemplateEntity =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val existingNames = dao.getAllTemplatesOnce().map { it.name.lowercase() }.toSet()
            val baseName = "${source.name.trim()} Copy"
            var candidate = baseName
            var n = 2
            while (candidate.lowercase() in existingNames) {
                candidate = "$baseName $n"
                n++
            }
            val newId = UUID.randomUUID().toString()
            val entity = CustomTemplateEntity(
                id = newId,
                name = candidate.take(TemplateEngine.MAX_NAME_LENGTH),
                description = source.description,
                defaultTitle = source.defaultTitle,
                collection = source.collection.ifBlank { "Inbox" },
                content = source.content,
                createdAt = now,
                updatedAt = now,
                syncId = newId,
            )
            dao.upsertTemplate(entity)
            notifyLocalChanged()
            entity
        }

    suspend fun deleteCustomTemplate(id: String): CustomTemplateEntity? = withContext(Dispatchers.IO) {
        val existing = dao.getTemplateById(id) ?: return@withContext null
        val sid = existing.syncId.ifBlank { existing.id }
        dao.deleteTemplateById(id)
        dao.upsertTombstone(
            SyncTombstoneEntity(
                entityType = SyncEntityType.TEMPLATE,
                syncId = sid,
                deletedAt = System.currentTimeMillis(),
            )
        )
        notifyLocalChanged()
        existing
    }

    suspend fun restoreCustomTemplate(entity: CustomTemplateEntity) = withContext(Dispatchers.IO) {
        val sid = entity.syncId.ifBlank { entity.id }
        dao.upsertTemplate(entity.copy(syncId = sid, updatedAt = System.currentTimeMillis()))
        dao.deleteTombstone(SyncEntityType.TEMPLATE, sid)
        notifyLocalChanged()
    }

    private fun CustomTemplateEntity.toDomainTemplate(): NoteTemplate = NoteTemplate(
        id = id,
        name = name,
        description = description,
        collection = collection,
        defaultTitle = defaultTitle,
        content = content,
        isBuiltIn = false,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    private suspend fun createNoteInternal(
        title: String,
        content: String,
        collection: String,
        pinned: Boolean,
        externalUri: String? = null,
        sourceType: String = SourceType.INTERNAL,
        timestamp: Long = System.currentTimeMillis(),
        notifySync: Boolean = true,
    ): NoteEntity {
        val id = UUID.randomUUID().toString()
        val fileName = "${sanitizeFileName(title)}_${id.take(6)}.md"
        writeLocalFile(fileName, content)

        val parsed = MarkdownParser.parse(content)
        val note = NoteEntity(
            id = id,
            title = title,
            titleLower = title.lowercase(),
            fileName = fileName,
            collection = collection,
            externalUri = externalUri,
            sourceType = sourceType,
            isPinned = pinned,
            snippet = MarkdownParser.extractSnippet(content),
            wordCount = parsed.stats.words,
            charCount = parsed.stats.characters,
            taskTotal = parsed.stats.taskTotal,
            taskDone = parsed.stats.taskDone,
            createdAt = timestamp,
            updatedAt = timestamp,
            syncId = id,
            isConflictCopy = false,
        )
        dao.upsertNote(note)
        indexLinksAndTags(note, parsed)
        upsertFtsEntry(note, content, parsed.tags)
        dao.resolveLinksForTitle(note.titleLower, note.id)
        if (notifySync) notifyLocalChanged()
        return note
    }

    suspend fun openOrCreateDailyNote(): NoteEntity = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val existing = dao.getNoteByTitleLower(today.lowercase())
            if (existing != null) return@withLock existing
            createNoteInternal(
                title = today,
                content = StarterWikiContent.dailyNoteContent(today),
                collection = "Journal",
                pinned = false,
            )
        }
    }

    suspend fun openOrCreateByWikiTitle(title: String, defaultCollection: String): Pair<NoteEntity, Boolean> =
        withContext(Dispatchers.IO) {
            writeMutex.withLock {
                val clean = title.trim()
                val existing = dao.getNoteByTitleLower(clean.lowercase())
                if (existing != null) return@withLock existing to false
                val created = createNoteInternal(
                    title = clean,
                    content = "# $clean\n\nCreated from a wiki link.\n\n",
                    collection = defaultCollection.ifBlank { "Inbox" },
                    pinned = false,
                )
                created to true
            }
        }

    suspend fun readNoteContent(note: NoteEntity): DocumentReadResult = withContext(Dispatchers.IO) {
        val cached = readLocalFile(note.fileName)
        if (note.sourceType == SourceType.LINKED_DEVICE && !note.externalUri.isNullOrBlank()) {
            val uri = Uri.parse(note.externalUri)
            try {
                val externalText = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                    it.readText()
                }
                if (externalText != null) {
                    writeLocalFile(note.fileName, externalText)
                    return@withContext DocumentReadResult.Success(externalText)
                }
            } catch (_: Exception) {
                return@withContext DocumentReadResult.Success(
                    content = cached,
                    warningMessage = "External file unavailable — showing your cached local copy. Save a copy to keep changes safely.",
                )
            }
        }
        DocumentReadResult.Success(cached)
    }

    suspend fun saveNoteContent(
        noteId: String,
        newTitle: String,
        newContent: String,
        updateLinksOnRename: Boolean = true,
    ): NoteEntity? = withContext(Dispatchers.IO) {
        writeMutex.withLock {
        val current = dao.getNoteById(noteId) ?: return@withLock null
        val sanitizedTitle = newTitle.trim().ifEmpty { current.title }
        val titleChanged = !sanitizedTitle.equals(current.title, ignoreCase = false)

        writeLocalFile(current.fileName, newContent)

        // If linked to an external SAF device file, write back best-effort
        if (current.sourceType == SourceType.LINKED_DEVICE && !current.externalUri.isNullOrBlank()) {
            try {
                val uri = Uri.parse(current.externalUri)
                context.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use {
                    it.write(newContent)
                }
            } catch (_: Exception) {
                // Local cache copy is safely preserved
            }
        }

        val parsed = MarkdownParser.parse(newContent)
        val updated = current.copy(
            title = sanitizedTitle,
            titleLower = sanitizedTitle.lowercase(),
            snippet = MarkdownParser.extractSnippet(newContent),
            wordCount = parsed.stats.words,
            charCount = parsed.stats.characters,
            taskTotal = parsed.stats.taskTotal,
            taskDone = parsed.stats.taskDone,
            updatedAt = System.currentTimeMillis(),
        )
        dao.upsertNote(updated)
        indexLinksAndTags(updated, parsed)
        upsertFtsEntry(updated, newContent, parsed.tags)

        if (titleChanged) {
            dao.resolveLinksForTitle(updated.titleLower, updated.id)
            if (updateLinksOnRename) {
                propagateRenameLinks(oldTitle = current.title, newTitle = updated.title, excludeDocId = updated.id)
            } else {
                reResolveAllLinks()
            }
        }
        notifyLocalChanged()
        updated
        }
    }

    private suspend fun propagateRenameLinks(oldTitle: String, newTitle: String, excludeDocId: String) {
        val others = dao.getAllNotesOnce().filter { it.id != excludeDocId }
        for (other in others) {
            val content = readLocalFile(other.fileName)
            val (rewritten, changed) = MarkdownParser.rewriteWikiLinks(content, oldTitle, newTitle)
            if (changed) {
                writeLocalFile(other.fileName, rewritten)
                val parsed = MarkdownParser.parse(rewritten)
                val updatedOther = other.copy(
                    snippet = MarkdownParser.extractSnippet(rewritten),
                    wordCount = parsed.stats.words,
                    charCount = parsed.stats.characters,
                    taskTotal = parsed.stats.taskTotal,
                    taskDone = parsed.stats.taskDone,
                )
                dao.upsertNote(updatedOther)
                indexLinksAndTags(updatedOther, parsed)
                upsertFtsEntry(updatedOther, rewritten, parsed.tags)
            }
        }
        reResolveAllLinks()
    }

    suspend fun findUnlinkedMentions(noteId: String, title: String): List<UnlinkedMention> =
        withContext(Dispatchers.IO) {
            if (title.trim().length < 3) return@withContext emptyList()
            val all = dao.getAllNotesOnce()
            val results = mutableListOf<UnlinkedMention>()
            for (other in all) {
                if (other.id == noteId) continue
                val text = readLocalFile(other.fileName)
                val snippet = MarkdownParser.hasUnlinkedMention(text, title)
                if (snippet != null) {
                    results.add(
                        UnlinkedMention(
                            sourceDocId = other.id,
                            sourceTitle = other.title,
                            collection = other.collection,
                            snippet = snippet,
                        )
                    )
                }
            }
            results
        }

    suspend fun convertUnlinkedMentionToLink(sourceDocId: String, targetTitle: String): Boolean =
        withContext(Dispatchers.IO) {
            val source = dao.getNoteById(sourceDocId) ?: return@withContext false
            val text = readLocalFile(source.fileName)
            val updatedText = MarkdownParser.convertFirstUnlinkedMention(text, targetTitle)
            if (updatedText == text) return@withContext false
            saveNoteContent(sourceDocId, source.title, updatedText, updateLinksOnRename = false)
            true
        }

    suspend fun importFromSafUri(
        uri: Uri,
        linkInPlace: Boolean,
        collection: String,
    ): NoteEntity = withContext(Dispatchers.IO) {
        if (linkInPlace) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            } catch (_: Exception) {
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                } catch (_: Exception) {
                    // Provider does not grant persistable permissions; still read content safely
                }
            }
        }
        val displayName = resolveDisplayName(uri) ?: "Imported Note.md"
        val baseTitle = displayName
            .removeSuffix(".markdown")
            .removeSuffix(".md")
            .removeSuffix(".txt")
            .trim()
            .ifEmpty { "Imported Note" }
        val uniqueTitle = ensureUniqueTitle(baseTitle)
        val content = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
            it.readText()
        }.orEmpty()
        createNoteInternal(
            title = uniqueTitle,
            content = content,
            collection = collection.ifBlank { "Inbox" },
            pinned = false,
            externalUri = if (linkInPlace) uri.toString() else null,
            sourceType = if (linkInPlace) SourceType.LINKED_DEVICE else SourceType.INTERNAL,
        )
    }

    suspend fun relinkExternalUri(noteId: String, uri: Uri): NoteEntity? = withContext(Dispatchers.IO) {
        val note = dao.getNoteById(noteId) ?: return@withContext null
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        } catch (_: Exception) {
            // Best effort
        }
        val updated = note.copy(externalUri = uri.toString(), sourceType = SourceType.LINKED_DEVICE)
        dao.upsertNote(updated)
        updated
    }

    suspend fun detachToInternalCopy(noteId: String): NoteEntity? = withContext(Dispatchers.IO) {
        val note = dao.getNoteById(noteId) ?: return@withContext null
        val updated = note.copy(externalUri = null, sourceType = SourceType.INTERNAL)
        dao.upsertNote(updated)
        updated
    }

    suspend fun togglePin(noteId: String) = withContext(Dispatchers.IO) {
        val note = dao.getNoteById(noteId) ?: return@withContext
        dao.updateNote(note.copy(isPinned = !note.isPinned, updatedAt = System.currentTimeMillis()))
        notifyLocalChanged()
    }

    suspend fun moveToCollection(noteId: String, collection: String) = withContext(Dispatchers.IO) {
        val note = dao.getNoteById(noteId) ?: return@withContext
        val updated = note.copy(
            collection = collection.trim().ifEmpty { "Inbox" },
            updatedAt = System.currentTimeMillis(),
        )
        dao.updateNote(updated)
        val body = readLocalFile(updated.fileName)
        val tags = dao.getTagsForDoc(updated.id).map { it.tagPath }
        upsertFtsEntry(updated, body, tags)
        notifyLocalChanged()
    }

    suspend fun duplicateNote(noteId: String): NoteEntity? = withContext(Dispatchers.IO) {
        val note = dao.getNoteById(noteId) ?: return@withContext null
        val content = readLocalFile(note.fileName)
        createNote(
            title = "${note.title} Copy",
            content = content,
            collection = note.collection,
            pinned = false,
        )
    }

    suspend fun deleteNote(noteId: String): Pair<NoteEntity, String>? = withContext(Dispatchers.IO) {
        val note = dao.getNoteById(noteId) ?: return@withContext null
        val backupContent = readLocalFile(note.fileName)
        val sid = note.syncId.ifBlank { note.id }
        dao.unresolveLinksToDoc(noteId)
        dao.deleteFtsByNoteId(noteId)
        dao.deleteNoteById(noteId)
        File(docsDir, note.fileName).delete()
        dao.upsertTombstone(
            SyncTombstoneEntity(
                entityType = SyncEntityType.NOTE,
                syncId = sid,
                deletedAt = System.currentTimeMillis(),
            )
        )
        notifyLocalChanged()
        note to backupContent
    }

    suspend fun restoreNote(note: NoteEntity, content: String) = withContext(Dispatchers.IO) {
        writeLocalFile(note.fileName, content)
        val parsed = MarkdownParser.parse(content)
        val sid = note.syncId.ifBlank { note.id }
        val hydrated = note.copy(
            taskTotal = parsed.stats.taskTotal,
            taskDone = parsed.stats.taskDone,
            syncId = sid,
            updatedAt = System.currentTimeMillis(),
        )
        dao.upsertNote(hydrated)
        dao.deleteTombstone(SyncEntityType.NOTE, sid)
        indexLinksAndTags(hydrated, parsed)
        upsertFtsEntry(hydrated, content, parsed.tags)
        dao.resolveLinksForTitle(hydrated.titleLower, hydrated.id)
        notifyLocalChanged()
    }

    suspend fun getNoteById(id: String): NoteEntity? = withContext(Dispatchers.IO) {
        dao.getNoteById(id)
    }

    suspend fun getAllNoteTitles(): List<String> = withContext(Dispatchers.IO) {
        dao.getAllNotesOnce().map { it.title }
    }

    suspend fun getAllNotesForBackup(): List<VaultNoteRecord> = withContext(Dispatchers.IO) {
        dao.getAllNotesOnce().map { note ->
            VaultNoteRecord(
                title = note.title,
                collection = note.collection,
                content = readLocalFile(note.fileName),
                isPinned = note.isPinned,
                createdAt = note.createdAt,
                updatedAt = note.updatedAt,
            )
        }
    }

    suspend fun getAllTemplateNamesLower(): Set<String> = withContext(Dispatchers.IO) {
        dao.getAllTemplatesOnce().map { it.name.trim().lowercase() }.toSet()
    }

    suspend fun getAllTemplatesForBackup(): List<VaultTemplateRecord> = withContext(Dispatchers.IO) {
        dao.getAllTemplatesOnce().map { template ->
            VaultTemplateRecord(
                name = template.name,
                description = template.description,
                defaultTitle = template.defaultTitle,
                collection = template.collection,
                content = template.content,
                createdAt = template.createdAt,
                updatedAt = template.updatedAt,
            )
        }
    }

    suspend fun restoreVaultTemplates(
        entries: List<VaultTemplateRecord>,
        policy: ConflictPolicy,
    ): TemplateRestoreSummary = withContext(Dispatchers.IO) {
        val existingByName = dao.getAllTemplatesOnce()
            .associateBy { it.name.trim().lowercase() }
            .toMutableMap()

        var added = 0
        var replaced = 0
        var skipped = 0

        for (entry in entries) {
            val cleanName = entry.name.trim().take(TemplateEngine.MAX_NAME_LENGTH).ifEmpty { "Imported Template" }
            val cleanCol = entry.collection.trim().ifEmpty { "Inbox" }
            val cleanTitle = entry.defaultTitle.trim().ifEmpty { cleanName }
            val existing = existingByName[cleanName.lowercase()]

            if (existing == null) {
                val created = CustomTemplateEntity(
                    id = UUID.randomUUID().toString(),
                    name = cleanName,
                    description = entry.description.trim(),
                    defaultTitle = cleanTitle,
                    collection = cleanCol,
                    content = entry.content,
                    createdAt = entry.createdAt.coerceAtLeast(1L),
                    updatedAt = entry.updatedAt.coerceAtLeast(1L),
                )
                dao.upsertTemplate(created)
                existingByName[cleanName.lowercase()] = created
                added++
            } else {
                when (policy) {
                    ConflictPolicy.SKIP -> skipped++
                    ConflictPolicy.KEEP_BOTH -> {
                        val base = "$cleanName (Imported)"
                        val uniqueName = ensureUniqueTitleFromSet(base, existingByName.keys)
                            .take(TemplateEngine.MAX_NAME_LENGTH)
                        val created = CustomTemplateEntity(
                            id = UUID.randomUUID().toString(),
                            name = uniqueName,
                            description = entry.description.trim(),
                            defaultTitle = cleanTitle,
                            collection = cleanCol,
                            content = entry.content,
                            createdAt = entry.createdAt.coerceAtLeast(1L),
                            updatedAt = entry.updatedAt.coerceAtLeast(1L),
                        )
                        dao.upsertTemplate(created)
                        existingByName[uniqueName.lowercase()] = created
                        added++
                    }
                    ConflictPolicy.REPLACE -> {
                        val updated = existing.copy(
                            name = cleanName,
                            description = entry.description.trim(),
                            defaultTitle = cleanTitle,
                            collection = cleanCol,
                            content = entry.content,
                            updatedAt = entry.updatedAt.coerceAtLeast(System.currentTimeMillis()),
                        )
                        dao.upsertTemplate(updated)
                        existingByName[cleanName.lowercase()] = updated
                        replaced++
                    }
                }
            }
        }
        TemplateRestoreSummary(addedCount = added, replacedCount = replaced, skippedCount = skipped)
    }

    suspend fun isAttachmentReferencedByAnyNote(fileName: String): Boolean = withContext(Dispatchers.IO) {
        val target = "attachment://$fileName"
        dao.getAllNotesOnce().any { note ->
            readLocalFile(note.fileName).contains(target, ignoreCase = false)
        }
    }

    // ---- Sync engine helpers (do NOT trigger onLocalDataChanged to prevent sync loops) ----

    suspend fun getAllNotesForSync(): List<Pair<NoteEntity, String>> = withContext(Dispatchers.IO) {
        dao.getAllNotesOnce().map { note ->
            val ensuredSyncId = if (note.syncId.isBlank()) {
                val fixed = note.copy(syncId = note.id)
                dao.updateNote(fixed)
                fixed
            } else note
            ensuredSyncId to readLocalFile(ensuredSyncId.fileName)
        }
    }

    suspend fun getAllTemplatesForSync(): List<CustomTemplateEntity> = withContext(Dispatchers.IO) {
        dao.getAllTemplatesOnce().map { template ->
            if (template.syncId.isBlank()) {
                val fixed = template.copy(syncId = template.id)
                dao.upsertTemplate(fixed)
                fixed
            } else template
        }
    }

    suspend fun upsertSyncedNote(
        syncId: String,
        title: String,
        collection: String,
        content: String,
        isPinned: Boolean,
        createdAt: Long,
        updatedAt: Long,
        isConflictCopy: Boolean = false,
    ): NoteEntity = withContext(Dispatchers.IO) {
        writeMutex.withLock {
        val existing = dao.getNoteBySyncId(syncId)
        val cleanTitle = title.trim().ifEmpty { "Untitled Note" }
        val cleanCol = collection.trim().ifEmpty { "Inbox" }
        val parsed = MarkdownParser.parse(content)
        if (existing == null) {
            val allTitles = dao.getAllNotesOnce().map { it.titleLower }.toSet()
            val uniqueTitle = if (cleanTitle.lowercase() in allTitles) {
                ensureUniqueTitleFromSet("$cleanTitle (Sync)", allTitles)
            } else cleanTitle
            val id = if (syncId.matches(Regex("^[a-zA-Z0-9_\\-]{1,128}$")) && dao.getNoteById(syncId) == null) {
                syncId
            } else UUID.randomUUID().toString()
            val fileName = "${sanitizeFileName(uniqueTitle)}_${id.take(6)}.md"
            writeLocalFile(fileName, content)
            val created = NoteEntity(
                id = id,
                title = uniqueTitle,
                titleLower = uniqueTitle.lowercase(),
                fileName = fileName,
                collection = cleanCol,
                sourceType = SourceType.INTERNAL,
                isPinned = isPinned,
                snippet = MarkdownParser.extractSnippet(content),
                wordCount = parsed.stats.words,
                charCount = parsed.stats.characters,
                taskTotal = parsed.stats.taskTotal,
                taskDone = parsed.stats.taskDone,
                createdAt = createdAt.coerceAtLeast(1L),
                updatedAt = updatedAt.coerceAtLeast(1L),
                syncId = syncId,
                isConflictCopy = isConflictCopy,
            )
            dao.upsertNote(created)
            dao.deleteTombstone(SyncEntityType.NOTE, syncId)
            indexLinksAndTags(created, parsed)
            upsertFtsEntry(created, content, parsed.tags)
            reResolveAllLinks()
            created
        } else {
            writeLocalFile(existing.fileName, content)
            val updated = existing.copy(
                title = cleanTitle,
                titleLower = cleanTitle.lowercase(),
                collection = cleanCol,
                isPinned = isPinned,
                snippet = MarkdownParser.extractSnippet(content),
                wordCount = parsed.stats.words,
                charCount = parsed.stats.characters,
                taskTotal = parsed.stats.taskTotal,
                taskDone = parsed.stats.taskDone,
                createdAt = createdAt.coerceAtLeast(1L).coerceAtMost(existing.createdAt),
                updatedAt = updatedAt.coerceAtLeast(1L),
                syncId = syncId,
                isConflictCopy = existing.isConflictCopy || isConflictCopy,
            )
            dao.upsertNote(updated)
            dao.deleteTombstone(SyncEntityType.NOTE, syncId)
            indexLinksAndTags(updated, parsed)
            upsertFtsEntry(updated, content, parsed.tags)
            reResolveAllLinks()
            updated
        }
        }
    }

    suspend fun createConflictNoteCopy(
        title: String,
        collection: String,
        content: String,
        isPinned: Boolean,
        timestampMs: Long,
    ): NoteEntity = withContext(Dispatchers.IO) {
        val stamp = SimpleDateFormat("MMM d h:mm a", Locale.US).format(Date(timestampMs))
        val existingTitles = dao.getAllNotesOnce().map { it.titleLower }.toSet()
        val uniqueTitle = ensureUniqueTitleFromSet("${title.trim().ifEmpty { "Note" }} (Conflict – $stamp)", existingTitles)
        val id = UUID.randomUUID().toString()
        val fileName = "${sanitizeFileName(uniqueTitle)}_${id.take(6)}.md"
        writeLocalFile(fileName, content)
        val parsed = MarkdownParser.parse(content)
        val note = NoteEntity(
            id = id,
            title = uniqueTitle,
            titleLower = uniqueTitle.lowercase(),
            fileName = fileName,
            collection = collection.trim().ifEmpty { "Inbox" },
            sourceType = SourceType.INTERNAL,
            isPinned = isPinned,
            snippet = MarkdownParser.extractSnippet(content),
            wordCount = parsed.stats.words,
            charCount = parsed.stats.characters,
            taskTotal = parsed.stats.taskTotal,
            taskDone = parsed.stats.taskDone,
            createdAt = timestampMs.coerceAtLeast(1L),
            updatedAt = timestampMs.coerceAtLeast(1L),
            syncId = id,
            isConflictCopy = true,
        )
        dao.upsertNote(note)
        indexLinksAndTags(note, parsed)
        upsertFtsEntry(note, content, parsed.tags)
        reResolveAllLinks()
        note
    }

    suspend fun deleteNoteBySyncIdSilently(syncId: String, deletedAt: Long): Boolean = withContext(Dispatchers.IO) {
        val note = dao.getNoteBySyncId(syncId) ?: return@withContext false
        dao.unresolveLinksToDoc(note.id)
        dao.deleteFtsByNoteId(note.id)
        dao.deleteNoteById(note.id)
        File(docsDir, note.fileName).delete()
        dao.upsertTombstone(
            SyncTombstoneEntity(
                entityType = SyncEntityType.NOTE,
                syncId = syncId,
                deletedAt = deletedAt.coerceAtLeast(1L),
            )
        )
        true
    }

    suspend fun upsertSyncedTemplate(
        syncId: String,
        name: String,
        description: String,
        defaultTitle: String,
        collection: String,
        content: String,
        createdAt: Long,
        updatedAt: Long,
        isConflictCopy: Boolean = false,
    ): CustomTemplateEntity = withContext(Dispatchers.IO) {
        val existing = dao.getTemplateBySyncId(syncId)
        val cleanName = name.trim().take(TemplateEngine.MAX_NAME_LENGTH).ifEmpty { "Synced Template" }
        val cleanTitle = defaultTitle.trim().ifEmpty { cleanName }
        val cleanCol = collection.trim().ifEmpty { "Inbox" }
        val entity = if (existing == null) {
            val id = if (syncId.matches(Regex("^[a-zA-Z0-9_\\-]{1,128}$")) && dao.getTemplateById(syncId) == null) {
                syncId
            } else UUID.randomUUID().toString()
            CustomTemplateEntity(
                id = id,
                name = cleanName,
                description = description.trim(),
                defaultTitle = cleanTitle,
                collection = cleanCol,
                content = content,
                createdAt = createdAt.coerceAtLeast(1L),
                updatedAt = updatedAt.coerceAtLeast(1L),
                syncId = syncId,
                isConflictCopy = isConflictCopy,
            )
        } else {
            existing.copy(
                name = cleanName,
                description = description.trim(),
                defaultTitle = cleanTitle,
                collection = cleanCol,
                content = content,
                createdAt = createdAt.coerceAtLeast(1L).coerceAtMost(existing.createdAt),
                updatedAt = updatedAt.coerceAtLeast(1L),
                syncId = syncId,
                isConflictCopy = existing.isConflictCopy || isConflictCopy,
            )
        }
        dao.upsertTemplate(entity)
        dao.deleteTombstone(SyncEntityType.TEMPLATE, syncId)
        entity
    }

    suspend fun createConflictTemplateCopy(
        name: String,
        description: String,
        defaultTitle: String,
        collection: String,
        content: String,
        timestampMs: Long,
    ): CustomTemplateEntity = withContext(Dispatchers.IO) {
        val stamp = SimpleDateFormat("MMM d", Locale.US).format(Date(timestampMs))
        val existingNames = dao.getAllTemplatesOnce().map { it.name.lowercase() }.toSet()
        val uniqueName = ensureUniqueTitleFromSet("${name.trim().ifEmpty { "Template" }} (Conflict $stamp)", existingNames)
            .take(TemplateEngine.MAX_NAME_LENGTH)
        val id = UUID.randomUUID().toString()
        val entity = CustomTemplateEntity(
            id = id,
            name = uniqueName,
            description = description.trim(),
            defaultTitle = defaultTitle.trim().ifEmpty { uniqueName },
            collection = collection.trim().ifEmpty { "Inbox" },
            content = content,
            createdAt = timestampMs.coerceAtLeast(1L),
            updatedAt = timestampMs.coerceAtLeast(1L),
            syncId = id,
            isConflictCopy = true,
        )
        dao.upsertTemplate(entity)
        entity
    }

    suspend fun deleteTemplateBySyncIdSilently(syncId: String, deletedAt: Long): Boolean = withContext(Dispatchers.IO) {
        val existing = dao.getTemplateBySyncId(syncId) ?: return@withContext false
        dao.deleteTemplateById(existing.id)
        dao.upsertTombstone(
            SyncTombstoneEntity(
                entityType = SyncEntityType.TEMPLATE,
                syncId = syncId,
                deletedAt = deletedAt.coerceAtLeast(1L),
            )
        )
        true
    }

    suspend fun recordAttachmentTombstone(fileName: String) = withContext(Dispatchers.IO) {
        dao.upsertTombstone(
            SyncTombstoneEntity(
                entityType = SyncEntityType.ATTACHMENT,
                syncId = fileName,
                deletedAt = System.currentTimeMillis(),
                extraKey = fileName,
            )
        )
        notifyLocalChanged()
    }

    suspend fun clearAttachmentTombstone(fileName: String) = withContext(Dispatchers.IO) {
        dao.deleteTombstone(SyncEntityType.ATTACHMENT, fileName)
    }

    suspend fun getSyncStatesForTarget(target: String): Map<Pair<String, String>, SyncStateEntity> =
        withContext(Dispatchers.IO) {
            dao.getSyncStatesForTarget(target).associateBy { it.entityType to it.syncId }
        }

    suspend fun upsertSyncState(state: SyncStateEntity) = withContext(Dispatchers.IO) {
        dao.upsertSyncState(state)
    }

    suspend fun deleteSyncState(target: String, entityType: String, syncId: String) = withContext(Dispatchers.IO) {
        dao.deleteSyncState(target, entityType, syncId)
    }

    suspend fun getAllTombstones(): List<SyncTombstoneEntity> = withContext(Dispatchers.IO) {
        dao.getAllTombstones()
    }

    suspend fun pruneOldTombstones(maxAgeMs: Long = 90L * 24L * 60L * 60L * 1000L) = withContext(Dispatchers.IO) {
        dao.pruneTombstonesBefore(System.currentTimeMillis() - maxAgeMs)
    }

    suspend fun restoreVaultNotes(
        entries: List<VaultNoteRecord>,
        policy: ConflictPolicy,
    ): RestoreSummary = withContext(Dispatchers.IO) {
        val existingByTitle = dao.getAllNotesOnce()
            .associateBy { it.titleLower }
            .toMutableMap()

        var added = 0
        var replaced = 0
        var skipped = 0

        for (entry in entries) {
            val cleanTitle = entry.title.trim().ifEmpty { "Imported Note" }
            val cleanCol = entry.collection.trim().ifEmpty { "Inbox" }
            val existing = existingByTitle[cleanTitle.lowercase()]

            if (existing == null) {
                val created = createNoteInternal(
                    title = cleanTitle,
                    content = entry.content,
                    collection = cleanCol,
                    pinned = entry.isPinned,
                    timestamp = entry.updatedAt.coerceAtLeast(1L),
                )
                val adjusted = created.copy(createdAt = entry.createdAt.coerceAtLeast(1L))
                dao.updateNote(adjusted)
                existingByTitle[adjusted.titleLower] = adjusted
                added++
            } else {
                when (policy) {
                    ConflictPolicy.SKIP -> {
                        skipped++
                    }
                    ConflictPolicy.KEEP_BOTH -> {
                        val candidateBase = "$cleanTitle (Imported)"
                        val uniqueTitle = ensureUniqueTitleFromSet(candidateBase, existingByTitle.keys)
                        val created = createNoteInternal(
                            title = uniqueTitle,
                            content = entry.content,
                            collection = cleanCol,
                            pinned = entry.isPinned,
                            timestamp = entry.updatedAt.coerceAtLeast(1L),
                        )
                        val adjusted = created.copy(createdAt = entry.createdAt.coerceAtLeast(1L))
                        dao.updateNote(adjusted)
                        existingByTitle[adjusted.titleLower] = adjusted
                        added++
                    }
                    ConflictPolicy.REPLACE -> {
                        writeLocalFile(existing.fileName, entry.content)
                        val parsed = MarkdownParser.parse(entry.content)
                        val updated = existing.copy(
                            title = cleanTitle,
                            titleLower = cleanTitle.lowercase(),
                            collection = cleanCol,
                            isPinned = entry.isPinned,
                            snippet = MarkdownParser.extractSnippet(entry.content),
                            wordCount = parsed.stats.words,
                            charCount = parsed.stats.characters,
                            taskTotal = parsed.stats.taskTotal,
                            taskDone = parsed.stats.taskDone,
                            updatedAt = entry.updatedAt.coerceAtLeast(System.currentTimeMillis()),
                        )
                        dao.upsertNote(updated)
                        indexLinksAndTags(updated, parsed)
                        upsertFtsEntry(updated, entry.content, parsed.tags)
                        existingByTitle[updated.titleLower] = updated
                        replaced++
                    }
                }
            }
        }

        reResolveAllLinks()
        ensureFtsIndexSynced()
        RestoreSummary(addedCount = added, replacedCount = replaced, skippedCount = skipped)
    }

    private fun ensureUniqueTitleFromSet(base: String, existingLower: Set<String>): String {
        if (base.lowercase() !in existingLower) return base
        var n = 2
        while ("$base $n".lowercase() in existingLower) n++
        return "$base $n"
    }

    private suspend fun indexLinksAndTags(note: NoteEntity, parsed: com.example.markdown.ParsedDocument) {
        val allNotes = dao.getAllNotesOnce()
        val idByTitle = allNotes.associate { it.titleLower to it.id }

        dao.deleteLinksForDoc(note.id)
        val linkEntities = parsed.wikiLinks.mapIndexed { idx, link ->
            val lower = link.targetTitle.lowercase()
            WikiLinkEntity(
                id = "${note.id}_$idx",
                sourceDocId = note.id,
                targetTitleRaw = link.targetTitle,
                targetTitleLower = lower,
                resolvedTargetDocId = idByTitle[lower],
                snippet = link.snippet,
            )
        }
        if (linkEntities.isNotEmpty()) {
            dao.insertLinks(linkEntities)
        }

        dao.deleteTagsForDoc(note.id)
        val tagEntities = parsed.tags.map { tag ->
            NoteTagEntity(docId = note.id, tagPath = tag)
        }
        if (tagEntities.isNotEmpty()) {
            dao.insertTags(tagEntities)
        }

        indexTasks(note.id, parsed.tasks)
    }

    private suspend fun indexTasks(noteId: String, tasks: List<com.example.markdown.ExtractedTask>) {
        dao.deleteTasksForDoc(noteId)
        if (tasks.isNotEmpty()) {
            val entities = tasks.mapIndexed { idx, task ->
                NoteTaskEntity(
                    id = "${noteId}_t$idx",
                    noteId = noteId,
                    lineIndex = task.lineIndex,
                    text = task.text,
                    isDone = task.isDone,
                    indentLevel = task.indentLevel,
                )
            }
            dao.insertTasks(entities)
        }
    }

    private suspend fun upsertFtsEntry(note: NoteEntity, body: String, tags: Collection<String>) {
        dao.deleteFtsByNoteId(note.id)
        dao.insertFts(
            NoteFtsEntity(
                noteId = note.id,
                title = note.title,
                body = body,
                collection = note.collection,
                tags = tags.joinToString(" "),
            )
        )
    }

    private suspend fun reResolveAllLinks() {
        val notes = dao.getAllNotesOnce()
        val byTitle = notes.associate { it.titleLower to it.id }
        val links = dao.getAllLinksOnce()
        val updated = links.map { l -> l.copy(resolvedTargetDocId = byTitle[l.targetTitleLower]) }
        if (updated.isNotEmpty()) {
            dao.insertLinks(updated)
        }
    }

    private suspend fun ensureUniqueTitle(base: String): String {
        val existing = dao.getAllNotesOnce().map { it.titleLower }.toSet()
        if (base.lowercase() !in existing) return base
        var n = 2
        while ("$base $n".lowercase() in existing) n++
        return "$base $n"
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            uri.lastPathSegment
        }
    }

    private fun readLocalFile(fileName: String): String {
        val file = File(docsDir, fileName)
        return if (file.exists()) file.readText(Charsets.UTF_8) else ""
    }

    private fun writeLocalFile(fileName: String, content: String) {
        val target = File(docsDir, fileName)
        val tmp = File(docsDir, "$fileName.tmp")
        try {
            tmp.writeText(content, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(content, Charsets.UTF_8)
                tmp.delete()
            }
        } catch (_: Exception) {
            tmp.delete()
            target.writeText(content, Charsets.UTF_8)
        }
    }

    private fun sanitizeFileName(raw: String): String =
        raw.lowercase()
            .replace(Regex("""[^a-z0-9]+"""), "_")
            .trim('_')
            .take(36)
            .ifEmpty { "note" }
}
