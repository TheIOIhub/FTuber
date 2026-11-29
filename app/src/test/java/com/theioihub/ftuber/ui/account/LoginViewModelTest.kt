package com.theioihub.ftuber.ui.account

import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.model.Account
import com.theioihub.ftuber.domain.model.AccountState
import com.theioihub.ftuber.domain.model.DeviceLoginChallenge
import com.theioihub.ftuber.domain.repository.AccountRepository
import kotlinx.coroutines.CompletableDeferred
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {
    @get:Rule
    val mainDispatcher = LoginMainDispatcherRule()

    @Test
    fun login_showsCodeAndPollsUntilSuccess() =
        runTest(mainDispatcher.dispatcher) {
            val gate = CompletableDeferred<Unit>()
            val repo = FakeAccounts(pollGate = gate)
            val viewModel = LoginViewModel(repo)

            viewModel.start()
            advanceUntilIdle()

            val pending = viewModel.state.value
            assertEquals("ABCD-EFGH", pending.userCode)
            assertEquals("https://www.google.com/device", pending.verificationUrl)
            assertEquals(1_800L, pending.expiresInSeconds)
            assertTrue(pending.isPolling)
            assertNull(pending.error)
            assertEquals(1, repo.startCalls)

            gate.complete(Unit)
            advanceUntilIdle()

            assertFalse(viewModel.state.value.isPolling)
            assertNull(viewModel.state.value.error)
            assertEquals(listOf("DEVICE-SECRET"), repo.completedCodes)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun login_deniedShowsRetry() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeAccounts(
                    loginResult = { Result.failure(IOException("access_denied")) },
                )
            val viewModel = LoginViewModel(repo)

            viewModel.start()
            advanceUntilIdle()

            assertTrue(viewModel.state.value.error is IOException)
            assertFalse(viewModel.state.value.isPolling)

            viewModel.retry()
            advanceUntilIdle()

            assertEquals(2, repo.startCalls)
            assertEquals(2, repo.completedCodes.size)
            assertFalse(viewModel.state.value.isPolling)
            assertTrue(viewModel.state.value.error is IOException)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun login_cancelStopsPolling() =
        runTest(mainDispatcher.dispatcher) {
            val gate = CompletableDeferred<Unit>()
            val repo = FakeAccounts(pollGate = gate)
            val viewModel = LoginViewModel(repo)

            viewModel.start()
            advanceUntilIdle()
            assertTrue(viewModel.state.value.isPolling)

            viewModel.cancel()

            assertFalse(viewModel.state.value.isPolling)
            assertEquals("", viewModel.state.value.userCode)
            assertNull(viewModel.state.value.error)

            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, repo.startCalls)
            assertEquals(1, repo.completedCodes.size)
            assertNull(viewModel.state.value.error)
            viewModel.viewModelScope.cancel()
        }

    private class FakeAccounts(
        val pollGate: CompletableDeferred<Unit>? = null,
        val loginResult: (String) -> Result<Account> = { Result.success(Account("The IOI Hub", "owner@example.test", null)) },
    ) : AccountRepository {
        val stateFlow = MutableStateFlow<AccountState>(AccountState.SignedOut)
        var startCalls = 0
        val completedCodes = mutableListOf<String>()

        override val state: Flow<AccountState> = stateFlow

        override suspend fun startLogin(): Result<DeviceLoginChallenge> {
            startCalls++
            return Result.success(
                DeviceLoginChallenge(
                    deviceCode = "DEVICE-SECRET",
                    userCode = "ABCD-EFGH",
                    verificationUrl = "https://www.google.com/device",
                    intervalSeconds = 5L,
                    expiresInSeconds = 1_800L,
                ),
            )
        }

        override suspend fun accessToken(): Result<String> = Result.success("token")

        override suspend fun invalidateAccessToken(): Result<String> = Result.success("token")

        override suspend fun completeLogin(deviceCode: String): Result<Account> {
            completedCodes += deviceCode
            pollGate?.await()
            return loginResult(deviceCode)
        }

        override suspend fun signOut() = Unit
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LoginMainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}
