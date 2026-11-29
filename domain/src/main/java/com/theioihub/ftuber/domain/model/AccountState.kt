package com.theioihub.ftuber.domain.model

sealed interface AccountState {
    data object SignedOut : AccountState

    data class SignedIn(
        val account: Account,
    ) : AccountState

    /** Identity is known but the access token could not be refreshed silently. */
    data class Expired(
        val account: Account,
    ) : AccountState
}
