package com.theioihub.ftuber.ui.search

import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.model.AppSettings
import com.theioihub.ftuber.domain.model.ChannelDetails
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.domain.model.HomeCategory
import com.theioihub.ftuber.domain.model.ShortsPage
import com.theioihub.ftuber.domain.model.Video
import com.theioihub.ftuber.domain.model.VideoDetails
import com.theioihub.ftuber.domain.repository.SearchHistoryStore
import com.theioihub.ftuber.domain.repository.SettingsRepository
import com.theioihub.ftuber.domain.repository.VideoRepository
import com.theioihub.ftuber.ui.common.UiState
import com.theioihub.ftuber.ui.testing.Task5DispatcherRule
import com.theioihub.ftuber.ui.testing.video
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    @get:Rule
    val mainDispatcher = Task5DispatcherRule()

    @Test
    fun disabledHistoryAndSuggestions() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeSearchRepository(suggestionsResult = { Result.success(listOf("remote-kotlin")) })
            val history = FakeSearchHistoryStore()
            val settings = FakeSettingsRepository(AppSettings(searchHistory = false, searchSuggestions = false))
            val viewModel = SearchViewModel(repo, history, settings)

            viewModel.onQueryChange("and")
            viewModel.submit("android")
            advanceUntilIdle()

            assertTrue("history writes must be gated", history.added.isEmpty())
            assertTrue("remote suggestions must be gated", repo.suggestionCalls.isEmpty())
            assertEquals(emptyList<String>(), viewModel.suggestions.value)
            assertEquals(emptyList<String>(), viewModel.history.value)
            // Search itself stays available when both preferences are OFF.
            assertEquals(listOf("android" to null), repo.searchCalls)
            assertEquals(listOf("android"), (viewModel.state.value as UiState.Success).data.items.map { it.id })
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun submitAddsQueryAndShowsResults() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeSearchRepository(
                    searchResult = { query, _ -> Result.success(FeedPage(listOf(video("result-$query")), "NEXT")) },
                )
            val history = FakeSearchHistoryStore()
            val viewModel = SearchViewModel(repo, history, FakeSettingsRepository())

            viewModel.submit("kotlin")
            advanceUntilIdle()

            assertEquals(listOf("kotlin"), history.added)
            assertEquals(listOf("kotlin" to null), repo.searchCalls)
            val state = viewModel.state.value as UiState.Success
            assertEquals(listOf("result-kotlin"), state.data.items.map { it.id })
            assertEquals("NEXT", state.data.continuation)
            assertEquals(false, state.isRefreshing)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun historyFeedsSuggestionsWhenOffline() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeSearchRepository(suggestionsResult = { Result.failure(IOException("offline")) })
            val history = FakeSearchHistoryStore(listOf("kotlin", "android", "android studio"))
            val viewModel = SearchViewModel(repo, history, FakeSettingsRepository())

            viewModel.onQueryChange("and")
            advanceUntilIdle()

            assertEquals(listOf("and"), repo.suggestionCalls)
            assertEquals(listOf("android", "android studio"), viewModel.suggestions.value)
            assertEquals(listOf("kotlin", "android", "android studio"), viewModel.history.value)
            // Offline suggestions must not trigger a remote search for results.
            assertTrue(repo.searchCalls.isEmpty())
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun historyOffNeverLeaksPastQueriesIntoSuggestions() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeSearchRepository(suggestionsResult = { Result.failure(IOException("offline")) })
            val history = FakeSearchHistoryStore(listOf("android"))
            val viewModel =
                SearchViewModel(repo, history, FakeSettingsRepository(AppSettings(searchHistory = false)))

            viewModel.onQueryChange("and")
            advanceUntilIdle()

            assertEquals(emptyList<String>(), viewModel.history.value)
            assertEquals(emptyList<String>(), viewModel.suggestions.value)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun togglingHistoryOffBeforeWriteCompletesSkipsPersistence() =
        runTest(mainDispatcher.dispatcher) {
            val gate = CompletableDeferred<Unit>()
            val history = FakeSearchHistoryStore(gate = gate)
            val settings = FakeSettingsRepository()
            val viewModel = SearchViewModel(FakeSearchRepository(), history, settings)

            viewModel.submit("kotlin")
            advanceUntilIdle() // the write is now suspended inside the gated add()

            settings.emit(AppSettings(searchHistory = false))
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(emptyList<String>(), history.added)
            assertEquals(emptyList<String>(), viewModel.history.value)
            viewModel.viewModelScope.cancel()
        }

    private class FakeSearchRepository(
        private val searchResult: (String, String?) -> Result<FeedPage> = { query, _ ->
            Result.success(FeedPage(listOf(video(query)), null))
        },
        private val suggestionsResult: (String) -> Result<List<String>> = { Result.success(emptyList()) },
    ) : VideoRepository {
        val searchCalls = mutableListOf<Pair<String, String?>>()
        val suggestionCalls = mutableListOf<String>()

        override suspend fun search(
            query: String,
            continuation: String?,
        ): Result<FeedPage> {
            searchCalls += query to continuation
            return searchResult(query, continuation)
        }

        override suspend fun suggestions(query: String): Result<List<String>> {
            suggestionCalls += query
            return suggestionsResult(query)
        }

        override suspend fun home(
            category: HomeCategory,
            continuation: String?,
        ): Result<FeedPage> = Result.success(FeedPage(emptyList(), null))

        override suspend fun shorts(continuation: String?): Result<ShortsPage> = Result.success(ShortsPage(emptyList(), null))

        override suspend fun videoDetails(
            videoId: String,
            maxHeight: Int?,
        ): Result<VideoDetails> = Result.failure(UnsupportedOperationException())

        override suspend fun accountHistory(continuation: String?): Result<FeedPage> = Result.success(FeedPage(emptyList(), null))

        override suspend fun subscriptions(continuation: String?): Result<FeedPage> = Result.success(FeedPage(emptyList(), null))

        override suspend fun notifications() = Result.success(emptyList<Video>())

        override suspend fun channel(
            channelId: String,
            continuation: String?,
        ): Result<ChannelDetails> = Result.failure(UnsupportedOperationException())
    }

    private class FakeSearchHistoryStore(
        initial: List<String> = emptyList(),
        private val gate: CompletableDeferred<Unit>? = null,
    ) : SearchHistoryStore {
        private val flow = MutableStateFlow(initial)
        override val history: Flow<List<String>> = flow
        val added = mutableListOf<String>()
        var clearCalls = 0
            private set

        override suspend fun add(query: String) {
            gate?.await() // cancellation while suspended must leave no persisted query
            added += query
            flow.value = listOf(query) + flow.value.filterNot { it == query }
        }

        override suspend fun clear() {
            clearCalls++
            flow.value = emptyList()
        }
    }

    private class FakeSettingsRepository(
        initial: AppSettings = AppSettings(),
    ) : SettingsRepository {
        private val flow = MutableStateFlow(initial)
        override val settings: Flow<AppSettings> = flow

        override suspend fun update(transform: (AppSettings) -> AppSettings) {
            flow.value = transform(flow.value)
        }

        override suspend fun clearCachedMetadata() = Unit

        override suspend fun clearWatchHistory() = Unit

        override suspend fun clearPlaybackPositions() = Unit

        override suspend fun clearSearchHistory() = Unit

        fun emit(value: AppSettings) {
            flow.value = value
        }
    }
}
