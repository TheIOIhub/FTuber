package com.theioihub.ftuber.ui.history

import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.model.Account
import com.theioihub.ftuber.domain.model.AccountState
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.ui.common.UiState
import com.theioihub.ftuber.ui.testing.FakeAccounts
import com.theioihub.ftuber.ui.testing.FakeHistoryStore
import com.theioihub.ftuber.ui.testing.FakeVideoDao
import com.theioihub.ftuber.ui.testing.FakeVideos
import com.theioihub.ftuber.ui.testing.Task5DispatcherRule
import com.theioihub.ftuber.ui.testing.video
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModelTest {
    @get:Rule
    val mainDispatcher = Task5DispatcherRule()

    @Test
    fun history_localByDefault() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeVideos(historyPages = mutableListOf(FeedPage(listOf(video("remote-1")), null)))
            val dao = FakeVideoDao(listOf(video("local-1")))
            val viewModel =
                HistoryViewModel(
                    repo = repo,
                    accounts = FakeAccounts(AccountState.SignedIn(Account("Власник", null, null))),
                    videoDao = dao,
                    settings = FakeHistoryStore(initial = false),
                )

            viewModel.load()
            advanceUntilIdle()

            assertFalse(viewModel.useRemoteHistory.value)
            assertEquals(listOf("local-1"), (viewModel.state.value as UiState.Success).data.items.map { it.id })
            assertEquals(0, repo.historyCalls.size)
            assertEquals(0, dao.upsertCalls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun history_remoteSwitchDoesNotWriteLocalRows() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideos(
                    historyPages =
                        mutableListOf(
                            FeedPage(listOf(video("remote-1")), "c1"),
                            FeedPage(listOf(video("remote-2")), null),
                        ),
                )
            val dao = FakeVideoDao(listOf(video("local-1")))
            val store = FakeHistoryStore(initial = false)
            val viewModel =
                HistoryViewModel(
                    repo = repo,
                    accounts = FakeAccounts(AccountState.SignedIn(Account("Власник", null, null))),
                    videoDao = dao,
                    settings = store,
                )

            viewModel.load()
            advanceUntilIdle()
            viewModel.setUseRemoteHistory(true)
            advanceUntilIdle()

            assertTrue(viewModel.useRemoteHistory.value)
            assertEquals(1, store.setCalls)
            assertEquals(listOf("remote-1"), (viewModel.state.value as UiState.Success).data.items.map { it.id })

            viewModel.loadMore()
            advanceUntilIdle()

            assertEquals(
                listOf("remote-1", "remote-2"),
                (viewModel.state.value as UiState.Success).data.items.map { it.id },
            )
            assertEquals(listOf<String?>(null, "c1"), repo.historyCalls)
            // The switch changes only what is displayed; remote rows never enter Room.
            assertEquals(0, dao.upsertCalls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun history_signedOutShowsSignInPrompt() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeVideos(historyPages = mutableListOf(FeedPage(listOf(video("remote-1")), null)))
            val accounts = FakeAccounts(AccountState.SignedOut)
            val dao = FakeVideoDao(listOf(video("local-1")))
            val viewModel =
                HistoryViewModel(
                    repo = repo,
                    accounts = accounts,
                    videoDao = dao,
                    settings = FakeHistoryStore(initial = false),
                )

            viewModel.load()
            advanceUntilIdle()

            assertTrue(viewModel.needsSignIn.value)
            assertEquals(0, repo.historyCalls.size)
            assertEquals(0, accounts.accessTokenCalls)

            // Flipping to YouTube while signed out must still make no account request.
            viewModel.setUseRemoteHistory(true)
            advanceUntilIdle()

            assertTrue(viewModel.needsSignIn.value)
            assertEquals(0, repo.historyCalls.size)
            assertEquals(0, accounts.accessTokenCalls)
            assertEquals(listOf("local-1"), (viewModel.state.value as UiState.Success).data.items.map { it.id })

            accounts.expired()
            advanceUntilIdle()
            assertTrue(viewModel.needsSignIn.value)
            assertEquals(0, repo.historyCalls.size)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun history_remoteFailureFallsBackToLocalWithBanner() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeVideos(historyResult = { Result.failure(IOException("boom")) })
            val dao = FakeVideoDao(listOf(video("local-1")))
            val accounts = FakeAccounts()
            accounts.signedIn()
            val viewModel =
                HistoryViewModel(
                    repo = repo,
                    accounts = accounts,
                    videoDao = dao,
                    settings = FakeHistoryStore(initial = true),
                )

            viewModel.load()
            advanceUntilIdle()

            assertEquals(1, repo.historyCalls.size)
            assertTrue(viewModel.remoteFallback.value)
            assertEquals(listOf("local-1"), (viewModel.state.value as UiState.Success).data.items.map { it.id })
            assertEquals(0, dao.upsertCalls)
            viewModel.viewModelScope.cancel()
        }
}
