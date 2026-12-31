package com.example.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.KnowledgeRepository
import com.example.data.NoteEntity
import com.example.data.NoteTemplate
import com.example.data.NoteWithStats
import com.example.data.SourceType
import com.example.data.StarterWikiContent
import com.example.data.TagCount
import com.example.data.WikiLinkEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LibraryFilter(val label: String) {
    ALL("All"),
    PINNED("Pinned"),
    DEVICE("Device Files"),
    ORPHANS("Orphans"),
}

data class GraphNode(
    val id: String,
    val title: String,
    val collection: String,
    val degree: Int,
    val backlinkCount: Int,
    val outgoingCount: Int,
)

data class GraphEdge(
    val sourceId: String,
    val targetId: String,
)

data class GraphData(
    val nodes: List<GraphNode> = emptyList(),
    val edges: List<GraphEdge> = emptyList(),
)

data class LibraryUiState(
    val allNotes: List<NoteWithStats> = emptyList(),
    val filteredNotes: List<NoteWithStats> = emptyList(),
    val collections: Map<String, Int> = emptyMap(),
    val tagCounts: List<TagCount> = emptyList(),
    val orphanCount: Int = 0,
    val graphData: GraphData = GraphData(),
    val searchQuery: String = "",
    val activeFilter: LibraryFilter = LibraryFilter.ALL,
    val selectedCollection: String? = null,
    val selectedTag: String? = null,
    val showOrphansInGraph: Boolean = true,
    val graphCollectionFilter: String? = null,
    val isLoading: Boolean = true,
    val recentlyDeleted: Pair<NoteEntity, String>? = null,
)

