package com.theioihub.ftuber.ui.history

import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.model.Account
import com.theioihub.ftuber.domain.model.AccountState
import com.theioihub.ftuber.domain.model.AppSettings
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.domain.repository.PlaybackPositionRepository
import com.theioihub.ftuber.domain.repository.SettingsRepository
import com.theioihub.ftuber.ui.common.Feedback
import com.theioihub.ftuber.ui.common.UiState
import com.theioihub.ftuber.ui.testing.FakeAccounts
import com.theioihub.ftuber.ui.testing.FakeHistoryStore
import com.theioihub.ftuber.ui.testing.FakeVideoDao
import com.theioihub.ftuber.ui.testing.FakeVideos
import com.theioihub.ftuber.ui.testing.Task5DispatcherRule
import com.theioihub.ftuber.ui.testing.video
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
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
                    positionsRepo = FakePositions(),
                    settingsRepository = FakeSettingsRepository(),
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
                    positionsRepo = FakePositions(),
                    settingsRepository = FakeSettingsRepository(),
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
                    positionsRepo = FakePositions(),
                    settingsRepository = FakeSettingsRepository(),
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

    /** A fresh load must never leave stale content visible while it runs. */
    @Test
    fun history_loadResetsStateToLoading() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeVideos(historyPages = mutableListOf(FeedPage(listOf(video("remote-1")), null)))
            val viewModel =
                HistoryViewModel(
                    repo = repo,
                    positionsRepo = FakePositions(),
                    settingsRepository = FakeSettingsRepository(),
                    accounts = FakeAccounts(AccountState.SignedIn(Account("Власник", null, null))),
                    videoDao = FakeVideoDao(listOf(video("local-1"))),
                    settings = FakeHistoryStore(initial = false),
                )

            viewModel.load()
            advanceUntilIdle()
            assertTrue(viewModel.state.value is UiState.Success)

            viewModel.load()

            assertTrue(viewModel.state.value is UiState.Loading)
            viewModel.viewModelScope.cancel()
        }

    /** A failed extra page must not throw away the already-loaded YouTube pages. */
    @Test
    fun history_loadMoreFailureKeepsLoadedItemsAndEmitsTransientError() =
        runTest(mainDispatcher.dispatcher) {
            val failure = IOException("page-2 failed")
            val repo =
                FakeVideos(
                    historyResult = { continuation ->
                        if (continuation == null) {
                            Result.success(FeedPage(listOf(video("remote-1")), "c1"))
                        } else {
                            Result.failure(failure)
                        }
                    },
                )
            val dao = FakeVideoDao(listOf(video("local-1")))
            val viewModel =
                HistoryViewModel(
                    repo = repo,
                    positionsRepo = FakePositions(),
                    settingsRepository = FakeSettingsRepository(),
                    accounts = FakeAccounts(AccountState.SignedIn(Account("Власник", null, null))),
                    videoDao = dao,
                    settings = FakeHistoryStore(initial = true),
                )

            viewModel.load()
            advanceUntilIdle()
            val feedback = mutableListOf<Feedback>()
            val collector = launch { viewModel.feedback.collect { feedback += it } }
            advanceUntilIdle()

            viewModel.loadMore()
            advanceUntilIdle()

            val state = viewModel.state.value as UiState.Success
            assertEquals(listOf("remote-1"), state.data.items.map { it.id })
            assertFalse(state.isRefreshing)
            assertEquals(listOf<Feedback>(Feedback.LoadMoreFailed), feedback)
            assertFalse(viewModel.remoteFallback.value)
            assertEquals(0, dao.upsertCalls)
            collector.cancel()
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
                    positionsRepo = FakePositions(),
                    settingsRepository = FakeSettingsRepository(),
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

    private class FakePositions : PlaybackPositionRepository {
        override suspend fun get(videoId: String): Long = 0L

        override suspend fun save(
            videoId: String,
            positionMs: Long,
        ) = Unit

        override suspend fun clearAll() = Unit

        override suspend fun all(): Flow<Map<String, Long>> = MutableStateFlow(emptyMap())
    }

    private class FakeSettingsRepository : SettingsRepository {
        override val settings: Flow<AppSettings> = MutableStateFlow(AppSettings())

        override suspend fun update(transform: (AppSettings) -> AppSettings) = Unit

        override suspend fun clearCachedMetadata() = Unit

        override suspend fun clearWatchHistory() = Unit

        override suspend fun clearPlaybackPositions() = Unit

        override suspend fun clearSearchHistory() = Unit
    }
}
