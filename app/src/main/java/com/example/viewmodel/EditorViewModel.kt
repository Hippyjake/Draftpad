package com.example.viewmodel

import android.net.Uri
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AttachmentStore
import com.example.data.BacklinkItem
import com.example.data.DocumentReadResult
import com.example.data.KnowledgeRepository
import com.example.data.NoteEntity
import com.example.data.OutgoingLinkItem
import com.example.data.PreferencesRepository
import com.example.data.UnlinkedMention
import com.example.markdown.ExportBacklinkEntry
import com.example.markdown.ExportOptions
import com.example.markdown.HtmlExporter
import com.example.markdown.MarkdownParser
import com.example.markdown.ParsedDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class EditorViewMode {
    EDIT,
    SPLIT,
    PREVIEW,
}

enum class SaveStatus {
    SAVED,
    SAVING,
    UNSAVED,
}

enum class WikiHopDirection {
    NONE,
    FORWARD,
    BACK,
}

data class WikiCrumb(
    val id: String,
    val title: String,
)

enum class SlashCommandKind(
    val key: String,
    val label: String,
    val description: String,
) {
    HEADING("h2", "Heading", "Section heading"),
    CHECKLIST("task", "Checklist", "Interactive task item"),
    CODE("code", "Code block", "Highlighted code fence"),
    TABLE("table", "Table", "2-column GFM table"),
    QUOTE("quote", "Quote", "Blockquote"),
    CALLOUT("callout", "Callout", "NOTE callout box"),
    WIKI_LINK("link", "Wiki link", "Connect another note"),
    DATE("date", "Today's date", "Insert YYYY-MM-DD"),
    DIVIDER("hr", "Divider", "Horizontal rule"),
}

data class SlashCommandState(
    val slashIndex: Int,
    val query: String,
    val items: List<SlashCommandKind>,
)

data class WikiAutocompleteState(
    val openBracketIndex: Int,
    val query: String,
    val suggestions: List<String>,
)

data class EditorUiState(
    val note: NoteEntity? = null,
    val title: String = "",
    val fieldValue: TextFieldValue = TextFieldValue(""),
    val parsed: ParsedDocument = MarkdownParser.parse(""),
    val viewMode: EditorViewMode = EditorViewMode.EDIT,
    val saveStatus: SaveStatus = SaveStatus.SAVED,
    val externalWarning: String? = null,
    val backlinks: List<BacklinkItem> = emptyList(),
    val outgoingLinks: List<OutgoingLinkItem> = emptyList(),
    val unlinkedMentions: List<UnlinkedMention> = emptyList(),
    val knownTitles: List<String> = emptyList(),
    val knownTitlesLower: Set<String> = emptySet(),
    val wikiAutocomplete: WikiAutocompleteState? = null,
    val slashCommand: SlashCommandState? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val findVisible: Boolean = false,
    val findQuery: String = "",
    val replaceQuery: String = "",
    val matchIndices: List<Int> = emptyList(),
    val activeMatchIndex: Int = 0,
    val exportOptions: ExportOptions = ExportOptions(),
    val wikiTrail: List<WikiCrumb> = emptyList(),
    val lastHopDirection: WikiHopDirection = WikiHopDirection.NONE,
    val isFocusMode: Boolean = false,
    val scrollToLineRequest: Int? = null,
    val savedScrollFraction: Float = 0f,
    val statusMessage: String? = null,
    val pendingUnresolvedWikiTitle: String? = null,
    val isLoading: Boolean = false,
) {
    val backStackCount: Int get() = wikiTrail.size
}

