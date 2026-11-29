package com.theioihub.ftuber.ui.channel

import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.model.ChannelDetails
import com.theioihub.ftuber.domain.model.ChannelInfo
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.domain.model.HomeCategory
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
class ChannelViewModelTest {
    @get:Rule
    val mainDispatcher = ChannelMainDispatcherRule()

    @Test
    fun channelViewModel_loadAndLoadMore() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideoRepository(
                    channelPages =
                        mutableListOf(
                            ChannelDetails(
                                info =
                                    ChannelInfo(
                                        id = "UC_TEST",
                                        name = "Канал",
                                        subscriberCountText = "12 підписників",
                                        description = "Опис каналу",
                                        avatarUrl = "https://i.ytimg.test/UC_TEST/avatar.jpg",
                                    ),
                                videos = listOf(video("a"), video("b")),
                                continuation = "next-token",
                            ),
                            // Continuation pages carry video tiles only: the header
                            // from the first page must survive the append.
                            ChannelDetails(
                                info = ChannelInfo("", "", null, null, null),
                                videos = listOf(video("b"), video("c")),
                                continuation = null,
                            ),
                        ),
                )
            val viewModel = ChannelViewModel(repo)

            viewModel.load("UC_TEST")
            advanceUntilIdle()
            val first = viewModel.state.value as UiState.Success
            assertEquals("Канал", first.data.info.name)
            assertEquals("Опис каналу", first.data.info.description)
            assertEquals(listOf("a", "b"), first.data.videos.map { it.id })
            assertEquals("next-token", first.data.continuation)

            viewModel.loadMore()
            advanceUntilIdle()
            val second = viewModel.state.value as UiState.Success
            assertEquals("Канал", second.data.info.name)
            assertEquals("Опис каналу", second.data.info.description)
            assertEquals(listOf("a", "b", "c"), second.data.videos.map { it.id })
            assertEquals(null, second.data.continuation)
            assertEquals(listOf("UC_TEST" to null, "UC_TEST" to "next-token"), repo.channelCalls)
            viewModel.viewModelScope.cancel()
        }

    private fun video(id: String) =
        Video(
            id = id,
            title = "Відео $id",
            channelId = "UC_TEST",
            channelName = "Канал",
            channelAvatarUrl = "https://i.ytimg.test/UC_TEST/avatar.jpg",
            durationMillis = 60_000L,
            viewCountText = "10 переглядів",
            publishedText = "1 день тому",
            isLive = false,
            thumbnailUrl = "https://i.ytimg.test/$id/hqdefault.jpg",
        )

    private class FakeVideoRepository(
        private val channelPages: MutableList<ChannelDetails>,
    ) : VideoRepository {
        val channelCalls = mutableListOf<Pair<String, String?>>()

        override suspend fun channel(
            channelId: String,
            continuation: String?,
        ): Result<ChannelDetails> {
            channelCalls += channelId to continuation
            val page = if (channelPages.size == 1) channelPages.first() else channelPages.removeAt(0)
            return Result.success(page)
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

        override suspend fun notifications(): Result<List<Video>> = Result.success(emptyList())
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ChannelMainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}
