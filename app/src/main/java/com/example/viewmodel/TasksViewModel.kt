package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.KnowledgeRepository
import com.example.data.TaskWithNote
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class TaskFilter(val label: String) {
    OPEN("Open"),
    ALL("All"),
    COMPLETED("Done"),
}

data class NoteTaskGroup(
    val noteId: String,
    val noteTitle: String,
    val collection: String,
    val tasks: List<TaskWithNote>,
    val totalCountInNote: Int,
    val doneCountInNote: Int,
) {
    val progress: Float
        get() = if (totalCountInNote <= 0) 0f else (doneCountInNote.toFloat() / totalCountInNote.toFloat()).coerceIn(0f, 1f)
}

data class TasksUiState(
    val filter: TaskFilter = TaskFilter.OPEN,
    val selectedCollection: String? = null,
    val availableCollections: List<String> = emptyList(),
    val groups: List<NoteTaskGroup> = emptyList(),
    val openCount: Int = 0,
    val doneCount: Int = 0,
    val totalCount: Int = 0,
    val notesWithTasksCount: Int = 0,
)

class TasksViewModel(
    private val repository: KnowledgeRepository,
) : ViewModel() {

    private val filterFlow = MutableStateFlow(TaskFilter.OPEN)
    private val collectionFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<TasksUiState> = combine(
        repository.allTasksWithNotes,
        filterFlow,
        collectionFlow,
    ) { allTasks, filter, selectedCol ->
        val collections = allTasks.map { it.collection }.distinct().sorted()
        val effectiveCol = selectedCol?.takeIf { it in collections }
        val scopedTasks = if (effectiveCol != null) {
            allTasks.filter { it.collection == effectiveCol }
        } else {
            allTasks
        }

        val openCount = scopedTasks.count { !it.isDone }
        val doneCount = scopedTasks.count { it.isDone }
        val totalCount = scopedTasks.size
        val totalsByNote = scopedTasks.groupBy { it.noteId }

        val filtered = when (filter) {
            TaskFilter.OPEN -> scopedTasks.filter { !it.isDone }
            TaskFilter.ALL -> scopedTasks
            TaskFilter.COMPLETED -> scopedTasks.filter { it.isDone }
        }

        val groups = filtered
            .groupBy { it.noteId }
            .map { (noteId, items) ->
                val noteAll = totalsByNote[noteId].orEmpty()
                val first = items.first()
                NoteTaskGroup(
                    noteId = noteId,
                    noteTitle = first.noteTitle,
                    collection = first.collection,
                    tasks = items.sortedBy { it.lineIndex },
                    totalCountInNote = noteAll.size,
                    doneCountInNote = noteAll.count { it.isDone },
                )
            }
            .sortedWith(
                compareByDescending<NoteTaskGroup> { it.tasks.count { t -> !t.isDone } }
                    .thenBy { it.noteTitle.lowercase() }
            )

        TasksUiState(
            filter = filter,
            selectedCollection = effectiveCol,
            availableCollections = collections,
            groups = groups,
            openCount = openCount,
            doneCount = doneCount,
            totalCount = totalCount,
            notesWithTasksCount = totalsByNote.size,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TasksUiState(),
    )

    init {
        viewModelScope.launch {
            repository.ensureTasksIndexSynced()
        }
    }

    fun setFilter(filter: TaskFilter) {
        filterFlow.value = filter
    }

    fun selectCollection(collection: String?) {
        collectionFlow.value = if (collectionFlow.value == collection) null else collection
    }

    fun toggleTask(noteId: String, lineIndex: Int) {
        viewModelScope.launch {
            repository.toggleTaskInNote(noteId, lineIndex)
        }
    }

    companion object {
        fun factory(repository: KnowledgeRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return TasksViewModel(repository) as T
                }
            }
    }
}
