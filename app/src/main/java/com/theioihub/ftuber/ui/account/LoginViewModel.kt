package com.theioihub.ftuber.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.repository.AccountRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The device code is held only in [deviceCode] for polling; the UI state exposes
 * just the short user code, the verification URL and the challenge lifetime.
 */
data class LoginUiState(
    val userCode: String = "",
    val verificationUrl: String = "",
    val expiresInSeconds: Long = 0L,
    val isPolling: Boolean = false,
    val error: Throwable? = null,
)

@HiltViewModel
class LoginViewModel
    @Inject
    constructor(
        private val accounts: AccountRepository,
    ) : ViewModel() {
        private val _state = MutableStateFlow(LoginUiState())
        val state: StateFlow<LoginUiState> = _state.asStateFlow()

        /** Signalled once when the repository has stored a signed-in account. */
        private val _signedIn = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val signedIn: Flow<Unit> = _signedIn.asSharedFlow()

        private var deviceCode: String? = null
        private var loginJob: Job? = null

        fun start() {
            if (loginJob?.isActive == true || _state.value.isPolling) return
            requestCode()
        }

        /** Denial/expiry invalidates the old challenge, so Retry requests a fresh one. */
        fun retry() = requestCode()

        fun cancel() {
            loginJob?.cancel()
            loginJob = null
            deviceCode = null
            _state.value = LoginUiState()
        }

        private fun requestCode() {
            loginJob?.cancel()
            deviceCode = null
            _state.value = LoginUiState(isPolling = true)
            loginJob =
                viewModelScope.launch {
                    accounts.startLogin().fold(
                        onSuccess = { challenge ->
                            currentCoroutineContext().ensureActive()
                            deviceCode = challenge.deviceCode
                            _state.value =
                                LoginUiState(
                                    userCode = challenge.userCode,
                                    verificationUrl = challenge.verificationUrl,
                                    expiresInSeconds = challenge.expiresInSeconds,
                                    isPolling = true,
                                )
                            accounts.completeLogin(challenge.deviceCode).fold(
                                onSuccess = {
                                    currentCoroutineContext().ensureActive()
                                    deviceCode = null
                                    _state.value = _state.value.copy(isPolling = false)
                                    _signedIn.tryEmit(Unit)
                                },
                                onFailure = { error ->
                                    currentCoroutineContext().ensureActive()
                                    deviceCode = null
                                    _state.value = LoginUiState(error = error)
                                },
                            )
                        },
                        onFailure = { error ->
                            currentCoroutineContext().ensureActive()
                            _state.value = LoginUiState(error = error)
                        },
                    )
                }
        }
    }
