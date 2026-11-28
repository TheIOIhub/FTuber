package com.theioihub.ftuber.ui.shorts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.model.Short
import com.theioihub.ftuber.domain.model.ShortsPage
import com.theioihub.ftuber.domain.model.VideoDetails
import com.theioihub.ftuber.domain.repository.VideoRepository
import com.theioihub.ftuber.domain.util.ShortsMerger
import com.theioihub.ftuber.ui.common.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Owns the deduped Shorts feed and resolves each clip's stream only when asked. */
@HiltViewModel
class ShortsViewModel
    @Inject
    constructor(
        private val repo: VideoRepository,
    ) : ViewModel() {
        private val _state = MutableStateFlow<UiState<List<Short>>>(UiState.Loading)
        val state: StateFlow<UiState<List<Short>>> = _state.asStateFlow()

        /** Absent = not resolved yet; `null` = resolved but no playable stream. */
        private val _streams = MutableStateFlow<Map<String, VideoDetails?>>(emptyMap())
        val streams: StateFlow<Map<String, VideoDetails?>> = _streams.asStateFlow()

        private var continuation: String? = null
        private var loadJob: Job? = null
        private val resolving = mutableSetOf<String>()

        fun load() {
            loadJob?.cancel()
            continuation = null
            _state.value = UiState.Loading
            loadJob =
                viewModelScope.launch {
                    repo.shorts(null).fold(
                        onSuccess = { page -> applyPage(page, append = false) },
                        onFailure = { error -> _state.value = UiState.Error(error) },
                    )
                }
        }

        fun loadMore() {
            val current = _state.value as? UiState.Success ?: return
            val next = continuation ?: return
            if (current.isRefreshing) return
            _state.value = current.copy(isRefreshing = true)
            loadJob =
                viewModelScope.launch {
                    repo.shorts(next).fold(
                        onSuccess = { page -> applyPage(page, append = true) },
                        onFailure = { _state.value = current.copy(isRefreshing = false) },
                    )
                }
        }

        fun refresh() {
            _streams.value = emptyMap()
            resolving.clear()
            val previous = _state.value as? UiState.Success
            loadJob?.cancel()
            _state.value = if (previous != null) previous.copy(isRefreshing = true) else UiState.Loading
            loadJob =
                viewModelScope.launch {
                    repo.shorts(null).fold(
                        onSuccess = { page -> applyPage(page, append = false) },
                        onFailure = { error ->
                            _state.value =
                                if (previous != null) {
                                    previous.copy(isRefreshing = false)
                                } else {
                                    UiState.Error(error)
                                }
                        },
                    )
                }
        }

        /** Lazy, in-memory only: signed stream URLs are never cached on disk. */
        fun resolve(videoId: String) {
            if (_streams.value.containsKey(videoId) || !resolving.add(videoId)) return
            viewModelScope.launch {
                try {
                    repo.videoDetails(videoId, null).fold(
                        onSuccess = { details -> _streams.value = _streams.value + (videoId to details) },
                        onFailure = { _streams.value = _streams.value + (videoId to null) },
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } finally {
                    resolving.remove(videoId)
                }
            }
        }

        private fun applyPage(
            page: ShortsPage,
            append: Boolean,
        ) {
            val current = _state.value as? UiState.Success
            val items =
                if (append && current != null) {
                    ShortsMerger.merge(current.data, page)
                } else {
                    page.items
                }
            continuation = page.continuation
            _state.value = UiState.Success(items)
        }
    }