class LibraryViewModel(
    private val repository: KnowledgeRepository,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val activeFilter = MutableStateFlow(LibraryFilter.ALL)
    private val selectedCollection = MutableStateFlow<String?>(null)
    private val selectedTag = MutableStateFlow<String?>(null)
    private val showOrphansInGraph = MutableStateFlow(true)
    private val graphCollectionFilter = MutableStateFlow<String?>(null)
    private val recentlyDeleted = MutableStateFlow<Pair<NoteEntity, String>?>(null)

    private val filterBundle = combine(
        searchQuery,
        activeFilter,
        selectedCollection,
        selectedTag,
    ) { q, f, col, tag -> FilterBundle(q, f, col, tag) }

    private val graphBundle = combine(
        showOrphansInGraph,
        graphCollectionFilter,
        recentlyDeleted,
    ) { showOrphans, colFilter, deleted -> GraphBundle(showOrphans, colFilter, deleted) }

    val uiState: StateFlow<LibraryUiState> = combine(
        repository.notesWithStats,
        repository.allLinks,
        filterBundle,
        graphBundle,
    ) { statsList, allLinks, fb, gb ->
        val collectionsMap = linkedMapOf<String, Int>()
        StarterWikiContent.defaultCollections.forEach { collectionsMap[it] = 0 }
        statsList.forEach { item ->
            collectionsMap[item.note.collection] = (collectionsMap[item.note.collection] ?: 0) + 1
        }

        val tagMap = mutableMapOf<String, Int>()
        statsList.forEach { item ->
            item.tags.forEach { tag ->
                tagMap[tag] = (tagMap[tag] ?: 0) + 1
            }
        }
        val tagCounts = tagMap.entries
            .map { TagCount(it.key, it.value) }
            .sortedWith(compareByDescending<TagCount> { it.count }.thenBy { it.tagPath })

        val orphanCount = statsList.count { it.backlinkCount == 0 && it.outgoingCount == 0 }

        val q = fb.query.trim().lowercase()
        val filtered = statsList.filter { item ->
            val matchesFilter = when (fb.filter) {
                LibraryFilter.ALL -> true
                LibraryFilter.PINNED -> item.note.isPinned
                LibraryFilter.DEVICE -> item.note.sourceType == SourceType.LINKED_DEVICE
                LibraryFilter.ORPHANS -> item.backlinkCount == 0 && item.outgoingCount == 0
            }
            val matchesCol = fb.collection == null || item.note.collection.equals(fb.collection, ignoreCase = true)
            val matchesTag = fb.tag == null || item.tags.any { t ->
                t.equals(fb.tag, ignoreCase = true) || t.startsWith("${fb.tag}/", ignoreCase = true)
            }
            val matchesSearch = q.isEmpty() ||
                item.note.titleLower.contains(q) ||
                item.note.snippet.lowercase().contains(q) ||
                item.note.collection.lowercase().contains(q) ||
                item.tags.any { it.contains(q) }
            matchesFilter && matchesCol && matchesTag && matchesSearch
        }

        val graphData = buildGraphData(
            notes = statsList,
            links = allLinks,
            showOrphans = gb.showOrphans,
            collectionFilter = gb.collectionFilter,
        )

        LibraryUiState(
            allNotes = statsList,
            filteredNotes = filtered,
            collections = collectionsMap,
            tagCounts = tagCounts,
            orphanCount = orphanCount,
            graphData = graphData,
            searchQuery = fb.query,
            activeFilter = fb.filter,
            selectedCollection = fb.collection,
            selectedTag = fb.tag,
            showOrphansInGraph = gb.showOrphans,
            graphCollectionFilter = gb.collectionFilter,
            isLoading = false,
            recentlyDeleted = gb.recentlyDeleted,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LibraryUiState(),
    )

    init {
        viewModelScope.launch {
            repository.seedStarterWikiIfEmpty()
        }
    }

    private fun buildGraphData(
        notes: List<NoteWithStats>,
        links: List<WikiLinkEntity>,
        showOrphans: Boolean,
        collectionFilter: String?,
    ): GraphData {
        val notesById = notes.associateBy { it.note.id }
        val notesByTitle = notes.associateBy { it.note.titleLower }
        val edgeSet = linkedSetOf<Pair<String, String>>()
        val degreeMap = mutableMapOf<String, Int>()
        for (link in links) {
            val targetId = link.resolvedTargetDocId ?: notesByTitle[link.targetTitleLower]?.note?.id
            if (targetId != null && targetId != link.sourceDocId && targetId in notesById && link.sourceDocId in notesById) {
                val key = if (link.sourceDocId < targetId) link.sourceDocId to targetId else targetId to link.sourceDocId
                if (edgeSet.add(key)) {
                    degreeMap[link.sourceDocId] = (degreeMap[link.sourceDocId] ?: 0) + 1
                    degreeMap[targetId] = (degreeMap[targetId] ?: 0) + 1
                }
            }
        }
        val nodes = notes
            .filter { item ->
                val matchesCol = collectionFilter == null || item.note.collection.equals(collectionFilter, ignoreCase = true)
                val isOrphan = (degreeMap[item.note.id] ?: 0) == 0
                matchesCol && (showOrphans || !isOrphan)
            }
            .map { item ->
                GraphNode(
                    id = item.note.id,
                    title = item.note.title,
                    collection = item.note.collection,
                    degree = degreeMap[item.note.id] ?: 0,
                    backlinkCount = item.backlinkCount,
                    outgoingCount = item.outgoingCount,
                )
            }
        val nodeIds = nodes.map { it.id }.toSet()
        val edges = edgeSet
            .filter { it.first in nodeIds && it.second in nodeIds }
            .map { GraphEdge(it.first, it.second) }
        return GraphData(nodes = nodes, edges = edges)
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun setFilter(filter: LibraryFilter) {
        activeFilter.value = filter
    }

    fun selectCollection(collection: String?) {
        selectedCollection.value = if (selectedCollection.value == collection) null else collection
    }

    fun selectTag(tag: String?) {
        selectedTag.value = if (selectedTag.value == tag) null else tag
    }

    fun clearAllFilters() {
        searchQuery.value = ""
        activeFilter.value = LibraryFilter.ALL
        selectedCollection.value = null
        selectedTag.value = null
    }

    fun toggleShowOrphansInGraph() {
        showOrphansInGraph.update { !it }
    }

    fun setGraphCollectionFilter(collection: String?) {
        graphCollectionFilter.value = if (graphCollectionFilter.value == collection) null else collection
    }

    private var isCreatingNote: Boolean = false

    fun createNote(template: NoteTemplate, defaultCollection: String, onCreated: (String) -> Unit) {
        if (isCreatingNote) return
        isCreatingNote = true
        viewModelScope.launch {
            try {
                val note = repository.createNoteFromTemplate(
                    template = template,
                    defaultCollection = defaultCollection,
                )
                onCreated(note.id)
            } finally {
                isCreatingNote = false
            }
        }
    }

    fun createNoteWithTitle(title: String, defaultCollection: String, onCreated: (String) -> Unit) {
        if (isCreatingNote) return
        isCreatingNote = true
        viewModelScope.launch {
            try {
                val clean = title.trim().ifEmpty { "Untitled Note" }
                val note = repository.createNote(
                    title = clean,
                    content = "# $clean\n\n",
                    collection = defaultCollection,
                )
                onCreated(note.id)
            } finally {
                isCreatingNote = false
            }
        }
    }

    fun openOrCreateDailyNote(onReady: (String) -> Unit) {
        if (isCreatingNote) return
        isCreatingNote = true
        viewModelScope.launch {
            try {
                val note = repository.openOrCreateDailyNote()
                onReady(note.id)
            } finally {
                isCreatingNote = false
            }
        }
    }

    fun importFromSaf(uri: Uri, linkInPlace: Boolean, collection: String, onImported: (String) -> Unit) {
        viewModelScope.launch {
            val note = repository.importFromSafUri(uri, linkInPlace, collection)
            onImported(note.id)
        }
    }

    fun togglePin(noteId: String) {
        viewModelScope.launch { repository.togglePin(noteId) }
    }

    fun moveToCollection(noteId: String, collection: String) {
        viewModelScope.launch { repository.moveToCollection(noteId, collection) }
    }

    fun duplicateNote(noteId: String) {
        viewModelScope.launch { repository.duplicateNote(noteId) }
    }

    fun renameNote(noteId: String, newTitle: String, updateLinks: Boolean) {
        viewModelScope.launch {
            val note = repository.getNoteById(noteId) ?: return@launch
            val content = when (val res = repository.readNoteContent(note)) {
                is com.example.data.DocumentReadResult.Success -> res.content
            }
            repository.saveNoteContent(noteId, newTitle, content, updateLinksOnRename = updateLinks)
        }
    }

    fun deleteNote(noteId: String, onDeleted: (String) -> Unit) {
        viewModelScope.launch {
            val deleted = repository.deleteNote(noteId) ?: return@launch
            recentlyDeleted.value = deleted
            onDeleted(deleted.first.title)
        }
    }

    fun undoDelete() {
        val pending = recentlyDeleted.value ?: return
        recentlyDeleted.value = null
        viewModelScope.launch {
            repository.restoreNote(pending.first, pending.second)
        }
    }

    fun clearRecentlyDeleted() {
        recentlyDeleted.value = null
    }

    private data class FilterBundle(
        val query: String,
        val filter: LibraryFilter,
        val collection: String?,
        val tag: String?,
    )

    private data class GraphBundle(
        val showOrphans: Boolean,
        val collectionFilter: String?,
        val recentlyDeleted: Pair<NoteEntity, String>?,
    )

    companion object {
        fun factory(repository: KnowledgeRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return LibraryViewModel(repository) as T
                }
            }
    }
}
