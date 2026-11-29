package com.theioihub.ftuber.ui.account

import com.theioihub.ftuber.domain.model.Account
import com.theioihub.ftuber.domain.model.AccountState
import org.junit.Assert.assertEquals
import org.junit.Test

/** State-level pin for the Profile identity line (Compose UI tests are out of scope). */
class ProfileIdentityTest {
    private val signedInLabel = "Увійшли в акаунт"
    private val guestLabel = "Ви не увійшли в акаунт"

    @Test
    fun signedInNullIdentity_showsSignedInFallback() {
        val account = Account(null, null, null)

        assertEquals(
            signedInLabel,
            profileDisplayName(AccountState.SignedIn(account), account, signedInLabel, guestLabel),
        )
    }

    @Test
    fun signedInWithName_keepsRealName() {
        val account = Account("Олена", "olena@example.test", null)

        assertEquals(
            "Олена",
            profileDisplayName(AccountState.SignedIn(account), account, signedInLabel, guestLabel),
        )
    }

    @Test
    fun signedInWithEmail_keepsRealEmail() {
        val account = Account(null, "olena@example.test", null)

        assertEquals(
            "olena@example.test",
            profileDisplayName(AccountState.SignedIn(account), account, signedInLabel, guestLabel),
        )
    }

    @Test
    fun expiredNullIdentity_keepsGuestFallback() {
        val account = Account(null, null, null)

        assertEquals(
            guestLabel,
            profileDisplayName(AccountState.Expired(account), account, signedInLabel, guestLabel),
        )
    }

    @Test
    fun signedOutNullIdentity_keepsGuestFallback() {
        val account = Account(null, null, null)

        assertEquals(
            guestLabel,
            profileDisplayName(AccountState.SignedOut, account, signedInLabel, guestLabel),
        )
    }
}
