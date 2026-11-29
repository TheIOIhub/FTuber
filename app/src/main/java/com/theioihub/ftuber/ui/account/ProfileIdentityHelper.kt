package com.theioihub.ftuber.ui.account

import com.theioihub.ftuber.domain.model.Account
import com.theioihub.ftuber.domain.model.AccountState

/**
 * Pure, resource-free decision for the Profile identity line. The Compose layer supplies the
 * resolved [signedInLabel] / [guestLabel] strings from string resources.
 */
internal fun profileDisplayName(
    state: AccountState,
    account: Account,
    signedInLabel: String,
    guestLabel: String,
): String = account.name ?: account.email ?: if (state is AccountState.SignedIn) signedInLabel else guestLabel
