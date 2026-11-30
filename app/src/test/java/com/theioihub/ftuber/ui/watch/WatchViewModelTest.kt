package com.theioihub.ftuber.ui.watch

import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.model.AppSettings
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.domain.model.HomeCategory
import com.theioihub.ftuber.domain.model.PlaybackSource
import com.theioihub.ftuber.domain.model.ShortsPage
import com.theioihub.ftuber.domain.model.Video
import com.theioihub.ftuber.domain.model.VideoDetails
import com.theioihub.ftuber.domain.repository.PlaybackPositionRepository
import com.theioihub.ftuber.domain.repository.SettingsRepository
import com.theioihub.ftuber.domain.repository.VideoRepository
import com.theioihub.ftuber.ui.common.UiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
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
class WatchViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test
    fun load_mapsDetailsToSuccess() =
        runTest(mainDispatcher.dispatcher) {
            val details = details()
            val repo = FakeVideoRepository(responses = mutableListOf({ _, _ -> Result.success(details) }))
            val viewModel = WatchViewModel(repo, FakePositions(), FakeSettingsRepository())

            viewModel.load("vid-1")
            advanceUntilIdle()

            val state = viewModel.state.value as UiState.Success
            assertEquals(details, state.data)
            assertEquals(listOf("vid-1" to null), repo.calls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun savePosition_persistsViaRepository() =
        runTest(mainDispatcher.dispatcher) {
            val positions = FakePositions()
            val viewModel =
                WatchViewModel(
                    FakeVideoRepository(responses = mutableListOf({ _, _ -> Result.success(details()) })),
                    positions,
                    FakeSettingsRepository(),
                )
            viewModel.load("vid-1")
            advanceUntilIdle()

            viewModel.savePosition(41_000L)
            advanceUntilIdle()

            assertEquals(41_000L, positions.saved["vid-1"])
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun historyOffSkipsPositionSave() =
        runTest(mainDispatcher.dispatcher) {
            val positions = FakePositions()
            val viewModel =
                WatchViewModel(
                    FakeVideoRepository(responses = mutableListOf({ _, _ -> Result.success(details()) })),
                    positions,
                    FakeSettingsRepository(AppSettings(recordWatchHistory = false)),
                )
            viewModel.load("vid-1")
            advanceUntilIdle()

            viewModel.savePosition(41_000L)
            advanceUntilIdle()

            assertTrue("history OFF must not write new positions", positions.saved.isEmpty())
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun historyOffOnClearsStoredPositions() =
        runTest(mainDispatcher.dispatcher) {
            val settings = FakeSettingsRepository(AppSettings(recordWatchHistory = true))
            val viewModel =
                WatchViewModel(
                    FakeVideoRepository(responses = mutableListOf({ _, _ -> Result.success(details()) })),
                    FakePositions(),
                    settings,
                )
            advanceUntilIdle()
            assertEquals(0, settings.clearWatchHistoryCalls)
            assertEquals(0, settings.clearPlaybackPositionsCalls)

            settings.emit(AppSettings(recordWatchHistory = false))
            advanceUntilIdle()

            assertEquals(1, settings.clearWatchHistoryCalls)
            assertEquals(1, settings.clearPlaybackPositionsCalls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun resumeStillUsesOnlyResumePlaybackFlag() =
        runTest(mainDispatcher.dispatcher) {
            val historyOffResumeOnPositions = FakePositions(initial = mapOf("vid-1" to 42_000L))
            val historyOffResumeOn =
                WatchViewModel(
                    FakeVideoRepository(responses = mutableListOf({ _, _ -> Result.success(details()) })),
                    historyOffResumeOnPositions,
                    FakeSettingsRepository(AppSettings(recordWatchHistory = false, resumePlayback = true)),
                )
            historyOffResumeOn.load("vid-1")
            advanceUntilIdle()
            assertEquals(42_000L, historyOffResumeOn.startPositionMs.value)
            assertEquals("resume must ignore the history toggle", 1, historyOffResumeOnPositions.getCalls)
            historyOffResumeOn.viewModelScope.cancel()

            val historyOnResumeOffPositions = FakePositions(initial = mapOf("vid-1" to 42_000L))
            val historyOnResumeOff =
                WatchViewModel(
                    FakeVideoRepository(responses = mutableListOf({ _, _ -> Result.success(details()) })),
                    historyOnResumeOffPositions,
                    FakeSettingsRepository(AppSettings(recordWatchHistory = true, resumePlayback = false)),
                )
            historyOnResumeOff.load("vid-1")
            advanceUntilIdle()
            assertEquals(0L, historyOnResumeOff.startPositionMs.value)
            assertEquals("resume OFF must not read a stored position", 0, historyOnResumeOffPositions.getCalls)
            historyOnResumeOff.viewModelScope.cancel()
        }

    @Test
    fun retry_refetchesAfterError() =
        runTest(mainDispatcher.dispatcher) {
            val details = details()
            val repo =
                FakeVideoRepository(
                    responses =
                        mutableListOf(
                            { _, _ -> Result.failure(IOException("boom")) },
                            { _, _ -> Result.success(details) },
                        ),
                )
            val viewModel = WatchViewModel(repo, FakePositions(), FakeSettingsRepository())

            viewModel.load("vid-1")
            advanceUntilIdle()
            assertTrue(viewModel.state.value is UiState.Error)

            viewModel.retry()
            advanceUntilIdle()

            assertEquals(listOf("vid-1" to null, "vid-1" to null), repo.calls)
            assertEquals(details, (viewModel.state.value as UiState.Success).data)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun playbackError_surfacesErrorAndRetryStreamRefetchesWithCap() =
        runTest(mainDispatcher.dispatcher) {
            val details = details()
            val positions = FakePositions(initial = mapOf("vid-1" to 42_000L))
            val repo =
                FakeVideoRepository(
                    responses =
                        mutableListOf(
                            { _, _ -> Result.success(details) },
                            { _, _ -> Result.success(details) },
                        ),
                )
            val viewModel = WatchViewModel(repo, positions, FakeSettingsRepository())

            viewModel.load("vid-1", 1080)
            advanceUntilIdle()
            assertEquals(1, repo.calls.size)

            // Media3 reports a failed googlevideo.com URL after the details loaded.
            viewModel.onPlaybackError(IOException("HTTP 403 on media URL"))
            advanceUntilIdle()
            assertTrue(viewModel.state.value is UiState.Error)

            viewModel.retryStream()
            advanceUntilIdle()

            assertEquals(listOf("vid-1" to 1080, "vid-1" to 1080), repo.calls)
            assertEquals(details, (viewModel.state.value as UiState.Success).data)
            assertEquals(42_000L, viewModel.startPositionMs.value)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun positionIsUsedAsStartPosition() =
        runTest(mainDispatcher.dispatcher) {
            val positions = FakePositions(initial = mapOf("vid-1" to 42_000L))
            val viewModel =
                WatchViewModel(
                    FakeVideoRepository(responses = mutableListOf({ _, _ -> Result.success(details()) })),
                    positions,
                    FakeSettingsRepository(),
                )

            viewModel.load("vid-1")
            advanceUntilIdle()

            assertEquals(42_000L, viewModel.startPositionMs.value)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun load_resumeSettingGatesStoredPosition() =
        runTest(mainDispatcher.dispatcher) {
            val positions = FakePositions(initial = mapOf("vid-1" to 42_000L))
            val enabled =
                WatchViewModel(
                    FakeVideoRepository(responses = mutableListOf({ _, _ -> Result.success(details()) })),
                    positions,
                    FakeSettingsRepository(AppSettings(resumePlayback = true)),
                )
            enabled.load("vid-1")
            advanceUntilIdle()
            assertEquals(42_000L, enabled.startPositionMs.value)
            assertEquals("resume ON must read the stored position", 1, positions.getCalls)
            enabled.viewModelScope.cancel()

            val disabledPositions = FakePositions(initial = mapOf("vid-1" to 42_000L))
            val disabled =
                WatchViewModel(
                    FakeVideoRepository(responses = mutableListOf({ _, _ -> Result.success(details()) })),
                    disabledPositions,
                    FakeSettingsRepository(AppSettings(resumePlayback = false)),
                )
            disabled.load("vid-1")
            advanceUntilIdle()
            assertEquals("resume OFF must start at zero", 0L, disabled.startPositionMs.value)
            assertEquals("resume OFF must not read a stored position", 0, disabledPositions.getCalls)
            disabled.viewModelScope.cancel()
        }

    @Test
    fun setQuality_failedRefetchRevertsCapToStillPlayingSource() =
        runTest(mainDispatcher.dispatcher) {
            val details = details()
            val repo =
                FakeVideoRepository(
                    responses =
                        mutableListOf(
                            { _, _ -> Result.success(details) },
                            { _, _ -> Result.failure(IOException("upgrade unavailable")) },
                        ),
                )
            val viewModel =
                WatchViewModel(
                    repo,
                    FakePositions(initial = mapOf("vid-1" to 42_000L)),
                    FakeSettingsRepository(),
                )
            advanceUntilIdle() // the screen waits for settingsReady before loading
            viewModel.load("vid-1", 360)
            advanceUntilIdle()
            assertEquals(360, viewModel.effectiveMaxHeight.value)

            viewModel.setQuality(720)
            advanceUntilIdle()

            assertEquals("cap must match the source still playing", 360, viewModel.effectiveMaxHeight.value)
            assertTrue("failed upgrade must not unmount the player", viewModel.state.value is UiState.Success)
            assertEquals(details, (viewModel.state.value as UiState.Success).data)
            assertEquals(42_000L, viewModel.startPositionMs.value)
            assertEquals(listOf("vid-1" to 360, "vid-1" to 720), repo.calls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun setQuality_reloadsDetailsWithChosenCap() =
        runTest(mainDispatcher.dispatcher) {
            val details = details()
            val positions = FakePositions(initial = mapOf("vid-1" to 42_000L))
            val repo = FakeVideoRepository(responses = mutableListOf({ _, _ -> Result.success(details) }))
            val viewModel = WatchViewModel(repo, positions, FakeSettingsRepository())

            viewModel.load("vid-1")
            advanceUntilIdle()

            viewModel.setQuality(720)
            advanceUntilIdle()

            assertEquals(listOf("vid-1" to null, "vid-1" to 720), repo.calls)
            assertEquals(details, (viewModel.state.value as UiState.Success).data)
            assertEquals("Stored position must survive the source change", 42_000L, viewModel.startPositionMs.value)

            viewModel.setQuality(null)
            advanceUntilIdle()

            assertEquals(listOf("vid-1" to null, "vid-1" to 720, "vid-1" to null), repo.calls)
            assertEquals(42_000L, viewModel.startPositionMs.value)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun onPlaybackError_onInitialLoad_refetchesAtAutoAndKeepsPlaying() =
        runTest(mainDispatcher.dispatcher) {
            val details = details()
            val repo =
                FakeVideoRepository(
                    responses =
                        mutableListOf(
                            { _, _ -> Result.success(details) },
                            { _, _ -> Result.success(details) },
                        ),
                )
            val viewModel = WatchViewModel(repo, FakePositions(), FakeSettingsRepository())
            advanceUntilIdle() // seed the persisted cap before loading

            // A saved 1080p cap resolves a stream that the CDN rejects with 403.
            viewModel.load("vid-1", 1080)
            advanceUntilIdle()
            viewModel.onPlaybackError(IOException("HTTP 403 on media URL"))
            advanceUntilIdle()

            assertTrue("player must keep playing", viewModel.state.value is UiState.Success)
            assertEquals(null, viewModel.effectiveMaxHeight.value)
            assertEquals(listOf("vid-1" to 1080, "vid-1" to null), repo.calls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun onPlaybackError_afterQualitySwitch_refetchesAtAutoAndKeepsPlaying() =
        runTest(mainDispatcher.dispatcher) {
            val details = details()
            val repo =
                FakeVideoRepository(
                    responses =
                        mutableListOf(
                            { _, _ -> Result.success(details) },
                            { _, _ -> Result.success(details) },
                            { _, _ -> Result.success(details) },
                        ),
                )
            val viewModel = WatchViewModel(repo, FakePositions(), FakeSettingsRepository())
            advanceUntilIdle() // seed the persisted cap before loading

            viewModel.load("vid-1", 360)
            advanceUntilIdle()
            viewModel.setQuality(720)
            advanceUntilIdle()

            // Media3 rejects the freshly resolved 720p URL; Auto must be retried
            // so the player keeps playing instead of getting stuck.
            viewModel.onPlaybackError(IOException("HTTP 403 on media URL"))
            advanceUntilIdle()

            assertTrue("player must keep playing", viewModel.state.value is UiState.Success)
            assertEquals(null, viewModel.effectiveMaxHeight.value)
            assertEquals(
                listOf("vid-1" to 360, "vid-1" to 720, "vid-1" to null),
                repo.calls,
            )
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun onPlaybackError_whenAutoFallbackFails_publishesError() =
        runTest(mainDispatcher.dispatcher) {
            val details = details()
            val repo =
                FakeVideoRepository(
                    responses =
                        mutableListOf(
                            { _, _ -> Result.success(details) },
                            { _, _ -> Result.failure(IOException("Auto fallback unavailable")) },
                        ),
                )
            val viewModel = WatchViewModel(repo, FakePositions(), FakeSettingsRepository())
            advanceUntilIdle() // seed the persisted cap before loading

            viewModel.load("vid-1", 1080)
            advanceUntilIdle()
            viewModel.onPlaybackError(IOException("HTTP 403 on media URL"))
            advanceUntilIdle()

            assertTrue("a failed Auto fallback must surface the retryable error", viewModel.state.value is UiState.Error)
            assertEquals(listOf("vid-1" to 1080, "vid-1" to null), repo.calls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun setQuality_keepsPlayerMountedAndPreservesPosition() =
        runTest(mainDispatcher.dispatcher) {
            val details = details()
            val repo =
                FakeVideoRepository(
                    responses =
                        mutableListOf(
                            { _, _ -> Result.success(details) },
                            { _, _ -> Result.success(details) },
                        ),
                )
            val positions = FakePositions(initial = mapOf("vid-1" to 42_000L))
            val viewModel = WatchViewModel(repo, positions, FakeSettingsRepository())

            viewModel.load("vid-1")
            advanceUntilIdle()
            assertTrue(viewModel.state.value is UiState.Success)

            viewModel.setQuality(720)

            // The refetch must not publish Loading: doing so unmounts VideoPlayer
            // and releases the ExoPlayer, restarting the video on every switch.
            assertTrue("quality switch must not unmount the player", viewModel.state.value is UiState.Success)
            assertEquals(720, viewModel.effectiveMaxHeight.value)
            assertEquals("stored position must not be reset", 42_000L, viewModel.startPositionMs.value)

            advanceUntilIdle()
            assertTrue(viewModel.state.value is UiState.Success)
            assertEquals(listOf("vid-1" to null, "vid-1" to 720), repo.calls)
            assertEquals(42_000L, viewModel.startPositionMs.value)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun globalPlayerSettings_persistViaSettingsRepository() =
        runTest(mainDispatcher.dispatcher) {
            val settings = FakeSettingsRepository()
            val viewModel =
                WatchViewModel(
                    FakeVideoRepository(responses = mutableListOf({ _, _ -> Result.success(details()) })),
                    FakePositions(),
                    settings,
                )

            viewModel.onPlayerSetting("original_audio", true)
            viewModel.onPlayerSetting("max_height", 720)
            advanceUntilIdle()

            assertTrue(settings.latest.preferredOriginalAudio)
            assertEquals(720, settings.latest.maxHeight)
            assertEquals(2, settings.updateCalls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun perVideoPlayerSettings_doNotPersist() =
        runTest(mainDispatcher.dispatcher) {
            val settings = FakeSettingsRepository()
            val viewModel =
                WatchViewModel(
                    FakeVideoRepository(responses = mutableListOf({ _, _ -> Result.success(details()) })),
                    FakePositions(),
                    settings,
                )

            viewModel.onPlayerSetting("repeat", true)
            viewModel.onPlayerSetting("screen_mode", "fill")
            viewModel.onPlayerSetting("brightness_gesture", false)
            advanceUntilIdle()

            assertEquals(0, settings.updateCalls)
            assertEquals(AppSettings(), settings.latest)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun qualityCap_isSeededFromPersistedSettingsBeforeLoad() =
        runTest(mainDispatcher.dispatcher) {
            val settings = FakeSettingsRepository(AppSettings(maxHeight = 720))
            val repo = FakeVideoRepository(responses = mutableListOf({ _, _ -> Result.success(details()) }))
            val viewModel = WatchViewModel(repo, FakePositions(), settings)
            advanceUntilIdle()

            assertTrue(viewModel.settingsReady.value)
            assertEquals(720, viewModel.effectiveMaxHeight.value)

            viewModel.load("vid-1", viewModel.effectiveMaxHeight.value)
            advanceUntilIdle()
            assertEquals(listOf("vid-1" to 720), repo.calls)

            viewModel.setQuality(360)
            advanceUntilIdle()
            assertEquals(360, viewModel.effectiveMaxHeight.value)
            assertEquals(listOf("vid-1" to 720, "vid-1" to 360), repo.calls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun ageRestrictedVideoStaysInErrorInsteadOfPlayer() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideoRepository(
                    responses = mutableListOf({ _, _ -> Result.success(details().copy(ageRestricted = true)) }),
                )
            val viewModel = WatchViewModel(repo, FakePositions(), FakeSettingsRepository())

            viewModel.load("vid-1")
            advanceUntilIdle()

            assertTrue("age-restricted details must never reach the player", viewModel.state.value !is UiState.Success)
            assertTrue("age restriction must leave a retryable error state", viewModel.state.value is UiState.Error)
            assertEquals(listOf("vid-1" to null), repo.calls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun ageRestrictedVideoIsAllowedWhenSettingIsEnabled() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideoRepository(
                    responses = mutableListOf({ _, _ -> Result.success(details().copy(ageRestricted = true)) }),
                )
            val settings = FakeSettingsRepository(AppSettings(ageRestrictedContent = true))
            val viewModel = WatchViewModel(repo, FakePositions(), settings)

            viewModel.load("vid-1")
            advanceUntilIdle()

            assertTrue("the setting must allow age-restricted playback", viewModel.state.value is UiState.Success)
            assertEquals(listOf("vid-1" to null), repo.calls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun settingsFlowUpdatesEffectiveCap() =
        runTest(mainDispatcher.dispatcher) {
            val settings = FakeSettingsRepository(AppSettings(maxHeight = 1080, mobileDataLimit = "480"))
            val repo = FakeVideoRepository(responses = mutableListOf({ _, _ -> Result.success(details()) }))
            val viewModel = WatchViewModel(repo, FakePositions(), settings, isNetworkMetered = { true })
            advanceUntilIdle()
            assertEquals("the seeded cap must already be clamped", 480, viewModel.effectiveMaxHeight.value)

            viewModel.load("vid-1", viewModel.effectiveMaxHeight.value)
            advanceUntilIdle()
            assertEquals(listOf("vid-1" to 480), repo.calls)

            settings.emit(AppSettings(maxHeight = 1080, mobileDataLimit = "720"))
            advanceUntilIdle() // let the settings collector publish the new limit
            viewModel.setQuality(null)
            advanceUntilIdle()

            assertEquals(720, viewModel.effectiveMaxHeight.value)
            assertEquals(listOf("vid-1" to 480, "vid-1" to 720), repo.calls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun repoReceivesPersistedSettings() =
        runTest(mainDispatcher.dispatcher) {
            val settings = FakeSettingsRepository(AppSettings(shortsMaxHeight = 480, recordWatchHistory = false))
            val repo = FakeVideoRepository(responses = mutableListOf({ _, _ -> Result.success(details()) }))
            val viewModel = WatchViewModel(repo, FakePositions(), settings)

            viewModel.load("vid-1")
            advanceUntilIdle()

            assertEquals(1, repo.settingsCalls.size)
            assertEquals(480, repo.settingsCalls.first().shortsMaxHeight)
            assertFalse(repo.settingsCalls.first().recordWatchHistory)
            viewModel.viewModelScope.cancel()
        }

    private fun details() =
        VideoDetails(
            video =
                Video(
                    id = "vid-1",
                    title = "Назва",
                    channelId = "ch-1",
                    channelName = "Канал",
                    channelAvatarUrl = "https://example.test/avatar.jpg",
                    durationMillis = 65_000L,
                    viewCountText = "1,0 тисячі",
                    publishedText = "2 дні тому",
                    isLive = false,
                    thumbnailUrl = "https://example.test/thumb.jpg",
                ),
            description = "Опис відео",
            streams = listOf(PlaybackSource.Progressive("https://example.test/v.mp4", "video/mp4", 720)),
            related = emptyList(),
        )

    private class FakeSettingsRepository(initial: AppSettings = AppSettings()) : SettingsRepository {
        private val flow = MutableStateFlow(initial)

        override val settings: Flow<AppSettings> = flow

        val latest: AppSettings
            get() = flow.value

        var updateCalls = 0
            private set

        var clearWatchHistoryCalls = 0
            private set

        var clearPlaybackPositionsCalls = 0
            private set

        fun emit(value: AppSettings) {
            flow.value = value
        }

        override suspend fun update(transform: (AppSettings) -> AppSettings) {
            updateCalls++
            flow.value = transform(flow.value)
        }

        override suspend fun clearCachedMetadata() = Unit

        override suspend fun clearWatchHistory() {
            clearWatchHistoryCalls++
        }

        override suspend fun clearPlaybackPositions() {
            clearPlaybackPositionsCalls++
        }

        override suspend fun clearSearchHistory() = Unit
    }

    private class FakeVideoRepository(
        private val responses: MutableList<(String, Int?) -> Result<VideoDetails>> =
            mutableListOf({ _, _ -> Result.success(details()) }),
    ) : VideoRepository {
        val calls = mutableListOf<Pair<String, Int?>>()
        val settingsCalls = mutableListOf<AppSettings>()

        override suspend fun home(
            category: HomeCategory,
            continuation: String?,
        ): Result<FeedPage> = Result.success(FeedPage(emptyList(), null))

        override suspend fun shorts(continuation: String?): Result<ShortsPage> = Result.success(ShortsPage(emptyList(), null))

        override suspend fun videoDetails(
            videoId: String,
            maxHeight: Int?,
        ): Result<VideoDetails> {
            calls += videoId to maxHeight
            val response = if (responses.size == 1) responses.first() else responses.removeAt(0)
            return response(videoId, maxHeight)
        }

        override suspend fun videoDetails(
            videoId: String,
            maxHeight: Int?,
            settings: AppSettings,
        ): Result<VideoDetails> {
            settingsCalls += settings
            return videoDetails(videoId, maxHeight)
        }

        override suspend fun accountHistory(continuation: String?): Result<FeedPage> = Result.success(FeedPage(emptyList(), null))

        override suspend fun subscriptions(continuation: String?): Result<FeedPage> = Result.success(FeedPage(emptyList(), null))

        override suspend fun notifications(): Result<List<Video>> = Result.success(emptyList())

        companion object {
            private fun details() =
                VideoDetails(
                    video =
                        Video(
                            id = "vid-1",
                            title = "Назва",
                            channelId = "ch-1",
                            channelName = "Канал",
                            channelAvatarUrl = "",
                            durationMillis = 0L,
                            viewCountText = "",
                            publishedText = "",
                            isLive = false,
                            thumbnailUrl = "",
                        ),
                    description = "",
                    streams = emptyList(),
                    related = emptyList(),
                )
        }
    }

    private class FakePositions(
        initial: Map<String, Long> = emptyMap(),
    ) : PlaybackPositionRepository {
        val saved = initial.toMutableMap()
        var getCalls = 0
            private set

        override suspend fun get(videoId: String): Long {
            getCalls++
            return saved[videoId] ?: 0L
        }

        override suspend fun save(
            videoId: String,
            positionMs: Long,
        ) {
            saved[videoId] = positionMs
        }

        override suspend fun clearAll() {
            saved.clear()
        }

        override suspend fun all(): Flow<Map<String, Long>> = flowOf(saved.toMap())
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
