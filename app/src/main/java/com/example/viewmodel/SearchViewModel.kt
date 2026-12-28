package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.KnowledgeRepository
import com.example.data.PreferencesRepository
import com.example.search.FullTextSearchEngine
import com.example.search.FullTextSearchResult
import com.example.search.ParsedSearchQuery
import com.example.search.SearchSort
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val parsedQuery: ParsedSearchQuery = ParsedSearchQuery(),
    val selectedCollection: String? = null,
    val selectedTag: String? = null,
    val pinnedOnly: Boolean = false,
    val deviceOnly: Boolean = false,
    val sort: SearchSort = SearchSort.RELEVANCE,
    val showSyntaxHints: Boolean = false,
    val results: List<FullTextSearchResult> = emptyList(),
    val totalMatches: Int = 0,
    val isSearching: Boolean = false,
    val recentSearches: List<String> = emptyList(),
    val paletteResults: List<FullTextSearchResult> = emptyList(),
) {
    val hasActiveCriteria: Boolean
        get() = query.isNotBlank() ||
            selectedCollection != null ||
            selectedTag != null ||
            pinnedOnly ||
            deviceOnly
}

class SearchViewModel(
    private val repository: KnowledgeRepository,
    private val preferencesRepository: PreferencesRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var paletteSearchJob: Job? = null

    init {
        viewModelScope.launch {
            repository.ensureFtsIndexSynced()
        }
        viewModelScope.launch {
            preferencesRepository.preferences.collect { prefs ->
                _uiState.update { it.copy(recentSearches = prefs.recentSearchQueries) }
            }
        }
        // Re-run active search automatically whenever underlying note metadata changes
        viewModelScope.launch {
            repository.allNotes.collect {
                if (_uiState.value.hasActiveCriteria) {
                    executeSearch(debounceMs = 0L)
                }
            }
        }
    }

    fun onQueryChanged(query: String) {
        val parsed = FullTextSearchEngine.parseQuery(query)
        _uiState.update {
            it.copy(
                query = query,
                parsedQuery = parsed,
            )
        }
        executeSearch(debounceMs = 110L)
    }

    fun appendSyntaxToken(token: String) {
        val current = _uiState.value.query.trimEnd()
        val next = if (current.isEmpty()) token else "$current $token"
        onQueryChanged(next)
    }

    fun toggleSyntaxHints() {
        _uiState.update { it.copy(showSyntaxHints = !it.showSyntaxHints) }
    }

    fun togglePinnedOnly() {
        _uiState.update { it.copy(pinnedOnly = !it.pinnedOnly) }
        executeSearch(debounceMs = 0L)
    }

    fun toggleDeviceOnly() {
        _uiState.update { it.copy(deviceOnly = !it.deviceOnly) }
        executeSearch(debounceMs = 0L)
    }

    fun selectCollection(collection: String?) {
        _uiState.update {
            it.copy(selectedCollection = if (it.selectedCollection == collection) null else collection)
        }
        executeSearch(debounceMs = 0L)
    }

    fun selectTag(tag: String?) {
        _uiState.update {
            it.copy(selectedTag = if (it.selectedTag == tag) null else tag)
        }
        executeSearch(debounceMs = 0L)
    }

    fun setSort(sort: SearchSort) {
        if (_uiState.value.sort == sort) return
        _uiState.update { it.copy(sort = sort) }
        executeSearch(debounceMs = 0L)
    }

    fun clearAll() {
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                query = "",
                parsedQuery = ParsedSearchQuery(),
                selectedCollection = null,
                selectedTag = null,
                pinnedOnly = false,
                deviceOnly = false,
                results = emptyList(),
                totalMatches = 0,
                isSearching = false,
            )
        }
    }

    fun applyRecentSearch(query: String) {
        onQueryChanged(query)
        recordCurrentSearch()
    }

    fun recordCurrentSearch() {
        val q = _uiState.value.query.trim()
        if (q.length >= 2) {
            viewModelScope.launch {
                preferencesRepository.recordRecentSearch(q)
            }
        }
    }

    fun removeRecentSearch(query: String) {
        viewModelScope.launch {
            preferencesRepository.removeRecentSearch(query)
        }
    }

    fun clearRecentSearches() {
        viewModelScope.launch {
            preferencesRepository.clearRecentSearches()
        }
    }

    fun searchForPalette(rawQuery: String) {
        paletteSearchJob?.cancel()
        val clean = rawQuery.trim()
        if (clean.isEmpty() || clean.startsWith(">")) {
            _uiState.update { it.copy(paletteResults = emptyList()) }
            return
        }
        paletteSearchJob = viewModelScope.launch {
            delay(80L)
            val result = repository.fullTextSearch(
                rawQuery = clean,
                sort = SearchSort.RELEVANCE,
                maxSnippetsPerNote = 1,
            )
            _uiState.update { it.copy(paletteResults = result.items) }
        }
    }

    private fun executeSearch(debounceMs: Long) {
        searchJob?.cancel()
        val s = _uiState.value
        if (!s.hasActiveCriteria) {
            _uiState.update { it.copy(results = emptyList(), totalMatches = 0, isSearching = false) }
            return
        }
        _uiState.update { it.copy(isSearching = true) }
        searchJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            val snapshot = _uiState.value
            val exec = repository.fullTextSearch(
                rawQuery = snapshot.query,
                collectionFilter = snapshot.selectedCollection,
                tagFilter = snapshot.selectedTag,
                pinnedOnly = snapshot.pinnedOnly,
                deviceOnly = snapshot.deviceOnly,
                sort = snapshot.sort,
                maxSnippetsPerNote = 3,
            )
            _uiState.update {
                it.copy(
                    parsedQuery = exec.parsed,
                    results = exec.items,
                    totalMatches = exec.totalMatches,
                    isSearching = false,
                )
            }
        }
    }

    companion object {
        fun factory(
            repository: KnowledgeRepository,
            preferencesRepository: PreferencesRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return SearchViewModel(repository, preferencesRepository) as T
            }
        }
    }
}
