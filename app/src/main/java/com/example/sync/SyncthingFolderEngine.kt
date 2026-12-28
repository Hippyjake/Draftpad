package com.example.sync

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.example.data.AttachmentStore
import com.example.data.KnowledgeRepository
import com.example.data.PreferencesRepository
import com.example.data.SyncEntityType
import com.example.data.SyncStateEntity
import com.example.data.SyncTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class SyncthingFolderEngine(
    private val context: Context,
    private val repository: KnowledgeRepository,
    private val attachmentStore: AttachmentStore,
    private val preferencesRepository: PreferencesRepository,
) {
    private val resolver get() = context.contentResolver

    fun persistFolderPermission(treeUri: Uri): String {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { resolver.takePersistableUriPermission(treeUri, flags) }
        return resolveFolderLabel(treeUri)
    }

    fun releaseFolderPermission(treeUriString: String) {
        if (treeUriString.isBlank()) return
        runCatching {
            val uri = Uri.parse(treeUriString)
            resolver.releasePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
    }

    fun resolveFolderLabel(treeUri: Uri): String {
        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            resolver.query(docUri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
            } ?: docId.substringAfterLast(':').ifBlank { "Syncthing Folder" }
        }.getOrDefault("Syncthing Folder")
    }

    suspend fun sync(
        treeUriString: String,
        includeAttachments: Boolean,
        onProgress: (String) -> Unit = {},
    ): SyncRunSummary = withContext(Dispatchers.IO) {
        if (treeUriString.isBlank()) {
            return@withContext SyncRunSummary(
                target = SyncTarget.SYNCTHING,
                errorMessage = "No Syncthing folder connected.",
            )
        }

        val treeUri = runCatching { Uri.parse(treeUriString) }.getOrNull()
            ?: return@withContext SyncRunSummary(
                target = SyncTarget.SYNCTHING,
                errorMessage = "Invalid folder reference.",
            )

        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return@withContext SyncRunSummary(
                target = SyncTarget.SYNCTHING,
                errorMessage = "Folder permission lost. Reconnect your Syncthing folder.",
            )

        var uploaded = 0
        var downloaded = 0
        var deleted = 0
        var conflicts = 0
        var skipped = 0

        try {
            onProgress("Scanning Syncthing folder…")
            val dirCache = mutableMapOf<String, String>("" to rootDocId)
            val scannedFiles = scanTree(treeUri, rootDocId, dirCache)

            val manifestDoc = scannedFiles[MANIFEST_FILE]
            val manifest = if (manifestDoc != null) {
                readText(treeUri, manifestDoc.docId)?.let { parseManifest(it) } ?: MutableManifest()
            } else {
                MutableManifest()
            }

            val deviceId = preferencesRepository.getOrCreateDeviceId()
            val syncStates = repository.getSyncStatesForTarget(SyncTarget.SYNCTHING).toMutableMap()
            val tombstones = repository.getAllTombstones().associateBy { it.entityType to it.syncId }
            val now = System.currentTimeMillis()

            // --- 1. Handle Syncthing .sync-conflict-* Markdown files ---
            val conflictFiles = scannedFiles.values.filter {
                it.relativePath.endsWith(".md", ignoreCase = true) &&
                    !it.relativePath.startsWith("_templates/") &&
                    SyncthingConflictParser.isConflictFileName(it.name)
            }
            for (cf in conflictFiles) {
                val stateKey = SyncEntityType.NOTE to "st_conflict_${cf.relativePath}"
                val raw = readText(treeUri, cf.docId) ?: continue
                val hash = SyncHashUtil.sha256Hex(raw)
                if (syncStates[stateKey]?.lastSyncedHash == hash) continue
                val cleanTitle = SyncthingConflictParser.cleanTitleFromFileName(cf.name)
                val col = cf.relativePath.substringBeforeLast('/', "Inbox").ifBlank { "Inbox" }
                repository.createConflictNoteCopy(
                    title = cleanTitle,
                    collection = col,
                    content = raw,
                    isPinned = false,
                    timestampMs = cf.lastModified.takeIf { it > 0L } ?: now,
                )
                repository.upsertSyncState(
                    SyncStateEntity(
                        target = SyncTarget.SYNCTHING,
                        entityType = SyncEntityType.NOTE,
                        syncId = "st_conflict_${cf.relativePath}",
                        lastSyncedHash = hash,
                        lastSyncedAt = now,
                        remotePath = cf.relativePath,
                    )
                )
                conflicts++
            }

            // --- 2. Two-way merge Notes ---
            onProgress("Syncing notes…")
            val localNotes = repository.getAllNotesForSync().associateBy { it.first.syncId }
            val handledNotePaths = mutableSetOf<String>()
            val allNoteIds = buildSet {
                addAll(localNotes.keys)
                addAll(manifest.notes.keys)
            }

            for (syncId in allNoteIds) {
                val localPair = localNotes[syncId]
                val localNote = localPair?.first
                val localBody = localPair?.second
                val localHash = if (localNote != null && localBody != null) {
                    SyncHashUtil.noteHash(localNote.title, localNote.collection, localBody, localNote.isPinned)
                } else null
                val localTomb = tombstones[SyncEntityType.NOTE to syncId]
                val remoteMeta = manifest.notes[syncId]
                val base = syncStates[SyncEntityType.NOTE to syncId]

                if (remoteMeta != null && SyncthingConflictParser.isSafeRelativePath(remoteMeta.relativePath)) {
                    handledNotePaths.add(remoteMeta.relativePath)
                }

                // Deletion propagation
                if (remoteMeta?.deleted == true && localNote == null) {
                    continue
                }
                if (localTomb != null && localNote == null) {
                    if (remoteMeta != null && !remoteMeta.deleted && localTomb.deletedAt >= remoteMeta.updatedAt) {
                        val existingFile = scannedFiles[remoteMeta.relativePath]
                        if (existingFile != null) deleteDocument(treeUri, existingFile.docId)
                        manifest.notes[syncId] = remoteMeta.copy(
                            deleted = true,
                            updatedAt = localTomb.deletedAt,
                            deviceId = deviceId,
                        )
                        repository.deleteSyncState(SyncTarget.SYNCTHING, SyncEntityType.NOTE, syncId)
                        deleted++
                    } else if (remoteMeta != null && !remoteMeta.deleted && remoteMeta.updatedAt > localTomb.deletedAt) {
                        val body = scannedFiles[remoteMeta.relativePath]?.let { readText(treeUri, it.docId) }
                        if (body != null) {
                            repository.upsertSyncedNote(
                                syncId = syncId,
                                title = remoteMeta.title,
                                collection = remoteMeta.collection,
                                content = body,
                                isPinned = remoteMeta.isPinned,
                                createdAt = remoteMeta.createdAt,
                                updatedAt = remoteMeta.updatedAt,
                            )
                            val h = SyncHashUtil.noteHash(remoteMeta.title, remoteMeta.collection, body, remoteMeta.isPinned)
                            repository.upsertSyncState(
                                SyncStateEntity(SyncTarget.SYNCTHING, SyncEntityType.NOTE, syncId, h, now, remoteMeta.relativePath)
                            )
                            downloaded++
                        }
                    }
                    continue
                }
                if (remoteMeta?.deleted == true && localNote != null && localHash != null) {
                    val localUnchanged = base != null && base.lastSyncedHash == localHash
                    if (localUnchanged || remoteMeta.updatedAt > localNote.updatedAt + 1000L && base != null) {
                        repository.deleteNoteBySyncIdSilently(syncId, remoteMeta.updatedAt)
                        repository.deleteSyncState(SyncTarget.SYNCTHING, SyncEntityType.NOTE, syncId)
                        deleted++
                        continue
                    }
                }

                // Both present or one side only
                if (localNote != null && localBody != null && localHash != null && (remoteMeta == null || remoteMeta.deleted)) {
                    val relPath = buildNoteRelativePath(localNote.collection, localNote.title, syncId, handledNotePaths)
                    handledNotePaths.add(relPath)
                    writeTextAtPath(treeUri, rootDocId, dirCache, scannedFiles, relPath, localBody)
                    manifest.notes[syncId] = ManifestNote(
                        syncId = syncId,
                        title = localNote.title,
                        collection = localNote.collection,
                        relativePath = relPath,
                        isPinned = localNote.isPinned,
                        createdAt = localNote.createdAt,
                        updatedAt = localNote.updatedAt,
                        contentHash = localHash,
                        deleted = false,
                        deviceId = deviceId,
                    )
                    repository.upsertSyncState(
                        SyncStateEntity(SyncTarget.SYNCTHING, SyncEntityType.NOTE, syncId, localHash, now, relPath)
                    )
                    uploaded++
                    continue
                }

                if (localNote == null && remoteMeta != null && !remoteMeta.deleted) {
                    val doc = scannedFiles[remoteMeta.relativePath] ?: continue
                    val remoteBody = readText(treeUri, doc.docId) ?: continue
                    repository.upsertSyncedNote(
                        syncId = syncId,
                        title = remoteMeta.title,
                        collection = remoteMeta.collection,
                        content = remoteBody,
                        isPinned = remoteMeta.isPinned,
                        createdAt = remoteMeta.createdAt,
                        updatedAt = remoteMeta.updatedAt,
                    )
                    val h = SyncHashUtil.noteHash(remoteMeta.title, remoteMeta.collection, remoteBody, remoteMeta.isPinned)
                    repository.upsertSyncState(
                        SyncStateEntity(SyncTarget.SYNCTHING, SyncEntityType.NOTE, syncId, h, now, remoteMeta.relativePath)
                    )
                    downloaded++
                    continue
                }

                if (localNote != null && localBody != null && localHash != null && remoteMeta != null && !remoteMeta.deleted) {
                    val doc = scannedFiles[remoteMeta.relativePath]
                    val remoteBody = doc?.let { readText(treeUri, it.docId) }
                    if (remoteBody == null) {
                        // File disappeared externally; re-upload local safely
                        val relPath = buildNoteRelativePath(localNote.collection, localNote.title, syncId, handledNotePaths)
                        writeTextAtPath(treeUri, rootDocId, dirCache, scannedFiles, relPath, localBody)
                        manifest.notes[syncId] = remoteMeta.copy(
                            relativePath = relPath,
                            contentHash = localHash,
                            updatedAt = localNote.updatedAt,
                            deviceId = deviceId,
                        )
                        repository.upsertSyncState(
                            SyncStateEntity(SyncTarget.SYNCTHING, SyncEntityType.NOTE, syncId, localHash, now, relPath)
                        )
                        uploaded++
                        continue
                    }

                    val remoteHash = SyncHashUtil.noteHash(remoteMeta.title, remoteMeta.collection, remoteBody, remoteMeta.isPinned)
                    when (ThreeWayMerge.decide(localHash, remoteHash, base?.lastSyncedHash)) {
                        MergeAction.NO_OP -> {
                            if (base?.lastSyncedHash != localHash) {
                                repository.upsertSyncState(
                                    SyncStateEntity(SyncTarget.SYNCTHING, SyncEntityType.NOTE, syncId, localHash, now, remoteMeta.relativePath)
                                )
                            }
                            skipped++
                        }
                        MergeAction.PUSH_LOCAL -> {
                            val relPath = buildNoteRelativePath(localNote.collection, localNote.title, syncId, handledNotePaths)
                            if (relPath != remoteMeta.relativePath) {
                                scannedFiles[remoteMeta.relativePath]?.let { deleteDocument(treeUri, it.docId) }
                            }
                            handledNotePaths.add(relPath)
                            writeTextAtPath(treeUri, rootDocId, dirCache, scannedFiles, relPath, localBody)
                            manifest.notes[syncId] = remoteMeta.copy(
                                title = localNote.title,
                                collection = localNote.collection,
                                relativePath = relPath,
                                isPinned = localNote.isPinned,
                                updatedAt = localNote.updatedAt,
                                contentHash = localHash,
                                deviceId = deviceId,
                            )
                            repository.upsertSyncState(
                                SyncStateEntity(SyncTarget.SYNCTHING, SyncEntityType.NOTE, syncId, localHash, now, relPath)
                            )
                            uploaded++
                        }
                        MergeAction.PULL_REMOTE -> {
                            repository.upsertSyncedNote(
                                syncId = syncId,
                                title = remoteMeta.title,
                                collection = remoteMeta.collection,
                                content = remoteBody,
                                isPinned = remoteMeta.isPinned,
                                createdAt = remoteMeta.createdAt,
                                updatedAt = remoteMeta.updatedAt,
                            )
                            repository.upsertSyncState(
                                SyncStateEntity(SyncTarget.SYNCTHING, SyncEntityType.NOTE, syncId, remoteHash, now, remoteMeta.relativePath)
                            )
                            downloaded++
                        }
                        MergeAction.CONFLICT_KEEP_BOTH -> {
                            // Keep local intact, save remote as a conflict copy
                            repository.createConflictNoteCopy(
                                title = remoteMeta.title,
                                collection = remoteMeta.collection,
                                content = remoteBody,
                                isPinned = remoteMeta.isPinned,
                                timestampMs = remoteMeta.updatedAt.takeIf { it > 0L } ?: now,
                            )
                            // Update local record's sync baseline to localHash and push local so next sync is clean
                            writeTextAtPath(treeUri, rootDocId, dirCache, scannedFiles, remoteMeta.relativePath, localBody)
                            manifest.notes[syncId] = remoteMeta.copy(
                                title = localNote.title,
                                collection = localNote.collection,
                                isPinned = localNote.isPinned,
                                updatedAt = now,
                                contentHash = localHash,
                                deviceId = deviceId,
                            )
                            repository.upsertSyncState(
                                SyncStateEntity(SyncTarget.SYNCTHING, SyncEntityType.NOTE, syncId, localHash, now, remoteMeta.relativePath)
                            )
                            conflicts++
                        }
                    }
                }
            }

            // Import brand-new untracked .md files dropped directly into the Syncthing folder
            for (file in scannedFiles.values) {
                if (!file.relativePath.endsWith(".md", ignoreCase = true)) continue
                if (file.relativePath.startsWith("_templates/") || file.relativePath.startsWith("_attachments/")) continue
                if (SyncthingConflictParser.isConflictFileName(file.name)) continue
                if (file.relativePath in handledNotePaths) continue

                val body = readText(treeUri, file.docId) ?: continue
                val title = SyncthingConflictParser.cleanTitleFromFileName(file.name)
                val col = file.relativePath.substringBeforeLast('/', "Inbox")
                    .takeIf { file.relativePath.contains('/') && it.isNotBlank() } ?: "Inbox"
                val newSyncId = "st_${SyncHashUtil.sha256Hex(file.relativePath).take(24)}"
                if (tombstones[SyncEntityType.NOTE to newSyncId] != null) continue
                val h = SyncHashUtil.noteHash(title, col, body, false)
                repository.upsertSyncedNote(
                    syncId = newSyncId,
                    title = title,
                    collection = col,
                    content = body,
                    isPinned = false,
                    createdAt = file.lastModified.takeIf { it > 0L } ?: now,
                    updatedAt = file.lastModified.takeIf { it > 0L } ?: now,
                )
                manifest.notes[newSyncId] = ManifestNote(
                    syncId = newSyncId,
                    title = title,
                    collection = col,
                    relativePath = file.relativePath,
                    isPinned = false,
                    createdAt = file.lastModified.takeIf { it > 0L } ?: now,
                    updatedAt = file.lastModified.takeIf { it > 0L } ?: now,
                    contentHash = h,
                    deleted = false,
                    deviceId = deviceId,
                )
                repository.upsertSyncState(
                    SyncStateEntity(SyncTarget.SYNCTHING, SyncEntityType.NOTE, newSyncId, h, now, file.relativePath)
                )
                handledNotePaths.add(file.relativePath)
                downloaded++
            }

            // --- 3. Two-way merge Custom Templates ---
            onProgress("Syncing templates…")
            val localTemplates = repository.getAllTemplatesForSync().associateBy { it.syncId }
            val allTplIds = buildSet {
                addAll(localTemplates.keys)
                addAll(manifest.templates.keys)
            }
            for (syncId in allTplIds) {
                val localTpl = localTemplates[syncId]
                val localHash = localTpl?.let {
                    SyncHashUtil.templateHash(it.name, it.description, it.defaultTitle, it.collection, it.content)
                }
                val localTomb = tombstones[SyncEntityType.TEMPLATE to syncId]
                val remoteMeta = manifest.templates[syncId]
                val base = syncStates[SyncEntityType.TEMPLATE to syncId]

                if (localTomb != null && localTpl == null) {
                    if (remoteMeta != null && !remoteMeta.deleted && localTomb.deletedAt >= remoteMeta.updatedAt) {
                        scannedFiles[remoteMeta.relativePath]?.let { deleteDocument(treeUri, it.docId) }
                        manifest.templates[syncId] = remoteMeta.copy(deleted = true, updatedAt = localTomb.deletedAt, deviceId = deviceId)
                        repository.deleteSyncState(SyncTarget.SYNCTHING, SyncEntityType.TEMPLATE, syncId)
                        deleted++
                    }
                    continue
                }
                if (remoteMeta?.deleted == true && localTpl != null) {
                    if (base != null && base.lastSyncedHash == localHash) {
                        repository.deleteTemplateBySyncIdSilently(syncId, remoteMeta.updatedAt)
                        repository.deleteSyncState(SyncTarget.SYNCTHING, SyncEntityType.TEMPLATE, syncId)
                        deleted++
                        continue
                    }
                }
                if (localTpl != null && localHash != null && (remoteMeta == null || remoteMeta.deleted)) {
                    val relPath = "_templates/${SyncthingConflictParser.sanitizeFolderSegment(localTpl.name, "Template")}_${syncId.take(6)}.md"
                    writeTextAtPath(treeUri, rootDocId, dirCache, scannedFiles, relPath, localTpl.content)
                    manifest.templates[syncId] = ManifestTemplate(
                        syncId = syncId,
                        name = localTpl.name,
                        description = localTpl.description,
                        defaultTitle = localTpl.defaultTitle,
                        collection = localTpl.collection,
                        relativePath = relPath,
                        createdAt = localTpl.createdAt,
                        updatedAt = localTpl.updatedAt,
                        contentHash = localHash,
                        deleted = false,
                        deviceId = deviceId,
                    )
                    repository.upsertSyncState(
                        SyncStateEntity(SyncTarget.SYNCTHING, SyncEntityType.TEMPLATE, syncId, localHash, now, relPath)
                    )
                    uploaded++
                } else if (localTpl == null && remoteMeta != null && !remoteMeta.deleted) {
                    val body = scannedFiles[remoteMeta.relativePath]?.let { readText(treeUri, it.docId) } ?: continue
                    repository.upsertSyncedTemplate(
                        syncId = syncId,
                        name = remoteMeta.name,
                        description = remoteMeta.description,
                        defaultTitle = remoteMeta.defaultTitle,
                        collection = remoteMeta.collection,
                        content = body,
                        createdAt = remoteMeta.createdAt,
                        updatedAt = remoteMeta.updatedAt,
                    )
                    val h = SyncHashUtil.templateHash(remoteMeta.name, remoteMeta.description, remoteMeta.defaultTitle, remoteMeta.collection, body)
                    repository.upsertSyncState(
                        SyncStateEntity(SyncTarget.SYNCTHING, SyncEntityType.TEMPLATE, syncId, h, now, remoteMeta.relativePath)
                    )
                    downloaded++
                } else if (localTpl != null && localHash != null && remoteMeta != null && !remoteMeta.deleted) {
                    val body = scannedFiles[remoteMeta.relativePath]?.let { readText(treeUri, it.docId) } ?: continue
                    val remoteHash = SyncHashUtil.templateHash(remoteMeta.name, remoteMeta.description, remoteMeta.defaultTitle, remoteMeta.collection, body)
                    when (ThreeWayMerge.decide(localHash, remoteHash, base?.lastSyncedHash)) {
                        MergeAction.NO_OP -> skipped++
                        MergeAction.PUSH_LOCAL -> {
                            writeTextAtPath(treeUri, rootDocId, dirCache, scannedFiles, remoteMeta.relativePath, localTpl.content)
                            manifest.templates[syncId] = remoteMeta.copy(
                                name = localTpl.name,
                                description = localTpl.description,
                                defaultTitle = localTpl.defaultTitle,
                                collection = localTpl.collection,
                                updatedAt = localTpl.updatedAt,
                                contentHash = localHash,
                                deviceId = deviceId,
                            )
                            repository.upsertSyncState(
                                SyncStateEntity(SyncTarget.SYNCTHING, SyncEntityType.TEMPLATE, syncId, localHash, now, remoteMeta.relativePath)
                            )
                            uploaded++
                        }
                        MergeAction.PULL_REMOTE -> {
                            repository.upsertSyncedTemplate(
                                syncId = syncId,
                                name = remoteMeta.name,
                                description = remoteMeta.description,
                                defaultTitle = remoteMeta.defaultTitle,
                                collection = remoteMeta.collection,
                                content = body,
                                createdAt = remoteMeta.createdAt,
                                updatedAt = remoteMeta.updatedAt,
                            )
                            repository.upsertSyncState(
                                SyncStateEntity(SyncTarget.SYNCTHING, SyncEntityType.TEMPLATE, syncId, remoteHash, now, remoteMeta.relativePath)
                            )
                            downloaded++
                        }
                        MergeAction.CONFLICT_KEEP_BOTH -> {
                            repository.createConflictTemplateCopy(
                                name = remoteMeta.name,
                                description = remoteMeta.description,
                                defaultTitle = remoteMeta.defaultTitle,
                                collection = remoteMeta.collection,
                                content = body,
                                timestampMs = remoteMeta.updatedAt.takeIf { it > 0L } ?: now,
                            )
                            writeTextAtPath(treeUri, rootDocId, dirCache, scannedFiles, remoteMeta.relativePath, localTpl.content)
                            manifest.templates[syncId] = remoteMeta.copy(
                                name = localTpl.name,
                                description = localTpl.description,
                                defaultTitle = localTpl.defaultTitle,
                                collection = localTpl.collection,
                                updatedAt = now,
                                contentHash = localHash,
                                deviceId = deviceId,
                            )
                            repository.upsertSyncState(
                                SyncStateEntity(SyncTarget.SYNCTHING, SyncEntityType.TEMPLATE, syncId, localHash, now, remoteMeta.relativePath)
                            )
                            conflicts++
                        }
                    }
                }
            }

            // --- 4. Two-way Attachments ---
            if (includeAttachments) {
                onProgress("Syncing photo attachments…")
                val localFiles = attachmentStore.listAllAttachmentFiles().associateBy { it.name }
                val remoteAttachmentFiles = scannedFiles.values
                    .filter { it.relativePath.startsWith("_attachments/") && !SyncthingConflictParser.isConflictFileName(it.name) }
                    .associateBy { it.name }

                for ((name, file) in localFiles) {
                    if (name in remoteAttachmentFiles) continue
                    val relPath = "_attachments/$name"
                    val bytes = attachmentStore.readAttachmentBytes(name) ?: continue
                    writeBytesAtPath(treeUri, rootDocId, dirCache, scannedFiles, relPath, bytes, mimeForFileName(name))
                    uploaded++
                }
                for ((name, remoteDoc) in remoteAttachmentFiles) {
                    if (name in localFiles) continue
                    val safe = attachmentStore.sanitizeFileName(name) ?: continue
                    if (tombstones[SyncEntityType.ATTACHMENT to safe] != null) continue
                    val bytes = readBytes(treeUri, remoteDoc.docId) ?: continue
                    if (attachmentStore.saveSyncedAttachment(safe, bytes, overwrite = false)) {
                        downloaded++
                    }
                }
            }

            // --- 5. Write updated manifest ---
            writeTextAtPath(treeUri, rootDocId, dirCache, scannedFiles, MANIFEST_FILE, encodeManifest(manifest, now), "application/json")
            repository.pruneOldTombstones()

            SyncRunSummary(
                target = SyncTarget.SYNCTHING,
                timestampMs = now,
                uploaded = uploaded,
                downloaded = downloaded,
                deleted = deleted,
                conflictsCreated = conflicts,
                skipped = skipped,
            )
        } catch (e: SecurityException) {
            SyncRunSummary(
                target = SyncTarget.SYNCTHING,
                errorMessage = "Folder access revoked. Reconnect your Syncthing folder.",
            )
        } catch (e: Exception) {
            SyncRunSummary(
                target = SyncTarget.SYNCTHING,
                errorMessage = e.localizedMessage ?: "Syncthing folder sync failed.",
            )
        }
    }

    private fun buildNoteRelativePath(
        collection: String,
        title: String,
        syncId: String,
        usedPaths: Set<String>,
    ): String {
        val colDir = SyncthingConflictParser.sanitizeFolderSegment(collection, "Inbox")
        val baseName = SyncthingConflictParser.sanitizeFolderSegment(title, "Note")
        val primary = "$colDir/$baseName.md"
        if (primary !in usedPaths) return primary
        return "$colDir/${baseName}_${syncId.take(6)}.md"
    }

    private data class RemoteFile(
        val docId: String,
        val name: String,
        val relativePath: String,
        val mimeType: String,
        val lastModified: Long,
    )

    private fun scanTree(
        treeUri: Uri,
        rootDocId: String,
        dirCache: MutableMap<String, String>,
    ): MutableMap<String, RemoteFile> {
        val files = mutableMapOf<String, RemoteFile>()
        fun walk(parentDocId: String, prefix: String) {
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            )
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2).orEmpty()
                    val modified = cursor.getLong(3)
                    if (name.startsWith(".st") || name == ".Trash") continue
                    val rel = if (prefix.isEmpty()) name else "$prefix/$name"
                    if (!SyncthingConflictParser.isSafeRelativePath(rel)) continue
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        dirCache[rel] = docId
                        walk(docId, rel)
                    } else {
                        files[rel] = RemoteFile(docId, name, rel, mime, modified)
                    }
                }
            }
        }
        walk(rootDocId, "")
        return files
    }

    private fun ensureDirectory(
        treeUri: Uri,
        rootDocId: String,
        dirCache: MutableMap<String, String>,
        dirPath: String,
    ): String {
        if (dirPath.isEmpty()) return rootDocId
        dirCache[dirPath]?.let { return it }
        val parts = dirPath.split('/').filter { it.isNotBlank() && it != ".." }
        var currentPath = ""
        var parentId = rootDocId
        for (part in parts) {
            currentPath = if (currentPath.isEmpty()) part else "$currentPath/$part"
            val cached = dirCache[currentPath]
            if (cached != null) {
                parentId = cached
            } else {
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentId)
                val createdUri = DocumentsContract.createDocument(
                    resolver,
                    parentUri,
                    DocumentsContract.Document.MIME_TYPE_DIR,
                    part,
                ) ?: error("Could not create folder $currentPath")
                val createdId = DocumentsContract.getDocumentId(createdUri)
                dirCache[currentPath] = createdId
                parentId = createdId
            }
        }
        return parentId
    }

    private fun writeTextAtPath(
        treeUri: Uri,
        rootDocId: String,
        dirCache: MutableMap<String, String>,
        scannedFiles: MutableMap<String, RemoteFile>,
        relativePath: String,
        content: String,
        mimeType: String = "text/markdown",
    ) {
        writeBytesAtPath(
            treeUri, rootDocId, dirCache, scannedFiles, relativePath,
            content.toByteArray(Charsets.UTF_8), mimeType,
        )
    }

    private fun writeBytesAtPath(
        treeUri: Uri,
        rootDocId: String,
        dirCache: MutableMap<String, String>,
        scannedFiles: MutableMap<String, RemoteFile>,
        relativePath: String,
        bytes: ByteArray,
        mimeType: String,
    ) {
        val existing = scannedFiles[relativePath]
        val docUri = if (existing != null) {
            DocumentsContract.buildDocumentUriUsingTree(treeUri, existing.docId)
        } else {
            val dir = relativePath.substringBeforeLast('/', "").takeIf { relativePath.contains('/') }.orEmpty()
            val name = relativePath.substringAfterLast('/')
            val parentId = ensureDirectory(treeUri, rootDocId, dirCache, dir)
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentId)
            val created = DocumentsContract.createDocument(resolver, parentUri, mimeType, name)
                ?: error("Could not create file $relativePath")
            val docId = DocumentsContract.getDocumentId(created)
            scannedFiles[relativePath] = RemoteFile(docId, name, relativePath, mimeType, System.currentTimeMillis())
            created
        }
        resolver.openOutputStream(docUri, "wt")?.use { out ->
            out.write(bytes)
            out.flush()
        } ?: error("Could not write file $relativePath")
    }

    private fun readText(treeUri: Uri, docId: String): String? =
        readBytes(treeUri, docId)?.toString(Charsets.UTF_8)

    private fun readBytes(treeUri: Uri, docId: String): ByteArray? = runCatching {
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        resolver.openInputStream(uri)?.use { it.readBytes() }
    }.getOrNull()

    private fun deleteDocument(treeUri: Uri, docId: String) {
        runCatching {
            val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            DocumentsContract.deleteDocument(resolver, uri)
        }
    }

    private fun mimeForFileName(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "png" -> "image/png"
        "webp" -> "image/webp"
        else -> "image/jpeg"
    }

    private data class ManifestNote(
        val syncId: String,
        val title: String,
        val collection: String,
        val relativePath: String,
        val isPinned: Boolean,
        val createdAt: Long,
        val updatedAt: Long,
        val contentHash: String,
        val deleted: Boolean,
        val deviceId: String,
    )

    private data class ManifestTemplate(
        val syncId: String,
        val name: String,
        val description: String,
        val defaultTitle: String,
        val collection: String,
        val relativePath: String,
        val createdAt: Long,
        val updatedAt: Long,
        val contentHash: String,
        val deleted: Boolean,
        val deviceId: String,
    )

    private class MutableManifest(
        val notes: MutableMap<String, ManifestNote> = mutableMapOf(),
        val templates: MutableMap<String, ManifestTemplate> = mutableMapOf(),
    )

    private fun parseManifest(raw: String): MutableManifest {
        val manifest = MutableManifest()
        runCatching {
            val root = JSONObject(raw)
            val notesArr = root.optJSONArray("notes") ?: JSONArray()
            for (i in 0 until notesArr.length()) {
                val o = notesArr.optJSONObject(i) ?: continue
                val sid = o.optString("syncId").takeIf { it.isNotBlank() } ?: continue
                val rel = o.optString("relativePath")
                if (!SyncthingConflictParser.isSafeRelativePath(rel)) continue
                manifest.notes[sid] = ManifestNote(
                    syncId = sid,
                    title = o.optString("title", "Untitled Note"),
                    collection = o.optString("collection", "Inbox"),
                    relativePath = rel,
                    isPinned = o.optBoolean("isPinned", false),
                    createdAt = o.optLong("createdAt", 1L),
                    updatedAt = o.optLong("updatedAt", 1L),
                    contentHash = o.optString("contentHash"),
                    deleted = o.optBoolean("deleted", false),
                    deviceId = o.optString("deviceId"),
                )
            }
            val tplsArr = root.optJSONArray("templates") ?: JSONArray()
            for (i in 0 until tplsArr.length()) {
                val o = tplsArr.optJSONObject(i) ?: continue
                val sid = o.optString("syncId").takeIf { it.isNotBlank() } ?: continue
                val rel = o.optString("relativePath")
                if (!SyncthingConflictParser.isSafeRelativePath(rel)) continue
                manifest.templates[sid] = ManifestTemplate(
                    syncId = sid,
                    name = o.optString("name", "Template"),
                    description = o.optString("description"),
                    defaultTitle = o.optString("defaultTitle", "Untitled Note"),
                    collection = o.optString("collection", "Inbox"),
                    relativePath = rel,
                    createdAt = o.optLong("createdAt", 1L),
                    updatedAt = o.optLong("updatedAt", 1L),
                    contentHash = o.optString("contentHash"),
                    deleted = o.optBoolean("deleted", false),
                    deviceId = o.optString("deviceId"),
                )
            }
        }
        return manifest
    }

    private fun encodeManifest(manifest: MutableManifest, updatedAtMs: Long): String {
        val root = JSONObject()
        root.put("schemaVersion", 1)
        root.put("updatedAt", updatedAtMs)
        val notesArr = JSONArray()
        for (n in manifest.notes.values.sortedBy { it.syncId }) {
            notesArr.put(JSONObject().apply {
                put("syncId", n.syncId)
                put("title", n.title)
                put("collection", n.collection)
                put("relativePath", n.relativePath)
                put("isPinned", n.isPinned)
                put("createdAt", n.createdAt)
                put("updatedAt", n.updatedAt)
                put("contentHash", n.contentHash)
                put("deleted", n.deleted)
                put("deviceId", n.deviceId)
            })
        }
        val tplsArr = JSONArray()
        for (t in manifest.templates.values.sortedBy { it.syncId }) {
            tplsArr.put(JSONObject().apply {
                put("syncId", t.syncId)
                put("name", t.name)
                put("description", t.description)
                put("defaultTitle", t.defaultTitle)
                put("collection", t.collection)
                put("relativePath", t.relativePath)
                put("createdAt", t.createdAt)
                put("updatedAt", t.updatedAt)
                put("contentHash", t.contentHash)
                put("deleted", t.deleted)
                put("deviceId", t.deviceId)
            })
        }
        root.put("notes", notesArr)
        root.put("templates", tplsArr)
        return root.toString(2)
    }

    companion object {
        const val MANIFEST_FILE = "draftpad_sync_manifest.json"
    }
}
