package com.theioihub.ftuber.ui.notifications

import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.model.Account
import com.theioihub.ftuber.domain.model.AccountState
import com.theioihub.ftuber.ui.common.UiState
import com.theioihub.ftuber.ui.testing.FakeAccounts
import com.theioihub.ftuber.ui.testing.FakeVideos
import com.theioihub.ftuber.ui.testing.Task5DispatcherRule
import com.theioihub.ftuber.ui.testing.video
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationsViewModelTest {
    @get:Rule
    val mainDispatcher = Task5DispatcherRule()

    @Test
    fun notifications_emptyState() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeVideos(notificationsResult = { Result.success(emptyList()) })
            val viewModel = NotificationsViewModel(repo, FakeAccounts(AccountState.SignedIn(Account("Власник", null, null))))

            viewModel.load()
            advanceUntilIdle()

            assertEquals(emptyList<String>(), (viewModel.state.value as UiState.Success).data.map { it.id })
            assertEquals(1, repo.notificationCalls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun notifications_signedOutDoesNotFetch() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeVideos(notificationsResult = { Result.success(listOf(video("n1"))) })
            val accounts = FakeAccounts(AccountState.SignedOut)
            val viewModel = NotificationsViewModel(repo, accounts)

            viewModel.load()
            advanceUntilIdle()

            assertTrue(viewModel.needsSignIn.value)
            assertEquals(0, repo.notificationCalls)
            assertEquals(0, accounts.accessTokenCalls)
            assertEquals(emptyList<String>(), (viewModel.state.value as UiState.Success).data.map { it.id })
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun notifications_refreshRefetches() =
        runTest(mainDispatcher.dispatcher) {
            var page = 0
            val repo =
                FakeVideos(notificationsResult = {
                    page++
                    Result.success(listOf(video("n$page")))
                })
            val viewModel = NotificationsViewModel(repo, FakeAccounts(AccountState.SignedIn(Account("Власник", null, null))))

            viewModel.load()
            advanceUntilIdle()
            viewModel.refresh()
            advanceUntilIdle()

            assertEquals(listOf("n2"), (viewModel.state.value as UiState.Success).data.map { it.id })
            assertEquals(2, repo.notificationCalls)
            viewModel.viewModelScope.cancel()
        }
}
