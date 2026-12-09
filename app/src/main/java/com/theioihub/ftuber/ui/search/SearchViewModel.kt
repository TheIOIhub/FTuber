package com.theioihub.ftuber.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.domain.repository.SearchHistoryStore
import com.theioihub.ftuber.domain.repository.SettingsRepository
import com.theioihub.ftuber.domain.repository.VideoRepository
import com.theioihub.ftuber.ui.common.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import javax.inject.Inject

@HiltViewModel
class SearchViewModel
    @Inject
    constructor(
        private val repo: VideoRepository,
        private val historyStore: SearchHistoryStore,
        private val settingsRepository: SettingsRepository,
    ) : ViewModel() {
        private val _query = MutableStateFlow("")
        val query: StateFlow<String> = _query.asStateFlow()

        /** Idle search shows an empty page; history and suggestions live above it. */
        private val _state = MutableStateFlow<UiState<FeedPage>>(UiState.Success(FeedPage(emptyList(), null)))
        val state: StateFlow<UiState<FeedPage>> = _state.asStateFlow()

        private val _suggestions = MutableStateFlow<List<String>>(emptyList())
        val suggestions: StateFlow<List<String>> = _suggestions.asStateFlow()

        /** Past queries, emptied when search history is turned OFF. */
        private val _history = MutableStateFlow<List<String>>(emptyList())
        val history: StateFlow<List<String>> = _history.asStateFlow()

        private val _showThumbnails = MutableStateFlow(true)
        val showThumbnails: StateFlow<Boolean> = _showThumbnails.asStateFlow()

        private var continuation: String? = null
        private var searchJob: Job? = null
        private var suggestionsJob: Job? = null

        /** Cancelled by the settings observer as soon as «Історія пошуку» turns OFF. */
        private var historyWriteJob: Job? = null

        init {
            viewModelScope.launch {
                settingsRepository.settings.collect { settings ->
                    _showThumbnails.value = settings.showSearchThumbnails
                    if (!settings.searchHistory) historyWriteJob?.cancel()
                }
            }
            viewModelScope.launch {
                combine(historyStore.history, settingsRepository.settings) { saved, settings ->
                    if (settings.searchHistory) saved else emptyList()
                }.collect { _history.value = it }
            }
        }

        /** Typed prefix: remote suggestions first, local history as the offline fallback. */
        fun onQueryChange(value: String) {
            _query.value = value
            suggestionsJob?.cancel()
            val trimmed = value.trim()
            if (trimmed.isEmpty()) {
                _suggestions.value = emptyList()
                return
            }
            suggestionsJob =
                viewModelScope.launch {
                    val settings = settingsRepository.settings.first()
                    if (!settings.searchSuggestions) {
                        _suggestions.value = emptyList()
                        return@launch
                    }
                    val remote = repo.suggestions(trimmed).getOrNull().orEmpty()
                    // submit() cancels this job; a late response must not reopen suggestions.
                    if (!isActive) return@launch
                    val local =
                        if (settings.searchHistory) {
                            historyStore.history.first().filter { it.contains(trimmed, ignoreCase = true) }
                        } else {
                            emptyList()
                        }
                    _suggestions.value = remote.ifEmpty { local }.distinct().take(MAX_SUGGESTIONS)
                }
        }

        /** Records the query only when history is enabled, then runs the read-only search. */
        fun submit(value: String) {
            val trimmed = value.trim()
            if (trimmed.isEmpty()) return
            suggestionsJob?.cancel()
            _suggestions.value = emptyList()
            _query.value = trimmed
            historyWriteJob?.cancel()
            historyWriteJob =
                viewModelScope.launch {
                    // Re-read after a suspension point: a toggle landing between submit and
                    // the write is seen here, and the settings observer cancels this job if
                    // the toggle lands while add() is suspending.
                    yield()
                    if (settingsRepository.settings.first().searchHistory) {
                        historyStore.add(trimmed)
                    }
                }
            search(trimmed, continuation = null, append = false)
        }

        fun loadMore() {
            val current = _state.value as? UiState.Success ?: return
            val next = current.data.continuation ?: return
            val trimmed = _query.value.trim()
            if (trimmed.isEmpty() || current.isRefreshing) return
            search(trimmed, continuation = next, append = true)
        }

        /** Retry for the error/empty states; never searches with an empty query. */
        fun refresh() {
            val trimmed = _query.value.trim()
            if (trimmed.isNotEmpty()) search(trimmed, continuation = null, append = false)
        }

        fun clearHistory() {
            viewModelScope.launch { historyStore.clear() }
        }

        private fun search(
            query: String,
            continuation: String?,
            append: Boolean,
        ) {
            searchJob?.cancel()
            searchJob =
                viewModelScope.launch {
                    val current = _state.value
                    if (current is UiState.Success) _state.value = current.copy(isRefreshing = true)
                    repo.search(query, continuation).fold(
                        onSuccess = { page ->
                            val existing =
                                if (append) (_state.value as? UiState.Success)?.data?.items.orEmpty() else emptyList()
                            val items = (existing + page.items).distinctBy { it.id }
                            this@SearchViewModel.continuation = page.continuation
                            _state.value = UiState.Success(page.copy(items = items), isRefreshing = false)
                        },
                        onFailure = { error ->
                            val previous = _state.value
                            if (previous is UiState.Success && previous.data.items.isNotEmpty()) {
                                _state.value = previous.copy(isRefreshing = false)
                            } else {
                                _state.value = UiState.Error(error)
                            }
                        },
                    )
                }
        }

        private companion object {
            const val MAX_SUGGESTIONS = 8
        }
    }
