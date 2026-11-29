package com.theioihub.ftuber.ui.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.model.AccountState
import com.theioihub.ftuber.domain.model.Video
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

/** Account notifications; there is no continuation, so only load/refresh apply. */
@HiltViewModel
class NotificationsViewModel
    @Inject
    constructor(
        private val repo: VideoRepository,
        private val accounts: AccountRepository,
    ) : ViewModel() {
        private val _state = MutableStateFlow<UiState<List<Video>>>(UiState.Loading)
        val state: StateFlow<UiState<List<Video>>> = _state.asStateFlow()

        val needsSignIn: StateFlow<Boolean> =
            accounts.state
                .map { it !is AccountState.SignedIn }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.Eagerly,
                    initialValue = true,
                )

        private var loadJob: Job? = null

        fun load() {
            loadJob?.cancel()
            _state.value = UiState.Loading
            loadJob =
                viewModelScope.launch {
                    if (accounts.state.first() !is AccountState.SignedIn) {
                        _state.value = UiState.Success(emptyList())
                        return@launch
                    }
                    repo.notifications().fold(
                        onSuccess = { items -> _state.value = UiState.Success(items) },
                        onFailure = { error -> _state.value = UiState.Error(error) },
                    )
                }
        }

        fun refresh() = load()
    }
