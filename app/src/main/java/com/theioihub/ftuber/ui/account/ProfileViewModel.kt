package com.theioihub.ftuber.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.model.AccountState
import com.theioihub.ftuber.domain.repository.AccountRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ProfileViewModel
    @Inject
    constructor(
        private val accounts: AccountRepository,
    ) : ViewModel() {
        // Eagerly: the header always reflects the account, even before the first composition.
        val state: StateFlow<AccountState> =
            accounts.state.stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = AccountState.SignedOut,
            )

        fun signOut() {
            viewModelScope.launch { accounts.signOut() }
        }
    }
