package com.theioihub.ftuber.ui.shorts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.model.AccountState
import com.theioihub.ftuber.domain.model.Comment
import com.theioihub.ftuber.domain.model.CommentsPage
import com.theioihub.ftuber.domain.repository.AccountRepository
import com.theioihub.ftuber.domain.repository.VideoRepository
import com.theioihub.ftuber.ui.common.UiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Comments for one clip. Reads stay public; writes are attempted only for a
 * signed-in account. No token is read, logged or persisted here — the repository
 * resolves its own Bearer token for the write endpoints.
 */
class ShortsCommentsViewModel(
    private val videoId: String,
    private val params: String,
    private val repo: VideoRepository,
    private val accounts: AccountRepository,
) : ViewModel() {
    private val _state = MutableStateFlow<UiState<CommentsPage>>(UiState.Loading)
    val state: StateFlow<UiState<CommentsPage>> = _state.asStateFlow()

    /** A blocked write shows a prompt instead of pretending the comment was posted. */
    private val _signInRequired = MutableStateFlow(false)
    val signInRequired: StateFlow<Boolean> = _signInRequired.asStateFlow()

    private val _postError = MutableStateFlow<Throwable?>(null)
    val postError: StateFlow<Throwable?> = _postError.asStateFlow()

    /** A continuation failure keeps the comments already loaded. */
    private val _loadMoreError = MutableStateFlow<Throwable?>(null)
    val loadMoreError: StateFlow<Throwable?> = _loadMoreError.asStateFlow()

    private var continuation: String? = null
    private var loadJob: Job? = null

    fun load() {
        loadJob?.cancel()
        continuation = null
        _loadMoreError.value = null
        _state.value = UiState.Loading
        loadJob =
            viewModelScope.launch {
                repo.comments(videoId, null, params).fold(
                    onSuccess = { page -> applyPage(page, append = false) },
                    onFailure = { error -> _state.value = UiState.Error(error) },
                )
            }
    }

    fun loadMore() {
        val current = _state.value as? UiState.Success ?: return
        val next = continuation ?: return
        if (current.isRefreshing || loadJob?.isActive == true) return
        _state.value = current.copy(isRefreshing = true)
        loadJob =
            viewModelScope.launch {
                repo.comments(videoId, next, params).fold(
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

    fun post(text: String) {
        val body = text.trim()
        if (body.isEmpty()) return
        viewModelScope.launch {
            if (!signedIn()) {
                _signInRequired.value = true
                return@launch
            }
            _signInRequired.value = false
            repo.postComment(body, params).fold(
                onSuccess = {
                    _postError.value = null
                    load()
                },
                onFailure = { error -> _postError.value = error },
            )
        }
    }

    fun postReply(
        commentId: String,
        text: String,
    ) {
        val body = text.trim()
        if (body.isEmpty()) return
        viewModelScope.launch {
            if (!signedIn()) {
                _signInRequired.value = true
                return@launch
            }
            // createReplyParams is the write token; replyContinuation is only
            // for reading the thread and must never be sent to the action endpoint.
            val replyParams =
                (_state.value as? UiState.Success)?.data?.items
                    ?.firstOrNull { it.id == commentId }
                    ?.createReplyParams
                    ?.takeIf { it.isNotBlank() }
            if (replyParams == null) {
                _postError.value = IllegalArgumentException("No reply params for comment $commentId")
                return@launch
            }
            _signInRequired.value = false
            repo.postReply(body, replyParams).fold(
                onSuccess = {
                    _postError.value = null
                    load()
                },
                onFailure = { error -> _postError.value = error },
            )
        }
    }

    /** Clears the one-off feedback shown by the sheet. */
    fun onFeedbackShown() {
        _signInRequired.value = false
        _postError.value = null
    }

    private suspend fun signedIn(): Boolean = accounts.state.first() is AccountState.SignedIn

    private fun applyPage(
        page: CommentsPage,
        append: Boolean,
    ) {
        val current = _state.value as? UiState.Success<CommentsPage>
        val items: List<Comment> =
            if (append && current != null) {
                val seen = current.data.items.mapTo(mutableSetOf()) { it.id }
                current.data.items + page.items.filter { seen.add(it.id) }
            } else {
                page.items.distinctBy { it.id }
            }
        continuation = page.continuation
        _state.value = UiState.Success(CommentsPage(items, page.continuation))
    }
}
