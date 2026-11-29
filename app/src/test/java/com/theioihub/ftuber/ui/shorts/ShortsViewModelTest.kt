package com.theioihub.ftuber.ui.shorts

import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.domain.model.HomeCategory
import com.theioihub.ftuber.domain.model.Short
import com.theioihub.ftuber.domain.model.ShortsPage
import com.theioihub.ftuber.domain.model.Video
import com.theioihub.ftuber.domain.model.VideoDetails
import com.theioihub.ftuber.domain.repository.VideoRepository
import com.theioihub.ftuber.ui.common.UiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class ShortsViewModelTest {
    @get:Rule
    val mainDispatcher = ShortsMainDispatcherRule()

    @Test
    fun load_emitsFirstPage() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("a"), short("b")), "c1")),
                )
            val viewModel = ShortsViewModel(repo)

            viewModel.load()
            advanceUntilIdle()

            assertEquals(listOf(short("a"), short("b")), (viewModel.state.value as UiState.Success).data)
            assertEquals(listOf<String?>(null), repo.shortsCalls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun loadMore_appendsDedupedPage() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideoRepository(
                    shortsPages =
                        mutableListOf(
                            ShortsPage(listOf(short("a"), short("b")), "c1"),
                            ShortsPage(listOf(short("b"), short("c"), short("d")), null),
                        ),
                )
            val viewModel = ShortsViewModel(repo)

            viewModel.load()
            advanceUntilIdle()
            viewModel.loadMore()
            advanceUntilIdle()

            val state = viewModel.state.value as UiState.Success
            assertEquals(listOf(short("a"), short("b"), short("c"), short("d")), state.data)
            assertEquals(listOf<String?>(null, "c1"), repo.shortsCalls)
            assertEquals(null, viewModel.loadMoreError.value)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun refresh_reshuffles() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideoRepository(
                    shortsPages =
                        mutableListOf(
                            ShortsPage(listOf(short("a"), short("b")), "c1"),
                            ShortsPage(listOf(short("b"), short("a")), "c2"),
                        ),
                )
            val viewModel = ShortsViewModel(repo)

            viewModel.load()
            advanceUntilIdle()
            viewModel.refresh()
            advanceUntilIdle()

            // Endpoint returns [b, a]; the refresh rotation puts it back to [a, b].
            assertEquals(listOf(short("a"), short("b")), (viewModel.state.value as UiState.Success).data)
            assertEquals(listOf<String?>(null, null), repo.shortsCalls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun loadMore_failureSurfacesErrorAndKeepsItems() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("a")), "c1")),
                    shortsFailAt = 2,
                )
            val viewModel = ShortsViewModel(repo)

            viewModel.load()
            advanceUntilIdle()
            val before = (viewModel.state.value as UiState.Success).data

            viewModel.loadMore()
            advanceUntilIdle()

            val after = viewModel.state.value as UiState.Success
            assertEquals(before, after.data)
            assertFalse(after.isRefreshing)
            assertEquals("boom", viewModel.loadMoreError.value?.message)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun refresh_cancelsInFlightResolutions() =
        runTest(mainDispatcher.dispatcher) {
            val gate = CompletableDeferred<VideoDetails>()
            var cancellations = 0
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("a")), null)),
                    videoDetailsResult = { id ->
                        try {
                            Result.success(gate.await())
                        } catch (cancelled: CancellationException) {
                            cancellations += 1
                            throw cancelled
                        }
                    },
                )
            val viewModel = ShortsViewModel(repo)

            viewModel.load()
            advanceUntilIdle()
            viewModel.resolve("a")
            advanceUntilIdle()
            assertEquals(1, repo.videoDetailsCalls)

            viewModel.refresh()
            advanceUntilIdle()
            gate.complete(details("a"))
            advanceUntilIdle()

            assertEquals(emptyMap<String, VideoDetails?>(), viewModel.streams.value)
            assertTrue(cancellations >= 1)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun refresh_generationGuardDropsLateResolution() =
        runTest(mainDispatcher.dispatcher) {
            val gate = CompletableDeferred<VideoDetails>()
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("a")), null)),
                    videoDetailsResult = { withContext(NonCancellable) { Result.success(gate.await()) } },
                )
            val viewModel = ShortsViewModel(repo)

            viewModel.load()
            advanceUntilIdle()
            viewModel.resolve("a")
            advanceUntilIdle()

            viewModel.refresh()
            advanceUntilIdle()
            gate.complete(details("a"))
            advanceUntilIdle()
            assertEquals(emptyMap<String, VideoDetails?>(), viewModel.streams.value)

            // A fresh resolve after refresh is allowed and publishes normally.
            viewModel.resolve("a")
            advanceUntilIdle()
            assertEquals(details("a"), viewModel.streams.value["a"])
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun mediaUrlError_marksClipForRetryAndRetryStreamResolvesItAgain() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("a")), null)),
                )
            val viewModel = ShortsViewModel(repo)

            viewModel.load()
            advanceUntilIdle()
            viewModel.resolve("a")
            advanceUntilIdle()
            assertEquals(details("a"), viewModel.streams.value["a"])

            // Media3 reports a failed URL; the screen clears that clip's resolved
            // stream so its own retry affordance can be shown.
            viewModel.onStreamError("a")
            advanceUntilIdle()
            assertTrue(viewModel.streams.value.containsKey("a"))
            assertEquals(null, viewModel.streams.value["a"])

            viewModel.retryStream("a")
            advanceUntilIdle()

            assertEquals(details("a"), viewModel.streams.value["a"])
            assertEquals(2, repo.videoDetailsCalls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun shortsRefresh_changesOrderButNotContent() =
        runTest(mainDispatcher.dispatcher) {
            val clips = listOf(short("a"), short("b"), short("c"))
            // Deterministic endpoint: the same first page on every fetch.
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("d")), null)),
                    repeatedFirstPage = ShortsPage(clips, "c1"),
                )
            val viewModel = ShortsViewModel(repo)

            viewModel.load()
            advanceUntilIdle()
            val before = (viewModel.state.value as UiState.Success).data
            assertEquals(clips, before)

            viewModel.refresh()
            advanceUntilIdle()

            val after = (viewModel.state.value as UiState.Success).data
            assertEquals(listOf(short("b"), short("c"), short("a")), after)
            assertEquals(before.toSet(), after.toSet())
            assertEquals(before.size, after.distinctBy { it.id }.size)

            // A continuation page after a refresh is appended, never reshuffled again.
            viewModel.loadMore()
            advanceUntilIdle()
            assertEquals(
                listOf(short("b"), short("c"), short("a"), short("d")),
                (viewModel.state.value as UiState.Success).data,
            )
            viewModel.viewModelScope.cancel()
        }

    private fun short(id: String) =
        Short(
            id = id,
            title = "Title-$id",
            channelName = "Channel-$id",
            thumbnailUrl = "https://example.test/$id.jpg",
            durationMillis = 15_000L,
        )

    private fun details(videoId: String) =
        VideoDetails(
            video =
                Video(
                    id = videoId,
                    title = "Title-$videoId",
                    channelId = "ch-$videoId",
                    channelName = "Channel-$videoId",
                    channelAvatarUrl = "",
                    durationMillis = 15_000L,
                    viewCountText = "",
                    publishedText = "",
                    isLive = false,
                    thumbnailUrl = "https://example.test/$videoId.jpg",
                ),
            description = "",
            streams = emptyList(),
            related = emptyList(),
        )

    private class FakeVideoRepository(
        private val shortsPages: MutableList<ShortsPage>,
        private val shortsFailAt: Int? = null,
        private val videoDetailsResult: suspend (String) -> Result<VideoDetails> = {
            Result.success(fakeDetails(it))
        },
        private val repeatedFirstPage: ShortsPage? = null,
    ) : VideoRepository {
        val shortsCalls = mutableListOf<String?>()
        val videoDetailsCalls: Int
            get() = detailsCalls.size
        private val detailsCalls = mutableListOf<String>()

        override suspend fun home(
            category: HomeCategory,
            continuation: String?,
        ): Result<FeedPage> = Result.success(FeedPage(emptyList(), null))

        override suspend fun shorts(continuation: String?): Result<ShortsPage> {
            shortsCalls += continuation
            if (shortsCalls.size == shortsFailAt) return Result.failure(IOException("boom"))
            if (continuation == null && repeatedFirstPage != null) return Result.success(repeatedFirstPage)
            val page = if (shortsPages.size == 1) shortsPages.first() else shortsPages.removeAt(0)
            return Result.success(page)
        }

        override suspend fun videoDetails(
            videoId: String,
            maxHeight: Int?,
        ): Result<VideoDetails> {
            detailsCalls += videoId
            return videoDetailsResult(videoId)
        }

        override suspend fun accountHistory(continuation: String?): Result<FeedPage> = Result.success(FeedPage(emptyList(), null))

        override suspend fun subscriptions(continuation: String?): Result<FeedPage> = Result.success(FeedPage(emptyList(), null))

        override suspend fun notifications(): Result<List<Video>> = Result.success(emptyList())

        companion object {
            private fun fakeDetails(videoId: String) =
                VideoDetails(
                    video =
                        Video(
                            id = videoId,
                            title = "Title-$videoId",
                            channelId = "ch-$videoId",
                            channelName = "Channel-$videoId",
                            channelAvatarUrl = "",
                            durationMillis = 15_000L,
                            viewCountText = "",
                            publishedText = "",
                            isLive = false,
                            thumbnailUrl = "https://example.test/$videoId.jpg",
                        ),
                    description = "",
                    streams = emptyList(),
                    related = emptyList(),
                )
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ShortsMainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}
