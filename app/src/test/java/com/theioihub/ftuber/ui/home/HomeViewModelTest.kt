package com.theioihub.ftuber.ui.home

import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.data.db.dao.FeedCacheDao
import com.theioihub.ftuber.data.db.dao.VideoDao
import com.theioihub.ftuber.data.db.entity.FeedCacheEntity
import com.theioihub.ftuber.data.db.entity.VideoEntity
import com.theioihub.ftuber.domain.model.AppSettings
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.domain.model.HomeCategory
import com.theioihub.ftuber.domain.model.Short
import com.theioihub.ftuber.domain.model.ShortsPage
import com.theioihub.ftuber.domain.model.Video
import com.theioihub.ftuber.domain.model.VideoDetails
import com.theioihub.ftuber.domain.repository.PlaybackPositionRepository
import com.theioihub.ftuber.domain.repository.SettingsRepository
import com.theioihub.ftuber.domain.repository.VideoRepository
import com.theioihub.ftuber.ui.common.UiState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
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
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test
    fun initialLoad_emitsSuccessWithHomeVideos() =
        runTest(mainDispatcher.dispatcher) {
            val videos = listOf(video("one"), video("two"))
            val repo = FakeVideoRepository(responses = { _, _ -> Result.success(FeedPage(videos, "NEXT")) })
            val viewModel = HomeViewModel(repo, FakeVideoDao(), FakeFeedCacheDao(), FakePositions(), FakeSettingsRepository())

            advanceUntilIdle()

            val state = viewModel.state.value
            assertTrue(state is UiState.Success)
            assertEquals(videos, (state as UiState.Success).data.items)
            assertEquals("NEXT", state.data.continuation)
            assertEquals(listOf(HomeCategory.FOR_YOU to null), repo.calls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun selectCategory_reloadswithChosenCategory() =
        runTest(mainDispatcher.dispatcher) {
            val music = listOf(video("music"))
            val repo =
                FakeVideoRepository(
                    responses = { category, continuation ->
                        Result.success(FeedPage(listOf(video(category.name.lowercase())), continuation))
                    },
                )
            val viewModel = HomeViewModel(repo, FakeVideoDao(), FakeFeedCacheDao(), FakePositions(), FakeSettingsRepository())
            advanceUntilIdle()

            viewModel.select(HomeCategory.MUSIC)
            advanceUntilIdle()

            assertEquals(
                listOf(HomeCategory.FOR_YOU to null, HomeCategory.MUSIC to null),
                repo.calls,
            )
            val state = viewModel.state.value as UiState.Success
            assertEquals(music, state.data.items)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun selectCategory_updatesExposedCategoryState() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideoRepository(
                    responses = { category, continuation ->
                        Result.success(FeedPage(listOf(video(category.name.lowercase())), continuation))
                    },
                )
            val viewModel = HomeViewModel(repo, FakeVideoDao(), FakeFeedCacheDao(), FakePositions(), FakeSettingsRepository())
            advanceUntilIdle()
            assertEquals(HomeCategory.FOR_YOU, viewModel.category.value)

            viewModel.select(HomeCategory.GAMING)
            advanceUntilIdle()

            assertEquals(HomeCategory.GAMING, viewModel.category.value)
            val state = viewModel.state.value as UiState.Success
            assertEquals(listOf(video("gaming")), state.data.items)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun selectCategory_withCachedData_showsCachedContentWithoutLoadingFlash() =
        runTest(mainDispatcher.dispatcher) {
            val forYou = listOf(video("for-you"))
            val music = listOf(video("music-cached"))
            val cacheDao = FakeFeedCacheDao()
            val videoDao = FakeVideoDao(cacheDao)
            videoDao.upsertEntities(listOf(VideoEntity.from(music.first())))
            cacheDao.upsert(FeedCacheEntity("home:MUSIC", listOf(music.first().id), 0L))

            val gate = CompletableDeferred<Unit>()
            val repo =
                FakeVideoRepository(
                    responses = { category, _ ->
                        when (category) {
                            HomeCategory.FOR_YOU -> Result.success(FeedPage(forYou, null))
                            else -> Result.success(FeedPage(listOf(video("music-fresh")), null))
                        }
                    },
                )
            val viewModel = HomeViewModel(repo, videoDao, cacheDao, FakePositions(), FakeSettingsRepository())
            advanceUntilIdle()
            assertTrue(viewModel.state.value is UiState.Success)

            repo.gate = gate
            val states = mutableListOf<UiState<FeedPage>>()
            val collector = viewModel.state.onEach { states += it }.launchIn(this)

            viewModel.select(HomeCategory.MUSIC)
            advanceUntilIdle()

            // Should show cached music content while network is pending, never bare Loading.
            assertTrue(states.none { it is UiState.Loading })
            val pending = states.last() as UiState.Success
            assertEquals(music, pending.data.items)
            assertTrue(pending.isRefreshing)

            gate.complete(Unit)
            advanceUntilIdle()
            val fresh = viewModel.state.value as UiState.Success
            assertEquals(listOf(video("music-fresh")), fresh.data.items)
            assertFalse(fresh.isRefreshing)

            collector.cancel()
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun freshViewModel_startsAtForYouAfterPreviousSelection() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideoRepository(
                    responses = { category, continuation ->
                        Result.success(FeedPage(listOf(video(category.name.lowercase())), continuation))
                    },
                )
            val videoDao = FakeVideoDao()
            val cacheDao = FakeFeedCacheDao()
            val first = HomeViewModel(repo, videoDao, cacheDao, FakePositions(), FakeSettingsRepository())
            first.select(HomeCategory.NEWS)
            advanceUntilIdle()
            assertEquals(HomeCategory.NEWS, first.category.value)
            first.viewModelScope.cancel()

            // Simulates process death: a fresh ViewModel owns the category, no saved UI state.
            val recreated = HomeViewModel(repo, videoDao, cacheDao, FakePositions(), FakeSettingsRepository())
            advanceUntilIdle()

            assertEquals(HomeCategory.FOR_YOU, recreated.category.value)
            recreated.viewModelScope.cancel()
        }

    @Test
    fun refresh_setsIsRefreshingThenClears() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeVideoRepository(responses = { _, _ -> Result.success(FeedPage(listOf(video("one")), null)) })
            val viewModel = HomeViewModel(repo, FakeVideoDao(), FakeFeedCacheDao(), FakePositions(), FakeSettingsRepository())
            advanceUntilIdle()

            val gate = CompletableDeferred<Unit>()
            repo.gate = gate
            val states = mutableListOf<UiState<FeedPage>>()
            val collector =
                viewModel.state
                    .onEach { states += it }
                    .launchIn(this)

            viewModel.refresh()
            advanceUntilIdle()
            assertTrue(states.last() is UiState.Success)
            assertTrue((states.last() as UiState.Success).isRefreshing)

            gate.complete(Unit)
            advanceUntilIdle()
            val final = states.last() as UiState.Success
            assertFalse(final.isRefreshing)
            assertEquals(listOf(video("one")), final.data.items)
            collector.cancel()
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun errorMapsToUiStateError() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeVideoRepository(responses = { _, _ -> Result.failure(IOException("boom")) })
            val viewModel = HomeViewModel(repo, FakeVideoDao(), FakeFeedCacheDao(), FakePositions(), FakeSettingsRepository())

            advanceUntilIdle()

            val state = viewModel.state.value
            assertTrue(state is UiState.Error)
            assertEquals("boom", (state as UiState.Error).error.message)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun cacheFirst_emitsCachedVideosBeforeNetworkReturns() =
        runTest(mainDispatcher.dispatcher) {
            val cached = video("cached")
            val fresh = video("fresh")
            val cacheDao = FakeFeedCacheDao()
            val videoDao = FakeVideoDao(cacheDao)
            videoDao.upsertEntities(listOf(VideoEntity.from(cached)))
            cacheDao.upsert(FeedCacheEntity("home:FOR_YOU", listOf(cached.id), 0L))
            val gate = CompletableDeferred<Unit>()
            val repo =
                FakeVideoRepository(responses = { _, _ -> Result.success(FeedPage(listOf(fresh), null)) }, gate = gate)
            val viewModel = HomeViewModel(repo, videoDao, cacheDao, FakePositions(), FakeSettingsRepository())

            advanceUntilIdle()

            val cachedState = viewModel.state.value as UiState.Success
            assertEquals(listOf(cached), cachedState.data.items)
            assertTrue(cachedState.isRefreshing)
            assertEquals(1, repo.calls.size)

            gate.complete(Unit)
            advanceUntilIdle()
            val freshState = viewModel.state.value as UiState.Success
            assertEquals(listOf(fresh), freshState.data.items)
            assertFalse(freshState.isRefreshing)
            assertEquals(listOf(fresh.id), cacheDao.entries.value["home:FOR_YOU"]?.ids)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun loadMore_appendsAndClearsRefreshing() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideoRepository(
                    responses = { _, continuation ->
                        if (continuation == null) {
                            Result.success(FeedPage(listOf(video("first")), "NEXT"))
                        } else {
                            Result.success(FeedPage(listOf(video("second")), null))
                        }
                    },
                )
            val viewModel = HomeViewModel(repo, FakeVideoDao(), FakeFeedCacheDao(), FakePositions(), FakeSettingsRepository())
            advanceUntilIdle()

            viewModel.loadMore()
            advanceUntilIdle()

            assertEquals(
                listOf(HomeCategory.FOR_YOU to null, HomeCategory.FOR_YOU to "NEXT"),
                repo.calls,
            )
            val state = viewModel.state.value as UiState.Success
            assertEquals(listOf(video("first"), video("second")), state.data.items)
            assertFalse(state.isRefreshing)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun shorts_exposesRealDedupedShortsFeedForTheHomeShelf() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideoRepository(
                    responses = { _, _ -> Result.success(FeedPage(listOf(video("ordinary")), null)) },
                    shortsPages =
                        mutableListOf(
                            ShortsPage(
                                listOf(short("clip-a"), short("clip-a"), short("clip-b")),
                                "SHORTS_NEXT",
                            ),
                        ),
                )
            val viewModel = HomeViewModel(repo, FakeVideoDao(), FakeFeedCacheDao(), FakePositions(), FakeSettingsRepository())

            advanceUntilIdle()

            assertEquals(listOf("clip-a", "clip-b"), viewModel.shorts.value.map { it.id })
            assertEquals(1, repo.shortsRefreshCalls.size)
            assertEquals(45_000L, viewModel.shorts.value.first().durationMillis)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun homeRefresh_changesOrderButNotContent() =
        runTest(mainDispatcher.dispatcher) {
            val videos = listOf(video("one"), video("two"), video("three"))
            // The endpoint is deterministic: every fetch returns this same order.
            val repo = FakeVideoRepository(responses = { _, _ -> Result.success(FeedPage(videos, null)) })
            val cacheDao = FakeFeedCacheDao()
            val viewModel = HomeViewModel(repo, FakeVideoDao(), cacheDao, FakePositions(), FakeSettingsRepository())
            advanceUntilIdle()
            val before = (viewModel.state.value as UiState.Success).data.items
            assertEquals(videos, before)

            viewModel.refresh()
            advanceUntilIdle()

            val after = (viewModel.state.value as UiState.Success).data.items
            assertEquals(listOf(video("two"), video("three"), video("one")), after)
            assertEquals(before.toSet(), after.toSet())
            assertEquals(before.size, after.distinctBy { it.id }.size)
            // The reshuffled order, not the old one, is what gets cached.
            assertEquals(after.map { it.id }, cacheDao.entries.value["home:FOR_YOU"]?.ids)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun homeLoadMore_doesNotReshuffle() =
        runTest(mainDispatcher.dispatcher) {
            val first = listOf(video("one"), video("two"), video("three"))
            val second = listOf(video("four"))
            val repo =
                FakeVideoRepository(
                    responses = { _, continuation ->
                        if (continuation == null) {
                            Result.success(FeedPage(first, "NEXT"))
                        } else {
                            Result.success(FeedPage(second, null))
                        }
                    },
                )
            val viewModel = HomeViewModel(repo, FakeVideoDao(), FakeFeedCacheDao(), FakePositions(), FakeSettingsRepository())
            advanceUntilIdle()
            viewModel.refresh() // generation is now non-zero: an append leak would show here
            advanceUntilIdle()
            val afterRefresh = (viewModel.state.value as UiState.Success).data.items
            assertEquals(listOf(video("two"), video("three"), video("one")), afterRefresh)

            viewModel.loadMore()
            advanceUntilIdle()

            assertEquals(
                listOf(video("two"), video("three"), video("one"), video("four")),
                (viewModel.state.value as UiState.Success).data.items,
            )
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun positionsMapReflectsRepository() =
        runTest(mainDispatcher.dispatcher) {
            val positions = FakePositions(initial = mapOf("one" to 41_000L))
            val viewModel =
                HomeViewModel(
                    repo = FakeVideoRepository(),
                    videoDao = FakeVideoDao(),
                    feedCacheDao = FakeFeedCacheDao(),
                    positionsRepo = positions,
                    settingsRepository = FakeSettingsRepository(),
                )

            advanceUntilIdle()
            assertEquals(mapOf("one" to 41_000L), viewModel.positions.value)

            positions.emit(mapOf("one" to 55_000L, "two" to 12_000L))
            advanceUntilIdle()

            assertEquals(mapOf("one" to 55_000L, "two" to 12_000L), viewModel.positions.value)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun positionsAreHiddenWhenSettingIsOff() =
        runTest(mainDispatcher.dispatcher) {
            val positions = FakePositions(initial = mapOf("one" to 41_000L))
            val settings = FakeSettingsRepository(AppSettings(positionsInLists = false))
            val viewModel =
                HomeViewModel(
                    repo = FakeVideoRepository(),
                    videoDao = FakeVideoDao(),
                    feedCacheDao = FakeFeedCacheDao(),
                    positionsRepo = positions,
                    settingsRepository = settings,
                )
            advanceUntilIdle()
            assertEquals(emptyMap<String, Long>(), viewModel.positions.value)

            settings.emit(AppSettings(positionsInLists = true))
            advanceUntilIdle()

            assertEquals(mapOf("one" to 41_000L), viewModel.positions.value)
            viewModel.viewModelScope.cancel()
        }

    private fun short(id: String) =
        Short(
            id = id,
            title = "Коротке $id",
            channelName = "Канал $id",
            thumbnailUrl = "https://example.test/$id.jpg",
            durationMillis = 45_000L,
        )

    private fun video(id: String) =
        Video(
            id = id,
            title = "Назва $id",
            channelId = "channel_$id",
            channelName = "Канал $id",
            channelAvatarUrl = "https://example.test/$id/avatar.jpg",
            durationMillis = 65_000L,
            viewCountText = "1,0 тисячі",
            publishedText = "2 р. тому",
            isLive = false,
            thumbnailUrl = "https://example.test/$id/thumb.jpg",
        )

    private class FakePositions(
        initial: Map<String, Long> = emptyMap(),
    ) : PlaybackPositionRepository {
        private val flow = MutableStateFlow(initial)

        override suspend fun get(videoId: String): Long = flow.value[videoId] ?: 0L

        override suspend fun save(
            videoId: String,
            positionMs: Long,
        ) {
            flow.value = flow.value + (videoId to positionMs)
        }

        override suspend fun clearAll() {
            flow.value = emptyMap()
        }

        override suspend fun all(): Flow<Map<String, Long>> = flow

        fun emit(value: Map<String, Long>) {
            flow.value = value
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

    private class FakeVideoRepository(
        var responses: (HomeCategory, String?) -> Result<FeedPage> = { _, _ -> Result.success(FeedPage(emptyList(), null)) },
        var gate: CompletableDeferred<Unit>? = null,
        private val shortsPages: MutableList<ShortsPage> = mutableListOf(),
    ) : VideoRepository {
        val calls = mutableListOf<Pair<HomeCategory, String?>>()
        val shortsCalls = mutableListOf<String?>()
        val shortsRefreshCalls = mutableListOf<Unit>()

        override suspend fun home(
            category: HomeCategory,
            continuation: String?,
        ): Result<FeedPage> {
            calls += category to continuation
            gate?.await()
            return responses(category, continuation)
        }

        override suspend fun shorts(continuation: String?): Result<ShortsPage> {
            shortsCalls += continuation
            val page =
                when {
                    shortsPages.isEmpty() -> ShortsPage(emptyList(), null)
                    shortsPages.size == 1 -> shortsPages.first()
                    else -> shortsPages.removeAt(0)
                }
            return Result.success(page)
        }

        override suspend fun shortsRefresh(): Result<ShortsPage> {
            shortsRefreshCalls += Unit
            val page =
                when {
                    shortsPages.isEmpty() -> ShortsPage(emptyList(), null)
                    shortsPages.size == 1 -> shortsPages.first()
                    else -> shortsPages.removeAt(0)
                }
            return Result.success(page)
        }

        override suspend fun videoDetails(
            videoId: String,
            maxHeight: Int?,
        ): Result<VideoDetails> = Result.failure(UnsupportedOperationException())

        override suspend fun accountHistory(continuation: String?): Result<FeedPage> = Result.success(FeedPage(emptyList(), null))

        override suspend fun subscriptions(continuation: String?): Result<FeedPage> = Result.success(FeedPage(emptyList(), null))

        override suspend fun notifications(): Result<List<Video>> = Result.success(emptyList())
    }

    private class FakeVideoDao(
        private val cacheDao: FakeFeedCacheDao? = null,
    ) : VideoDao {
        val videos = MutableStateFlow<List<Video>>(emptyList())

        override suspend fun upsertEntities(entities: List<VideoEntity>) {
            val byId = videos.value.associateBy { it.id }.toMutableMap()
            entities.forEach { byId[it.id] = it.toDomain() }
            videos.value = byId.values.toList()
        }

        override fun observeAll(): Flow<List<VideoEntity>> = videos.map { list -> list.map(VideoEntity::from) }

        override fun observeFeedCache(key: String): Flow<FeedCacheEntity?> =
            if (cacheDao == null) {
                MutableStateFlow(null)
            } else {
                cacheDao.entries.map { it[key] }
            }

        override suspend fun clearAll() {
            videos.value = emptyList()
        }
    }

    private class FakeFeedCacheDao : FeedCacheDao {
        val entries = MutableStateFlow<Map<String, FeedCacheEntity>>(emptyMap())

        override suspend fun getEntity(key: String): FeedCacheEntity? = entries.value[key]

        override suspend fun upsert(entry: FeedCacheEntity) {
            entries.value = entries.value + (entry.key to entry)
        }

        override suspend fun clearAll() {
            entries.value = emptyMap()
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}
