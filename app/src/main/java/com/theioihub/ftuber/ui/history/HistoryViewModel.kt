package com.theioihub.ftuber.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.data.datastore.HistorySourceStore
import com.theioihub.ftuber.data.db.dao.VideoDao
import com.theioihub.ftuber.data.db.entity.VideoEntity
import com.theioihub.ftuber.domain.model.AccountState
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.domain.repository.AccountRepository
import com.theioihub.ftuber.domain.repository.PlaybackPositionRepository
import com.theioihub.ftuber.domain.repository.SettingsRepository
import com.theioihub.ftuber.domain.repository.VideoRepository
import com.theioihub.ftuber.ui.common.Feedback
import com.theioihub.ftuber.ui.common.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * History source is a display choice: local rows come from Room, YouTube rows
 * come from the authenticated account feed. Remote rows are never written back
 * to Room, and a signed-out user never triggers an account request.
 */
@HiltViewModel
class HistoryViewModel
    @Inject
    constructor(
        private val repo: VideoRepository,
        private val accounts: AccountRepository,
        private val videoDao: VideoDao,
        private val settings: HistorySourceStore,
        private val positionsRepo: PlaybackPositionRepository,
        private val settingsRepository: SettingsRepository,
    ) : ViewModel() {
        private val _state = MutableStateFlow<UiState<FeedPage>>(UiState.Loading)
        val state: StateFlow<UiState<FeedPage>> = _state.asStateFlow()

        /** Same indicator source as Home; empty while «Позиції в списках» is OFF. */
        private val _positions = MutableStateFlow<Map<String, Long>>(emptyMap())
        val positions: StateFlow<Map<String, Long>> = _positions.asStateFlow()

        /** True when a failed YouTube load was replaced by the local feed. */
        private val _remoteFallback = MutableStateFlow(false)
        val remoteFallback: StateFlow<Boolean> = _remoteFallback.asStateFlow()

        /** One-off, non-fatal failure of an extra page; the loaded pages stay visible. */
        private val _feedback = MutableSharedFlow<Feedback>(extraBufferCapacity = 1)
        val feedback: Flow<Feedback> = _feedback.asSharedFlow()

        val useRemoteHistory: StateFlow<Boolean> =
            settings.useRemoteHistory.stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = false,
            )

        /** Signed-out and expired sessions both need the re-sign-in prompt. */
        val needsSignIn: StateFlow<Boolean> =
            accounts.state
                .map { it !is AccountState.SignedIn }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.Eagerly,
                    initialValue = true,
                )

        private var continuation: String? = null
        private var loadJob: Job? = null

        init {
            viewModelScope.launch {
                // all() is a suspend repository read, so it must be opened in a coroutine.
                combine(
                    positionsRepo.all(),
                    settingsRepository.settings.map { it.positionsInLists },
                ) { saved, enabled -> if (enabled) saved else emptyMap() }
                    .collect { _positions.value = it }
            }
        }

        fun load() = load(remoteOverride = null)

        fun refresh() = load(remoteOverride = null)

        fun setUseRemoteHistory(value: Boolean) {
            if (value == useRemoteHistory.value) return
            viewModelScope.launch {
                settings.setUseRemoteHistory(value)
                load(remoteOverride = value)
            }
        }

        fun loadMore() {
            val current = _state.value as? UiState.Success ?: return
            val next = continuation ?: return
            if (current.isRefreshing) return
            loadJob?.cancel()
            loadJob =
                viewModelScope.launch {
                    loadRemotePage(next, append = true)
                }
        }

        private fun load(remoteOverride: Boolean?) {
            loadJob?.cancel()
            continuation = null
            _remoteFallback.value = false
            _state.value = UiState.Loading
            loadJob =
                viewModelScope.launch {
                    // Read the persisted source directly: the StateFlow mirror may
                    // not have collected its first value before an early load().
                    val remote = remoteOverride ?: settings.useRemoteHistory.first()
                    if (remote) {
                        loadRemotePage(continuation = null, append = false)
                    } else {
                        showLocalHistory()
                    }
                }
        }

        private suspend fun loadRemotePage(
            continuation: String?,
            append: Boolean,
        ) {
            // Check the account before any repository call: an expired session
            // gets the same honest sign-in prompt as a signed-out one.
            if (accounts.state.first() !is AccountState.SignedIn) {
                showLocalHistory()
                return
            }
            if (append) {
                val current = _state.value as? UiState.Success ?: return
                _state.value = current.copy(isRefreshing = true)
            }
            repo.accountHistory(continuation).fold(
                onSuccess = { page ->
                    val existing = if (append) (_state.value as? UiState.Success)?.data?.items.orEmpty() else emptyList()
                    val items = (existing + page.items).distinctBy { it.id }
                    this@HistoryViewModel.continuation = page.continuation
                    _remoteFallback.value = false
                    _state.value = UiState.Success(FeedPage(items, page.continuation), isRefreshing = false)
                },
                onFailure = { error ->
                    val current = _state.value as? UiState.Success
                    if (append && current != null && current.data.items.isNotEmpty()) {
                        // Keep the YouTube pages already loaded; only the extra page failed.
                        _state.value = current.copy(isRefreshing = false)
                        _feedback.tryEmit(Feedback.LoadMoreFailed)
                    } else {
                        _remoteFallback.value = true
                        showLocalHistory()
                    }
                },
            )
        }

        private suspend fun showLocalHistory() {
            val videos = videoDao.observeAll().first().map(VideoEntity::toDomain)
            continuation = null
            _state.value = UiState.Success(FeedPage(videos, null), isRefreshing = false)
        }
    }
