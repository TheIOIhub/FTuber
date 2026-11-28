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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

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

            assertEquals(listOf(short("b"), short("a")), (viewModel.state.value as UiState.Success).data)
            assertEquals(listOf<String?>(null, null), repo.shortsCalls)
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

    private class FakeVideoRepository(
        private val shortsPages: MutableList<ShortsPage>,
    ) : VideoRepository {
        val shortsCalls = mutableListOf<String?>()

        override suspend fun home(
            category: HomeCategory,
            continuation: String?,
        ): Result<FeedPage> = Result.success(FeedPage(emptyList(), null))

        override suspend fun shorts(continuation: String?): Result<ShortsPage> {
            shortsCalls += continuation
            val page = if (shortsPages.size == 1) shortsPages.first() else shortsPages.removeAt(0)
            return Result.success(page)
        }

        override suspend fun videoDetails(
            videoId: String,
            maxHeight: Int?,
        ): Result<VideoDetails> =
            Result.success(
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
                ),
            )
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