class EditorViewModel(
    private val repository: KnowledgeRepository,
    private val preferencesRepository: PreferencesRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private val undoStack = ArrayDeque<TextFieldValue>()
    private val redoStack = ArrayDeque<TextFieldValue>()
    private val wikiBackStack = ArrayDeque<WikiCrumb>()

    private var recentNoteIds: List<String> = emptyList()
    private var idByTitleLower: Map<String, String> = emptyMap()

    private var autoSaveJob: Job? = null
    private var openNoteJob: Job? = null
    private var parseJob: Job? = null
    private var relationsJob: Job? = null
    private val saveMutex = Mutex()
    private var activeSessionId: Long = 0L
    private var editRevision: Long = 0L
    private var pendingNoteId: String? = null
    private var isCreatingWikiNote: Boolean = false
    private var lastPushedUndoText: String = ""
    private var lastPushedUndoTime: Long = 0L

    private data class SaveSnapshot(
        val noteId: String,
        val title: String,
        val content: String,
        val revision: Long,
        val sessionId: Long,
    )

    init {
        viewModelScope.launch {
            repository.allNotes.collect { notes ->
                val titles = notes.map { it.title }
                val lowerSet = titles.map { it.lowercase() }.toSet()
                idByTitleLower = notes.associate { it.titleLower to it.id }
                _uiState.update { state ->
                    state.copy(
                        knownTitles = titles,
                        knownTitlesLower = lowerSet,
                    )
                }
            }
        }
        viewModelScope.launch {
            preferencesRepository.preferences.collect { prefs ->
                recentNoteIds = prefs.recentNoteIds
            }
        }
    }

    fun isOpeningNote(noteId: String): Boolean = pendingNoteId == noteId

    fun openNote(
        noteId: String,
        pushToBackStack: Boolean = false,
        initialMode: EditorViewMode? = null,
        hopDirection: WikiHopDirection? = null,
        initialSearchQuery: String? = null,
        initialScrollLine: Int? = null,
    ) {
        // Cancel any pending auto-save or stale note load immediately
        autoSaveJob?.cancel()
        openNoteJob?.cancel()

        val prevState = _uiState.value
        val prevNote = prevState.note
        val prevId = prevNote?.id
        val pendingPrevSnapshot = if (
            prevId != null &&
            prevId != noteId &&
            !prevState.isLoading &&
            prevState.saveStatus == SaveStatus.UNSAVED
        ) {
            SaveSnapshot(
                noteId = prevId,
                title = prevState.title,
                content = prevState.fieldValue.text,
                revision = editRevision,
                sessionId = activeSessionId,
            )
        } else null

        if (prevId != null && prevId != noteId) {
            if (pushToBackStack) {
                wikiBackStack.addLast(WikiCrumb(prevId, prevState.title.ifBlank { prevNote.title }))
            }
        } else if (!pushToBackStack && hopDirection != WikiHopDirection.BACK) {
            wikiBackStack.clear()
        }

        val resolvedDirection = hopDirection
            ?: if (pushToBackStack) WikiHopDirection.FORWARD else WikiHopDirection.NONE

        val sessionId = ++activeSessionId
        pendingNoteId = noteId

        // Mark loading synchronously so LaunchedEffect and input handlers never race on the old note
        _uiState.update {
            it.copy(
                isLoading = true,
                saveStatus = SaveStatus.SAVED,
                wikiTrail = wikiBackStack.toList(),
                lastHopDirection = resolvedDirection,
            )
        }

        openNoteJob = viewModelScope.launch {
            // Flush the previous note safely under saveMutex before reading the next note
            if (pendingPrevSnapshot != null) {
                saveMutex.withLock {
                    saveSnapshotLocked(pendingPrevSnapshot)
                }
            }
            if (sessionId != activeSessionId) return@launch

            val note = repository.getNoteById(noteId)
            if (sessionId != activeSessionId) return@launch
            if (note == null) {
                pendingNoteId = null
                _uiState.update { it.copy(isLoading = false, statusMessage = "Note not found.") }
                return@launch
            }
            preferencesRepository.recordRecentNote(note.id)

            val read = repository.readNoteContent(note) as DocumentReadResult.Success
            val parsed = withContext(Dispatchers.Default) { MarkdownParser.parse(read.content) }
            if (sessionId != activeSessionId) return@launch

            undoStack.clear()
            redoStack.clear()
            lastPushedUndoText = read.content
            editRevision = 0L
            pendingNoteId = null

            val jumpQuery = initialSearchQuery?.trim().orEmpty()
            val jumpMatches = if (jumpQuery.isNotEmpty()) findAllIndices(read.content, jumpQuery) else emptyList()
            val chosenMatchIdx = if (jumpMatches.isNotEmpty() && initialScrollLine != null) {
                jumpMatches.indices.minByOrNull { idx ->
                    kotlin.math.abs(lineIndexForOffset(read.content, jumpMatches[idx]) - initialScrollLine)
                } ?: 0
            } else {
                0
            }
            val chosenOffset = jumpMatches.getOrNull(chosenMatchIdx)
            val initialFieldValue = if (chosenOffset != null) {
                TextFieldValue(
                    text = read.content,
                    selection = TextRange(chosenOffset, (chosenOffset + jumpQuery.length).coerceAtMost(read.content.length)),
                )
            } else {
                TextFieldValue(read.content)
            }
            val targetScrollLine = when {
                chosenOffset != null -> lineIndexForOffset(read.content, chosenOffset)
                initialScrollLine != null && initialScrollLine > 0 -> initialScrollLine
                else -> null
            }
            val totalLines = maxOf(1, read.content.count { it == '\n' } + 1)
            val initialFraction = if (targetScrollLine != null && totalLines > 1) {
                (targetScrollLine.toFloat() / (totalLines - 1).toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }

            _uiState.update { state ->
                state.copy(
                    note = note,
                    title = note.title,
                    fieldValue = initialFieldValue,
                    parsed = parsed,
                    viewMode = initialMode ?: state.viewMode,
                    saveStatus = SaveStatus.SAVED,
                    externalWarning = read.warningMessage,
                    canUndo = false,
                    canRedo = false,
                    wikiAutocomplete = null,
                    slashCommand = null,
                    findVisible = jumpQuery.isNotEmpty(),
                    findQuery = jumpQuery,
                    replaceQuery = "",
                    matchIndices = jumpMatches,
                    activeMatchIndex = chosenMatchIdx,
                    scrollToLineRequest = targetScrollLine,
                    savedScrollFraction = initialFraction,
                    wikiTrail = wikiBackStack.toList(),
                    lastHopDirection = resolvedDirection,
                    isLoading = false,
                )
            }
            observeNoteRelations(note.id, note.title)
        }
    }

    fun jumpToBreadcrumb(index: Int) {
        if (index !in wikiBackStack.indices) return
        val target = wikiBackStack.elementAt(index)
        while (wikiBackStack.size > index) {
            wikiBackStack.removeLast()
        }
        openNote(target.id, pushToBackStack = false, hopDirection = WikiHopDirection.BACK)
    }

    private fun observeNoteRelations(noteId: String, title: String) {
        relationsJob?.cancel()
        relationsJob = viewModelScope.launch {
            launch {
                repository.observeBacklinksFor(noteId, title).collect { items ->
                    _uiState.update { it.copy(backlinks = items) }
                }
            }
            launch {
                repository.observeOutgoingLinksFor(noteId).collect { items ->
                    _uiState.update { it.copy(outgoingLinks = items) }
                }
            }
            launch {
                val mentions = repository.findUnlinkedMentions(noteId, title)
                _uiState.update { it.copy(unlinkedMentions = mentions) }
            }
        }
    }

    fun navigateBackInWikiOrExit(onExitToLibrary: () -> Unit) {
        if (_uiState.value.isFocusMode) {
            _uiState.update { it.copy(isFocusMode = false) }
            return
        }
        autoSaveJob?.cancel()
        viewModelScope.launch {
            flushSaveInternal()
            val prev = if (wikiBackStack.isNotEmpty()) wikiBackStack.removeLast() else null
            if (prev != null) {
                openNote(prev.id, pushToBackStack = false, hopDirection = WikiHopDirection.BACK)
            } else {
                onExitToLibrary()
            }
        }
    }

    fun setViewMode(mode: EditorViewMode) {
        _uiState.update { it.copy(viewMode = mode) }
    }

    fun cycleViewMode(isWide: Boolean) {
        val current = _uiState.value.viewMode
        val next = if (isWide) {
            when (current) {
                EditorViewMode.EDIT -> EditorViewMode.SPLIT
                EditorViewMode.SPLIT -> EditorViewMode.PREVIEW
                EditorViewMode.PREVIEW -> EditorViewMode.EDIT
            }
        } else {
            if (current == EditorViewMode.EDIT) EditorViewMode.PREVIEW else EditorViewMode.EDIT
        }
        setViewMode(next)
    }

    fun toggleFocusMode() {
        _uiState.update { it.copy(isFocusMode = !it.isFocusMode) }
    }

    fun onTitleChanged(newTitle: String) {
        if (_uiState.value.isLoading || _uiState.value.note == null) return
        editRevision++
        _uiState.update { it.copy(title = newTitle, saveStatus = SaveStatus.UNSAVED) }
        scheduleAutoSave()
    }

    fun onContentChanged(rawNewValue: TextFieldValue, recordUndo: Boolean = true) {
        if (_uiState.value.isLoading || _uiState.value.note == null) return
        val current = _uiState.value.fieldValue
        val newValue = if (recordUndo && rawNewValue.text != current.text) {
            val continued = MarkdownParser.handleSmartListContinuation(
                oldText = current.text,
                newText = rawNewValue.text,
                newCursor = rawNewValue.selection.start,
            )
            if (continued != null) {
                TextFieldValue(continued.first, TextRange(continued.second))
            } else {
                rawNewValue
            }
        } else {
            rawNewValue
        }

        val textChanged = newValue.text != current.text
        if (textChanged) editRevision++
        if (recordUndo && textChanged) {
            val now = System.currentTimeMillis()
            if (now - lastPushedUndoTime > 650 || kotlin.math.abs(newValue.text.length - lastPushedUndoText.length) > 8) {
                pushUndo(current)
                lastPushedUndoText = newValue.text
                lastPushedUndoTime = now
            }
        }

        val autocomplete = computeAutocomplete(newValue)
        val slash = if (autocomplete == null) computeSlashCommand(newValue) else null
        _uiState.update { state ->
            state.copy(
                fieldValue = newValue,
                wikiAutocomplete = autocomplete,
                slashCommand = slash,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                saveStatus = if (textChanged) SaveStatus.UNSAVED else state.saveStatus,
            )
        }

        if (textChanged) {
            scheduleParse(newValue.text)
            if (_uiState.value.findVisible && _uiState.value.findQuery.isNotEmpty()) {
                recomputeMatches(newValue.text, _uiState.value.findQuery)
            }
            scheduleAutoSave()
        }
    }

    private fun computeAutocomplete(value: TextFieldValue): WikiAutocompleteState? {
        val trigger = MarkdownParser.detectActiveWikiTrigger(value.text, value.selection.start) ?: return null
        val (openIdx, query) = trigger
        val currentTitle = _uiState.value.title.trim()
        val qLower = query.trim().lowercase()
        val recentRank = recentNoteIds.withIndex().associate { it.value to it.index }
        val matches = _uiState.value.knownTitles
            .filter { !it.equals(currentTitle, ignoreCase = true) }
            .filter { qLower.isEmpty() || it.lowercase().contains(qLower) }
            .sortedWith(
                compareBy<String>(
                    { if (qLower.isEmpty() || it.lowercase().startsWith(qLower)) 0 else 1 },
                    { recentRank[idByTitleLower[it.lowercase()]] ?: Int.MAX_VALUE },
                    { it.lowercase() },
                ),
            )
            .take(8)
        return WikiAutocompleteState(openIdx, query.trim(), matches)
    }

    private fun computeSlashCommand(value: TextFieldValue): SlashCommandState? {
        val trigger = MarkdownParser.detectActiveSlashTrigger(value.text, value.selection.start) ?: return null
        val (slashIdx, query) = trigger
        val q = query.trim().lowercase()
        val items = SlashCommandKind.entries.filter {
            q.isEmpty() || it.key.contains(q) || it.label.lowercase().contains(q)
        }
        if (items.isEmpty()) return null
        return SlashCommandState(slashIdx, query, items)
    }

    fun insertSlashCommand(kind: SlashCommandKind) {
        val state = _uiState.value
        if (state.isLoading || state.note == null) return
        val sc = state.slashCommand ?: return
        val text = state.fieldValue.text
        val cursor = state.fieldValue.selection.start.coerceIn(0, text.length)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val (replacement, cursorOffset) = when (kind) {
            SlashCommandKind.HEADING -> "## " to 3
            SlashCommandKind.CHECKLIST -> "- [ ] " to 6
            SlashCommandKind.CODE -> "```\n\n```\n" to 4
            SlashCommandKind.TABLE -> "| Column A | Column B |\n| :--- | :--- |\n| Value 1 | Value 2 |\n" to 2
            SlashCommandKind.QUOTE -> "> " to 2
            SlashCommandKind.CALLOUT -> "> [!NOTE]\n> " to 12
            SlashCommandKind.WIKI_LINK -> "[[]]" to 2
            SlashCommandKind.DATE -> today to today.length
            SlashCommandKind.DIVIDER -> "\n---\n" to 5
        }
        val newText = text.substring(0, sc.slashIndex) + replacement + text.substring(cursor)
        val newCursor = (sc.slashIndex + cursorOffset).coerceIn(0, newText.length)
        pushUndo(state.fieldValue)
        onContentChanged(TextFieldValue(newText, TextRange(newCursor)), recordUndo = false)
    }

    fun insertTodayDate() {
        val currentState = _uiState.value
        if (currentState.isLoading || currentState.note == null) return
        val current = currentState.fieldValue
        pushUndo(current)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val start = current.selection.min.coerceIn(0, current.text.length)
        val end = current.selection.max.coerceIn(start, current.text.length)
        val out = current.text.replaceRange(start, end, today)
        onContentChanged(TextFieldValue(out, TextRange(start + today.length)), recordUndo = false)
    }

    fun insertAttachmentMarkdown(fileName: String, caption: String = "Photo") {
        val currentState = _uiState.value
        if (currentState.isLoading || currentState.note == null) return
        val current = currentState.fieldValue
        pushUndo(current)
        val text = current.text
        val pos = current.selection.max.coerceIn(0, text.length)
        val needsLeadingNewline = pos > 0 && text[pos - 1] != '\n'
        val leading = if (needsLeadingNewline) "\n\n" else ""
        val snippet = "$leading![$caption](attachment://$fileName)\n"
        val updated = text.replaceRange(pos, pos, snippet)
        val newCursor = (pos + snippet.length).coerceIn(0, updated.length)
        onContentChanged(TextFieldValue(updated, TextRange(newCursor)), recordUndo = false)
        flushSaveNow()
        _uiState.update { it.copy(statusMessage = "Photo attached to note") }
    }

    fun removeAttachmentFromNote(fileName: String, attachmentStore: AttachmentStore) {
        val current = _uiState.value.fieldValue
        val updated = MarkdownParser.removeAttachmentReferences(current.text, fileName)
        if (updated != current.text) {
            pushUndo(current)
            val cursor = current.selection.start.coerceIn(0, updated.length)
            onContentChanged(TextFieldValue(updated, TextRange(cursor)), recordUndo = false)
            flushSaveNow()
        }
        viewModelScope.launch {
            val stillReferenced = repository.isAttachmentReferencedByAnyNote(fileName)
            if (!stillReferenced) {
                attachmentStore.deleteAttachment(fileName)
                repository.recordAttachmentTombstone(fileName)
            }
            _uiState.update { it.copy(statusMessage = "Removed photo from note") }
        }
    }

    fun insertWikiAutocomplete(targetTitle: String) {
        val state = _uiState.value
        if (state.isLoading || state.note == null) return
        val ac = state.wikiAutocomplete ?: return
        val text = state.fieldValue.text
        val cursor = state.fieldValue.selection.start.coerceIn(0, text.length)
        val insertion = "[[$targetTitle]]"
        val newText = text.substring(0, ac.openBracketIndex) + insertion + text.substring(cursor)
        val newCursor = ac.openBracketIndex + insertion.length
        pushUndo(state.fieldValue)
        onContentChanged(TextFieldValue(newText, TextRange(newCursor)), recordUndo = false)
    }

    fun dismissAutocomplete() {
        _uiState.update { it.copy(wikiAutocomplete = null, slashCommand = null) }
    }

    fun handleWikiLinkTap(targetTitle: String) {
        viewModelScope.launch {
            val clean = targetTitle.trim()
            if (clean.isEmpty()) return@launch
            val existing = _uiState.value.knownTitles.firstOrNull { it.equals(clean, ignoreCase = true) }
            if (existing != null) {
                val (note, _) = repository.openOrCreateByWikiTitle(existing, "Inbox")
                openNote(note.id, pushToBackStack = true, hopDirection = WikiHopDirection.FORWARD)
            } else {
                _uiState.update { it.copy(pendingUnresolvedWikiTitle = clean) }
            }
        }
    }

    fun confirmCreateUnresolvedWikiNote() {
        if (isCreatingWikiNote) return
        val target = _uiState.value.pendingUnresolvedWikiTitle ?: return
        isCreatingWikiNote = true
        _uiState.update { it.copy(pendingUnresolvedWikiTitle = null) }
        viewModelScope.launch {
            try {
                val prefs = preferencesRepository.preferences.first()
                val (note, created) = repository.openOrCreateByWikiTitle(target, prefs.defaultCollection)
                openNote(note.id, pushToBackStack = true, hopDirection = WikiHopDirection.FORWARD)
                if (created) {
                    _uiState.update { it.copy(statusMessage = "Created wiki page \"${note.title}\"") }
                }
            } finally {
                isCreatingWikiNote = false
            }
        }
    }

    fun dismissCreateUnresolvedWikiNote() {
        _uiState.update { it.copy(pendingUnresolvedWikiTitle = null) }
    }

    fun convertUnlinkedMention(mention: UnlinkedMention) {
        viewModelScope.launch {
            val currentTitle = _uiState.value.title
            val currentId = _uiState.value.note?.id ?: return@launch
            val ok = repository.convertUnlinkedMentionToLink(mention.sourceDocId, currentTitle)
            if (ok) {
                val refreshed = repository.findUnlinkedMentions(currentId, currentTitle)
                _uiState.update {
                    it.copy(
                        unlinkedMentions = refreshed,
                        statusMessage = "Linked mention from \"${mention.sourceTitle}\"",
                    )
                }
            }
        }
    }

    fun toggleTaskCheckbox(sourceLine: Int) {
        val state = _uiState.value
        if (state.isLoading || state.note == null) return
        val current = state.fieldValue
        val updated = MarkdownParser.toggleTaskAtLine(current.text, sourceLine)
        if (updated != current.text) {
            pushUndo(current)
            val cursor = current.selection.start.coerceIn(0, updated.length)
            onContentChanged(TextFieldValue(updated, TextRange(cursor)), recordUndo = false)
            flushSaveNow()
        }
    }

    fun applyFormatting(action: FormatAction, indentSpaces: Int = 2) {
        val state = _uiState.value
        if (state.isLoading || state.note == null) return
        val current = state.fieldValue
        pushUndo(current)
        val (newText, newSelection) = applyMarkdownFormat(
            text = current.text,
            selection = current.selection,
            action = action,
            indentSpaces = indentSpaces,
        )
        onContentChanged(TextFieldValue(newText, newSelection), recordUndo = false)
    }

    fun undo() {
        val state = _uiState.value
        if (state.isLoading || state.note == null || undoStack.isEmpty()) return
        redoStack.addLast(state.fieldValue)
        val previous = undoStack.removeLast()
        lastPushedUndoText = previous.text
        onContentChanged(previous, recordUndo = false)
    }

    fun redo() {
        val state = _uiState.value
        if (state.isLoading || state.note == null || redoStack.isEmpty()) return
        undoStack.addLast(state.fieldValue)
        val next = redoStack.removeLast()
        lastPushedUndoText = next.text
        onContentChanged(next, recordUndo = false)
    }

    private fun pushUndo(value: TextFieldValue) {
        if (undoStack.size >= 60) undoStack.removeFirst()
        undoStack.addLast(value)
        redoStack.clear()
    }

    // Find & Replace
    fun toggleFindBar() {
        _uiState.update { state ->
            val next = !state.findVisible
            state.copy(
                findVisible = next,
                matchIndices = if (!next) emptyList() else state.matchIndices,
            )
        }
    }

    fun onFindQueryChange(query: String) {
        _uiState.update { it.copy(findQuery = query) }
        recomputeMatches(_uiState.value.fieldValue.text, query)
    }

    fun onReplaceQueryChange(query: String) {
        _uiState.update { it.copy(replaceQuery = query) }
    }

    private fun recomputeMatches(text: String, query: String) {
        if (query.isEmpty()) {
            _uiState.update { it.copy(matchIndices = emptyList(), activeMatchIndex = 0) }
            return
        }
        val matches = findAllIndices(text, query)
        _uiState.update {
            it.copy(
                matchIndices = matches,
                activeMatchIndex = 0,
            )
        }
    }

    private fun findAllIndices(text: String, query: String): List<Int> {
        if (query.isEmpty()) return emptyList()
        val matches = mutableListOf<Int>()
        var idx = text.indexOf(query, 0, ignoreCase = true)
        while (idx >= 0) {
            matches.add(idx)
            idx = text.indexOf(query, idx + maxOf(1, query.length), ignoreCase = true)
        }
        return matches
    }

    private fun lineIndexForOffset(text: String, offset: Int): Int {
        val clamped = offset.coerceIn(0, text.length)
        var line = 0
        for (i in 0 until clamped) {
            if (text[i] == '\n') line++
        }
        return line
    }

    fun jumpToNextMatch() {
        val s = _uiState.value
        if (s.matchIndices.isEmpty()) return
        val next = (s.activeMatchIndex + 1) % s.matchIndices.size
        val start = s.matchIndices[next]
        val line = lineIndexForOffset(s.fieldValue.text, start)
        _uiState.update {
            it.copy(
                activeMatchIndex = next,
                fieldValue = it.fieldValue.copy(selection = TextRange(start, (start + it.findQuery.length).coerceAtMost(it.fieldValue.text.length))),
                scrollToLineRequest = line,
            )
        }
    }

    fun jumpToPrevMatch() {
        val s = _uiState.value
        if (s.matchIndices.isEmpty()) return
        val prev = if (s.activeMatchIndex <= 0) s.matchIndices.lastIndex else s.activeMatchIndex - 1
        val start = s.matchIndices[prev]
        val line = lineIndexForOffset(s.fieldValue.text, start)
        _uiState.update {
            it.copy(
                activeMatchIndex = prev,
                fieldValue = it.fieldValue.copy(selection = TextRange(start, (start + it.findQuery.length).coerceAtMost(it.fieldValue.text.length))),
                scrollToLineRequest = line,
            )
        }
    }

    fun replaceCurrentMatch() {
        val s = _uiState.value
        if (s.matchIndices.isEmpty() || s.findQuery.isEmpty()) return
        val idx = s.matchIndices.getOrElse(s.activeMatchIndex) { return }
        pushUndo(s.fieldValue)
        val replaced = s.fieldValue.text.replaceRange(idx, idx + s.findQuery.length, s.replaceQuery)
        onContentChanged(
            TextFieldValue(replaced, TextRange(idx, idx + s.replaceQuery.length)),
            recordUndo = false,
        )
    }

    fun replaceAllMatches() {
        val s = _uiState.value
        if (s.findQuery.isEmpty() || s.matchIndices.isEmpty()) return
        pushUndo(s.fieldValue)
        val replaced = s.fieldValue.text.replace(s.findQuery, s.replaceQuery, ignoreCase = true)
        val count = s.matchIndices.size
        onContentChanged(TextFieldValue(replaced, TextRange(0)), recordUndo = false)
        _uiState.update { it.copy(statusMessage = "Replaced $count occurrences") }
    }

    fun jumpToLine(lineIndex: Int) {
        val text = _uiState.value.fieldValue.text
        val lines = text.split('\n')
        var offset = 0
        val safeLine = lineIndex.coerceIn(0, lines.lastIndex)
        for (i in 0 until safeLine) {
            offset += lines[i].length + 1
        }
        val fraction = if (lines.size > 1) {
            (safeLine.toFloat() / (lines.size - 1).toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        _uiState.update {
            it.copy(
                fieldValue = it.fieldValue.copy(selection = TextRange(offset)),
                scrollToLineRequest = safeLine,
                savedScrollFraction = fraction,
            )
        }
    }

    fun updateScrollFraction(fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        if (kotlin.math.abs(clamped - _uiState.value.savedScrollFraction) >= 0.002f) {
            _uiState.update { it.copy(savedScrollFraction = clamped) }
        }
    }

    fun clearScrollRequest() {
        _uiState.update { it.copy(scrollToLineRequest = null) }
    }

    fun updateExportOptions(transform: (ExportOptions) -> ExportOptions) {
        _uiState.update { it.copy(exportOptions = transform(it.exportOptions)) }
    }

    fun buildExportHtml(appIsDark: Boolean): String {
        val s = _uiState.value
        val backlinkEntries = s.backlinks.map { ExportBacklinkEntry(it.sourceTitle, it.snippet) }
        return HtmlExporter.renderDocument(
            title = s.title.ifBlank { "Untitled" },
            parsed = s.parsed,
            options = s.exportOptions,
            appIsDark = appIsDark,
            backlinks = backlinkEntries,
            knownTitlesLower = s.knownTitlesLower,
        )
    }

    fun moveActiveNoteToCollection(collection: String) {
        val id = _uiState.value.note?.id ?: return
        viewModelScope.launch {
            repository.moveToCollection(id, collection)
            val refreshed = repository.getNoteById(id)
            _uiState.update { it.copy(note = refreshed, statusMessage = "Moved to $collection") }
        }
    }

    fun detachExternalFileToLocal() {
        val id = _uiState.value.note?.id ?: return
        viewModelScope.launch {
            val updated = repository.detachToInternalCopy(id)
            _uiState.update {
                it.copy(
                    note = updated,
                    externalWarning = null,
                    statusMessage = "Saved as an internal Draftpad note",
                )
            }
        }
    }

    fun relinkExternalFile(uri: Uri) {
        val id = _uiState.value.note?.id ?: return
        viewModelScope.launch {
            val updated = repository.relinkExternalUri(id, uri)
            if (updated != null) {
                repository.saveNoteContent(id, _uiState.value.title, _uiState.value.fieldValue.text, false)
                _uiState.update {
                    it.copy(
                        note = updated,
                        externalWarning = null,
                        statusMessage = "Relinked to device file",
                    )
                }
            }
        }
    }

    fun flushSaveNow() {
        autoSaveJob?.cancel()
        viewModelScope.launch {
            flushSaveInternal()
        }
    }

    private suspend fun flushSaveInternal(expectedNoteId: String? = null) {
        val state = _uiState.value
        val noteId = state.note?.id ?: return
        if (state.isLoading) return
        if (expectedNoteId != null && noteId != expectedNoteId) return
        val snapshot = SaveSnapshot(
            noteId = noteId,
            title = state.title,
            content = state.fieldValue.text,
            revision = editRevision,
            sessionId = activeSessionId,
        )
        saveMutex.withLock {
            saveSnapshotLocked(snapshot)
        }
    }

    private suspend fun saveSnapshotLocked(snapshot: SaveSnapshot) {
        val prefs = preferencesRepository.preferences.first()
        val isCurrentSession = _uiState.value.note?.id == snapshot.noteId &&
            activeSessionId == snapshot.sessionId &&
            !_uiState.value.isLoading
        if (isCurrentSession) {
            _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }
        }
        val updated = repository.saveNoteContent(
            noteId = snapshot.noteId,
            newTitle = snapshot.title,
            newContent = snapshot.content,
            updateLinksOnRename = prefs.autoUpdateLinksOnRename,
        )
        if (updated != null && _uiState.value.note?.id == updated.id && activeSessionId == snapshot.sessionId) {
            val noNewerEdits = editRevision == snapshot.revision
            _uiState.update { current ->
                current.copy(
                    note = updated,
                    title = if (noNewerEdits) updated.title else current.title,
                    saveStatus = if (noNewerEdits) SaveStatus.SAVED else SaveStatus.UNSAVED,
                )
            }
            observeNoteRelations(updated.id, if (noNewerEdits) updated.title else _uiState.value.title)
        }
    }

    private fun scheduleParse(text: String) {
        parseJob?.cancel()
        val sessionId = activeSessionId
        parseJob = viewModelScope.launch {
            delay(140)
            val parsed = withContext(Dispatchers.Default) { MarkdownParser.parse(text) }
            if (sessionId == activeSessionId && !_uiState.value.isLoading) {
                _uiState.update { it.copy(parsed = parsed) }
            }
        }
    }

    private fun scheduleAutoSave() {
        autoSaveJob?.cancel()
        val targetNoteId = _uiState.value.note?.id ?: return
        autoSaveJob = viewModelScope.launch {
            val prefs = preferencesRepository.preferences.first()
            if (!prefs.autoSave) return@launch
            delay(650)
            flushSaveInternal(expectedNoteId = targetNoteId)
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun showStatus(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    companion object {
        fun factory(
            repository: KnowledgeRepository,
            preferencesRepository: PreferencesRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return EditorViewModel(repository, preferencesRepository) as T
            }
        }
    }
}

enum class FormatAction(val label: String) {
    HEADING("#"),
    BOLD("B"),
    ITALIC("I"),
    STRIKE("S"),
    WIKI_LINK("[[]]"),
    TAG("#"),
    INLINE_CODE("`"),
    CODE_BLOCK("```"),
    QUOTE(">"),
    BULLET("-"),
    NUMBERED("1."),
    CHECKLIST("- [ ]"),
    LINK("URL"),
    TABLE("Tbl"),
    DIVIDER("---"),
    INDENT("Tab"),
}

private val NUMBERED_PREFIX_REGEX = Regex("""^\d+\.\s""")
private val CHECKLIST_PREFIX_REGEX = Regex("""^-\s\[[ xX]]\s""")

internal fun applyMarkdownFormat(
    text: String,
    selection: TextRange,
    action: FormatAction,
    indentSpaces: Int = 2,
): Pair<String, TextRange> {
    val selStart = selection.min.coerceIn(0, text.length)
    val selEnd = selection.max.coerceIn(selStart, text.length)
    val selected = text.substring(selStart, selEnd)

    return when (action) {
        FormatAction.BOLD -> wrapOrUnwrapSelection(text, selStart, selEnd, "**", "bold")
        FormatAction.ITALIC -> wrapOrUnwrapSelection(text, selStart, selEnd, "*", "italic")
        FormatAction.STRIKE -> wrapOrUnwrapSelection(text, selStart, selEnd, "~~", "text")
        FormatAction.INLINE_CODE -> wrapOrUnwrapSelection(text, selStart, selEnd, "`", "code")
        FormatAction.WIKI_LINK -> wrapSelection(text, selStart, selEnd, "[[", "]]", "")
        FormatAction.TAG -> insertAtCursor(text, selStart, selEnd, "#")
        FormatAction.HEADING -> cycleHeading(text, selStart, selEnd)
        FormatAction.QUOTE -> toggleLinePrefix(text, selStart, selEnd, "> ")
        FormatAction.BULLET -> toggleLinePrefix(text, selStart, selEnd, "- ")
        FormatAction.NUMBERED -> toggleRegexLinePrefix(text, selStart, selEnd, NUMBERED_PREFIX_REGEX, "1. ")
        FormatAction.CHECKLIST -> toggleRegexLinePrefix(text, selStart, selEnd, CHECKLIST_PREFIX_REGEX, "- [ ] ")
        FormatAction.CODE_BLOCK -> {
            val inner = selected.ifEmpty { "code" }
            val leading = if (selStart > 0 && text[selStart - 1] != '\n') "\n" else ""
            val opening = "${leading}```\n"
            val block = "$opening$inner\n```\n"
            val out = text.replaceRange(selStart, selEnd, block)
            val cursorStart = selStart + opening.length
            out to TextRange(cursorStart, cursorStart + inner.length)
        }
        FormatAction.LINK -> {
            val label = selected.ifEmpty { "link text" }
            val snip = "[$label](https://)"
            val out = text.replaceRange(selStart, selEnd, snip)
            val urlStart = selStart + label.length + 3
            out to TextRange(urlStart, urlStart + "https://".length)
        }
        FormatAction.TABLE -> {
            val leading = if (selStart > 0 && text[selStart - 1] != '\n') "\n" else ""
            val tbl = "$leading| Column A | Column B |\n| :--- | :--- |\n| Value 1 | Value 2 |\n"
            insertAtCursor(text, selStart, selEnd, tbl)
        }
        FormatAction.DIVIDER -> {
            val insert = when {
                selStart == 0 -> "---\n"
                text[selStart - 1] == '\n' && (selStart == 1 || text[selStart - 2] == '\n') -> "---\n"
                text[selStart - 1] == '\n' -> "\n---\n"
                else -> "\n\n---\n"
            }
            insertAtCursor(text, selStart, selEnd, insert)
        }
        FormatAction.INDENT -> {
            val pad = " ".repeat(indentSpaces)
            replaceLinePrefix(text, selStart, selEnd, 0, pad)
        }
    }
}

private fun wrapSelection(
    text: String,
    start: Int,
    end: Int,
    prefix: String,
    suffix: String,
    placeholder: String,
): Pair<String, TextRange> {
    val inner = if (start == end) placeholder else text.substring(start, end)
    val out = text.replaceRange(start, end, "$prefix$inner$suffix")
    val cursorStart = start + prefix.length
    return out to TextRange(cursorStart, cursorStart + inner.length)
}

private fun wrapOrUnwrapSelection(
    text: String,
    start: Int,
    end: Int,
    marker: String,
    placeholder: String,
): Pair<String, TextRange> {
    val mLen = marker.length
    val surrounded = start >= mLen &&
        end + mLen <= text.length &&
        text.substring(start - mLen, start) == marker &&
        text.substring(end, end + mLen) == marker
    val isBoldBoundaryForItalic = marker == "*" &&
        surrounded &&
        start >= 2 &&
        end + 2 <= text.length &&
        text.substring(start - 2, start) == "**" &&
        text.substring(end, end + 2) == "**"
    val isItalicInsideBold = marker == "*" &&
        surrounded &&
        start >= 3 &&
        end + 3 <= text.length &&
        text.substring(start - 3, start) == "***" &&
        text.substring(end, end + 3) == "***"
    if (surrounded && (!isBoldBoundaryForItalic || isItalicInsideBold)) {
        val inner = text.substring(start, end)
        val out = text.removeRange(end, end + mLen).removeRange(start - mLen, start)
        return out to TextRange(start - mLen, start - mLen + inner.length)
    }
    if (end - start >= mLen * 2) {
        val selected = text.substring(start, end)
        if (selected.startsWith(marker) && selected.endsWith(marker)) {
            val inner = selected.substring(mLen, selected.length - mLen)
            val out = text.replaceRange(start, end, inner)
            return out to TextRange(start, start + inner.length)
        }
    }
    return wrapSelection(text, start, end, marker, marker, placeholder)
}

private fun insertAtCursor(text: String, start: Int, end: Int, insert: String): Pair<String, TextRange> {
    val out = text.replaceRange(start, end, insert)
    val c = start + insert.length
    return out to TextRange(c)
}

private fun findLineStart(text: String, offset: Int): Int =
    text.lastIndexOf('\n', (offset - 1).coerceAtLeast(0))
        .let { if (it == -1 || offset == 0) 0 else it + 1 }

private fun replaceLinePrefix(
    text: String,
    start: Int,
    end: Int,
    oldPrefixLen: Int,
    newPrefix: String,
): Pair<String, TextRange> {
    val lineStart = findLineStart(text, start)
    val out = text.substring(0, lineStart) + newPrefix + text.substring(lineStart + oldPrefixLen)
    val delta = newPrefix.length - oldPrefixLen
    val newStart = (start + delta).coerceIn(lineStart, out.length)
    val newEnd = (end + delta).coerceIn(newStart, out.length)
    return out to TextRange(newStart, newEnd)
}

private fun toggleLinePrefix(text: String, start: Int, end: Int, prefix: String): Pair<String, TextRange> {
    val lineStart = findLineStart(text, start)
    val lineRest = text.substring(lineStart)
    return if (lineRest.startsWith(prefix)) {
        replaceLinePrefix(text, start, end, prefix.length, "")
    } else {
        replaceLinePrefix(text, start, end, 0, prefix)
    }
}

private fun toggleRegexLinePrefix(
    text: String,
    start: Int,
    end: Int,
    regex: Regex,
    defaultPrefix: String,
): Pair<String, TextRange> {
    val lineStart = findLineStart(text, start)
    val lineRest = text.substring(lineStart)
    val match = regex.find(lineRest)
    return if (match != null) {
        replaceLinePrefix(text, start, end, match.value.length, "")
    } else {
        replaceLinePrefix(text, start, end, 0, defaultPrefix)
    }
}

private fun cycleHeading(text: String, start: Int, end: Int): Pair<String, TextRange> {
    val lineStart = findLineStart(text, start)
    val lineRest = text.substring(lineStart)
    return when {
        lineRest.startsWith("### ") -> replaceLinePrefix(text, start, end, 4, "")
        lineRest.startsWith("## ") -> replaceLinePrefix(text, start, end, 3, "### ")
        lineRest.startsWith("# ") -> replaceLinePrefix(text, start, end, 2, "## ")
        else -> replaceLinePrefix(text, start, end, 0, "# ")
    }
}
