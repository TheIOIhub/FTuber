package com.theioihub.ftuber.ui.subscriptions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.model.AccountState
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.domain.repository.AccountRepository
import com.theioihub.ftuber.domain.repository.VideoRepository
import com.theioihub.ftuber.ui.common.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Account-backed subscription feed. No account request is made while signed out. */
@HiltViewModel
class SubscriptionsViewModel
    @Inject
    constructor(
        private val repo: VideoRepository,
        private val accounts: AccountRepository,
    ) : ViewModel() {
        private val _state = MutableStateFlow<UiState<FeedPage>>(UiState.Loading)
        val state: StateFlow<UiState<FeedPage>> = _state.asStateFlow()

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

        fun load() {
            loadJob?.cancel()
            continuation = null
            _state.value = UiState.Loading
            loadPage(continuation = null, append = false)
        }

        fun refresh() = load()

        fun loadMore() {
            val current = _state.value as? UiState.Success ?: return
            val next = continuation ?: return
            if (current.isRefreshing) return
            loadPage(next, append = true)
        }

        private fun loadPage(
            continuation: String?,
            append: Boolean,
        ) {
            loadJob?.cancel()
            loadJob =
                viewModelScope.launch {
                    if (accounts.state.first() !is AccountState.SignedIn) {
                        this@SubscriptionsViewModel.continuation = null
                        _state.value = UiState.Success(FeedPage(emptyList(), null))
                        return@launch
                    }
                    if (append) {
                        val current = _state.value as? UiState.Success ?: return@launch
                        _state.value = current.copy(isRefreshing = true)
                    }
                    repo.subscriptions(continuation).fold(
                        onSuccess = { page ->
                            val existing =
                                if (append) (_state.value as? UiState.Success)?.data?.items.orEmpty() else emptyList()
                            val items = (existing + page.items).distinctBy { it.id }
                            this@SubscriptionsViewModel.continuation = page.continuation
                            _state.value = UiState.Success(FeedPage(items, page.continuation), isRefreshing = false)
                        },
                        onFailure = { error ->
                            if (append) {
                                val current = _state.value as? UiState.Success
                                if (current != null && current.data.items.isNotEmpty()) {
                                    _state.value = current.copy(isRefreshing = false)
                                } else {
                                    _state.value = UiState.Error(error)
                                }
                            } else {
                                _state.value = UiState.Error(error)
                            }
                        },
                    )
                }
        }
    }
