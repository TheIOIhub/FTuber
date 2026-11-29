package com.theioihub.ftuber.ui.channel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.model.ChannelDetails
import com.theioihub.ftuber.domain.repository.VideoRepository
import com.theioihub.ftuber.ui.common.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Owns one public channel: a header plus its deduped, paged uploads. */
@HiltViewModel
class ChannelViewModel
    @Inject
    constructor(
        private val repo: VideoRepository,
    ) : ViewModel() {
        private val _state = MutableStateFlow<UiState<ChannelDetails>>(UiState.Loading)
        val state: StateFlow<UiState<ChannelDetails>> = _state.asStateFlow()

        /** Non-fatal failure of an extra page; the loaded uploads stay visible. */
        private val _loadMoreError = MutableStateFlow<Throwable?>(null)
        val loadMoreError: StateFlow<Throwable?> = _loadMoreError.asStateFlow()

        private var channelId: String = ""
        private var continuation: String? = null
        private var loadJob: Job? = null

        fun load(channelId: String) {
            loadJob?.cancel()
            this.channelId = channelId
            continuation = null
            _loadMoreError.value = null
            _state.value = UiState.Loading
            loadJob =
                viewModelScope.launch {
                    repo.channel(channelId, null).fold(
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
                    repo.channel(channelId, next).fold(
                        onSuccess = { page ->
                            _loadMoreError.value = null
                            applyPage(page, append = true)
                        },
                        onFailure = { error ->
                            _loadMoreError.value = error
                            val latest = _state.value as? UiState.Success ?: current
                            _state.value = latest.copy(isRefreshing = false)
                        },
                    )
                }
        }

        /** A failed extra page is retried with the same continuation token. */
        fun retryLoadMore() {
            _loadMoreError.value = null
            loadMore()
        }

        private fun applyPage(
            page: ChannelDetails,
            append: Boolean,
        ) {
            val current = _state.value as? UiState.Success
            // Continuation responses carry only tiles. Keep the header from the
            // first page instead of replacing it with blank fields.
            val merged =
                if (append && current != null) {
                    current.data.copy(
                        videos = (current.data.videos + page.videos).distinctBy { it.id },
                        continuation = page.continuation,
                    )
                } else {
                    page
                }
            continuation = page.continuation
            _state.value = UiState.Success(merged)
        }
    }
