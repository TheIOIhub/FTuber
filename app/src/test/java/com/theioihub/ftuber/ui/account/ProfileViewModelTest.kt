package com.theioihub.ftuber.ui.account

import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.model.Account
import com.theioihub.ftuber.domain.model.AccountState
import com.theioihub.ftuber.domain.model.DeviceLoginChallenge
import com.theioihub.ftuber.domain.repository.AccountRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {
    @get:Rule
    val mainDispatcher = ProfileMainDispatcherRule()

    @Test
    fun profile_signOutClearsState() =
        runTest(mainDispatcher.dispatcher) {
            val account = Account(name = "The IOI Hub", email = "owner@example.test", avatarUrl = null)
            val repo = FakeAccounts(AccountState.SignedIn(account))
            val viewModel = ProfileViewModel(repo)
            advanceUntilIdle()

            assertEquals(AccountState.SignedIn(account), viewModel.state.value)

            viewModel.signOut()
            advanceUntilIdle()

            assertEquals(AccountState.SignedOut, viewModel.state.value)
            assertEquals(1, repo.signOutCalls)
            assertTrue(viewModel.needsSignIn.value)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun profile_signedOutShowsSignInRow() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeAccounts(AccountState.SignedOut)
            val viewModel = ProfileViewModel(repo)
            advanceUntilIdle()

            assertEquals(AccountState.SignedOut, viewModel.state.value)
            assertTrue(viewModel.needsSignIn.value)
            assertEquals(0, repo.accessTokenCalls)
            viewModel.viewModelScope.cancel()
        }

    /** Review round 1: an expired session must offer the same re-sign-in action as SignedOut. */
    @Test
    fun profile_expiredShowsSignInAction() =
        runTest(mainDispatcher.dispatcher) {
            val account = Account(name = "The IOI Hub", email = "owner@example.test", avatarUrl = null)
            val repo = FakeAccounts(AccountState.Expired(account))
            val viewModel = ProfileViewModel(repo)
            advanceUntilIdle()

            assertEquals(AccountState.Expired(account), viewModel.state.value)
            assertTrue(viewModel.needsSignIn.value)
            assertEquals(0, repo.accessTokenCalls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun profile_signedInHidesSignInAction() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeAccounts(AccountState.SignedIn(Account("The IOI Hub", "owner@example.test", null)))
            val viewModel = ProfileViewModel(repo)
            advanceUntilIdle()

            assertFalse(viewModel.needsSignIn.value)
            viewModel.viewModelScope.cancel()
        }

    private class FakeAccounts(initial: AccountState) : AccountRepository {
        val stateFlow = MutableStateFlow(initial)
        var signOutCalls = 0
        var accessTokenCalls = 0

        override val state: Flow<AccountState> = stateFlow

        override suspend fun startLogin(): Result<DeviceLoginChallenge> = Result.failure(UnsupportedOperationException())

        override suspend fun accessToken(): Result<String> {
            accessTokenCalls++
            return Result.failure(UnsupportedOperationException())
        }

        override suspend fun invalidateAccessToken(): Result<String> = Result.failure(UnsupportedOperationException())

        override suspend fun completeLogin(deviceCode: String): Result<Account> = Result.failure(UnsupportedOperationException())

        override suspend fun signOut() {
            signOutCalls++
            stateFlow.value = AccountState.SignedOut
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileMainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}
