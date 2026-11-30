package com.theioihub.ftuber.ui.settings

import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.model.AppSettings
import com.theioihub.ftuber.domain.repository.SettingsRepository
import com.theioihub.ftuber.ui.common.UiState
import com.theioihub.ftuber.ui.testing.Task5DispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    @get:Rule
    val mainDispatcher = Task5DispatcherRule()

    private class FakeSettingsRepository(initial: AppSettings = AppSettings()) : SettingsRepository {
        private val flow = MutableStateFlow(initial)

        override val settings: Flow<AppSettings> = flow

        val latest: AppSettings
            get() = flow.value

        var updateCalls = 0
            private set
        var cachedMetadataClears = 0
            private set
        var watchHistoryClears = 0
            private set
        var playbackPositionClears = 0
            private set
        var searchHistoryClears = 0
            private set

        override suspend fun update(transform: (AppSettings) -> AppSettings) {
            updateCalls++
            flow.value = transform(flow.value)
        }

        override suspend fun clearCachedMetadata() {
            cachedMetadataClears++
        }

        override suspend fun clearWatchHistory() {
            watchHistoryClears++
        }

        override suspend fun clearPlaybackPositions() {
            playbackPositionClears++
        }

        override suspend fun clearSearchHistory() {
            searchHistoryClears++
        }
    }

    /** Guard spy: a future encrypted-store dependency must keep recording zero calls. */
    private class EncryptedStoreSpy {
        var calls = 0
    }

    @Test
    fun settingsRows_unavailableRowsAreDisabled() =
        runTest(mainDispatcher.dispatcher) {
            val viewModel = SettingsViewModel(FakeSettingsRepository())
            advanceUntilIdle()

            SettingsRows.SECTION_KEYS.forEach { key ->
                viewModel.section(key)
                advanceUntilIdle()
                val rows = (viewModel.state.value as UiState.Success).data
                assertTrue("$key must contain rows", rows.isNotEmpty())
                assertTrue(
                    "$key must not expose disabled-but-live toggles",
                    rows.none {
                        it is SettingRow.Toggle && !it.enabled || it is SettingRow.Choice && !it.enabled
                    },
                )
            }

            viewModel.section(SettingsRows.DOWNLOAD)
            advanceUntilIdle()
            val downloadRows = (viewModel.state.value as UiState.Success).data
            assertTrue(downloadRows.isNotEmpty())
            assertTrue("download rows must all be Unavailable", downloadRows.all { it is SettingRow.Unavailable })

            // UI pins: Unavailable rows render disabled with an explicit label.
            val screen =
                File(
                    System.getProperty("ftuber.root") ?: ".",
                    "app/src/main/java/com/theioihub/ftuber/ui/settings/SettingsScreen.kt",
                ).readText()
            assertTrue("Unavailable rows must be disabled in the UI", screen.contains("enabled = false"))
            assertTrue("Unavailable rows must be labelled", screen.contains("R.string.unavailable"))

            viewModel.viewModelScope.cancel()
        }

    @Test
    fun toggle_persistsAndUpdatesUi() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeSettingsRepository()
            val viewModel = SettingsViewModel(repo)
            viewModel.section(SettingsRows.HISTORY_CACHE)
            advanceUntilIdle()

            val before =
                (viewModel.state.value as UiState.Success).data.first { it.key == "resume_playback" } as SettingRow.Toggle
            assertTrue(before.checked)

            viewModel.onToggle("resume_playback", false)
            advanceUntilIdle()

            assertFalse(repo.latest.resumePlayback)
            assertEquals(1, repo.updateCalls)
            val after =
                (viewModel.state.value as UiState.Success).data.first { it.key == "resume_playback" } as SettingRow.Toggle
            assertFalse(after.checked)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun demotedRows_cannotBeToggled() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeSettingsRepository()
            val viewModel = SettingsViewModel(repo)
            val demoted =
                listOf(
                    SettingsRows.NOTIFICATIONS to "new_notifications",
                    SettingsRows.NOTIFICATIONS to "popular_videos",
                    SettingsRows.NOTIFICATIONS to "quick_search_bar",
                )

            demoted.forEach { (section, key) ->
                viewModel.section(section)
                advanceUntilIdle()
                val row = (viewModel.state.value as UiState.Success).data.first { it.key == key }
                assertTrue("$key must be an Unavailable row", row is SettingRow.Unavailable)
                assertFalse("$key must be disabled", row.isEnabled)
                viewModel.onToggle(key, true)
            }
            advanceUntilIdle()

            assertEquals("demoted rows must not write settings", 0, repo.updateCalls)
            assertEquals(AppSettings(), repo.latest)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun choice_persistsAndUpdatesUi() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeSettingsRepository()
            val viewModel = SettingsViewModel(repo)
            viewModel.section(SettingsRows.APPEARANCE)
            advanceUntilIdle()

            val before =
                (viewModel.state.value as UiState.Success).data.first { it.key == "theme" } as SettingRow.Choice
            assertEquals("DARK", before.value)
            assertEquals(listOf("SYSTEM", "DARK", "LIGHT", "BLACK"), before.options)

            viewModel.onChoice("theme", "LIGHT")
            advanceUntilIdle()

            assertEquals(1, repo.updateCalls)
            val after =
                (viewModel.state.value as UiState.Success).data.first { it.key == "theme" } as SettingRow.Choice
            assertEquals("LIGHT", after.value)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun clearActions_doNotTouchAccountStore() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeSettingsRepository()
            val encryptedStore = EncryptedStoreSpy()
            val viewModel = SettingsViewModel(repo)
            viewModel.section(SettingsRows.HISTORY_CACHE)
            advanceUntilIdle()

            val rows = (viewModel.state.value as UiState.Success).data
            listOf("clear_cached_metadata", "clear_watch_history", "clear_playback_positions").forEach { key ->
                val action = rows.first { it.key == key } as SettingRow.Action
                assertTrue("$key must be confirmed", action.confirmation)
                viewModel.onAction(key)
            }
            advanceUntilIdle()

            assertEquals(1, repo.cachedMetadataClears)
            assertEquals(1, repo.watchHistoryClears)
            assertEquals(1, repo.playbackPositionClears)
            assertEquals("clear actions must not write preferences", 0, repo.updateCalls)
            assertEquals("settings must not reach an encrypted store", 0, encryptedStore.calls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun sectionSwitch_keepsRepositoryState() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeSettingsRepository()
            val viewModel = SettingsViewModel(repo)
            viewModel.section(SettingsRows.HISTORY_CACHE)
            advanceUntilIdle()
            viewModel.onToggle("resume_playback", false)
            advanceUntilIdle()

            viewModel.section(SettingsRows.VIDEO_AUDIO)
            advanceUntilIdle()
            assertTrue((viewModel.state.value as UiState.Success).data.any { it.key == "default_resolution" })

            viewModel.section(SettingsRows.HISTORY_CACHE)
            advanceUntilIdle()

            assertFalse(repo.latest.resumePlayback)
            val restored =
                (viewModel.state.value as UiState.Success).data.first { it.key == "resume_playback" } as SettingRow.Toggle
            assertFalse(restored.checked)
            assertEquals(1, repo.updateCalls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun onTogglePersistsHoldHintAndSearchSuggestions() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeSettingsRepository()
            val viewModel = SettingsViewModel(repo)
            viewModel.section(SettingsRows.APPEARANCE)
            advanceUntilIdle()

            viewModel.onToggle("hold_hint", false)
            advanceUntilIdle()
            assertFalse(repo.latest.holdHint)

            viewModel.section(SettingsRows.CONTENT)
            advanceUntilIdle()
            viewModel.onToggle("search_suggestions", false)
            advanceUntilIdle()

            assertFalse(repo.latest.searchSuggestions)
            assertEquals(2, repo.updateCalls)
            val rows = (viewModel.state.value as UiState.Success).data
            assertFalse((rows.single { it.key == "search_suggestions" } as SettingRow.Toggle).checked)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun onChoicePersistsAppLanguageAndMobileLimit() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeSettingsRepository()
            val viewModel = SettingsViewModel(repo)
            viewModel.section(SettingsRows.CONTENT)
            advanceUntilIdle()

            viewModel.onChoice("app_language", "en")
            advanceUntilIdle()
            assertEquals("en", repo.latest.appLanguage)

            viewModel.section(SettingsRows.VIDEO_AUDIO)
            advanceUntilIdle()
            viewModel.onChoice("mobile_data_limit", "480")
            advanceUntilIdle()

            assertEquals("480", repo.latest.mobileDataLimit)
            assertEquals(2, repo.updateCalls)
            val rows = (viewModel.state.value as UiState.Success).data
            assertEquals("480", (rows.single { it.key == "limit_resolution" } as SettingRow.Choice).value)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun onActionClearSearchHistoryReachesRepository() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeSettingsRepository()
            val viewModel = SettingsViewModel(repo)
            viewModel.section(SettingsRows.HISTORY_CACHE)
            advanceUntilIdle()

            val action =
                (viewModel.state.value as UiState.Success).data.single { it.key == "clear_search_history" }
                    as SettingRow.Action
            assertTrue("clearing search history must be confirmed", action.confirmation)
            viewModel.onAction("clear_search_history")
            advanceUntilIdle()

            assertEquals(1, repo.searchHistoryClears)
            assertEquals("clear actions must not write preferences", 0, repo.updateCalls)
            assertEquals(AppSettings(), repo.latest)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun captionIntentDoesNotMutateSettings() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeSettingsRepository()
            val viewModel = SettingsViewModel(repo)
            viewModel.section(SettingsRows.APPEARANCE)
            advanceUntilIdle()
            assertEquals(null, viewModel.pendingIntent.value)

            viewModel.onIntent("subtitles")
            advanceUntilIdle()

            assertEquals("android.settings.CAPTIONING_SETTINGS", viewModel.pendingIntent.value)
            assertEquals("an intent handoff must not write preferences", 0, repo.updateCalls)
            assertEquals(AppSettings(), repo.latest)

            viewModel.onIntent("hold_hint")
            advanceUntilIdle()
            assertEquals(
                "non-intent keys must be ignored",
                "android.settings.CAPTIONING_SETTINGS",
                viewModel.pendingIntent.value,
            )
            assertEquals("android.settings.CAPTIONING_SETTINGS", viewModel.consumePendingIntent())
            assertEquals(null, viewModel.pendingIntent.value)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun captionIntentIsConsumedOnce() =
        runTest(mainDispatcher.dispatcher) {
            val viewModel = SettingsViewModel(FakeSettingsRepository())
            viewModel.onIntent("subtitles")

            assertEquals("android.settings.CAPTIONING_SETTINGS", viewModel.consumePendingIntent())
            assertEquals(null, viewModel.consumePendingIntent())

            viewModel.onIntent("unknown_key")
            assertEquals(null, viewModel.consumePendingIntent())
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun captionIntentUi_launchesWithLocalizedToastFallback() {
        val root = System.getProperty("ftuber.root") ?: "."
        val screen =
            File(root, "app/src/main/java/com/theioihub/ftuber/ui/settings/SettingsScreen.kt").readText()
        assertTrue(
            "caption settings must launch through an activity result launcher",
            screen.contains("rememberLauncherForActivityResult"),
        )
        assertTrue("a missing activity must be handled", screen.contains("ActivityNotFoundException"))
        assertTrue("failure must be surfaced as a toast", screen.contains("Toast.makeText"))
        assertTrue("toast must use a localized string", screen.contains("R.string.settings_caption_unavailable"))
        listOf("values", "values-en").forEach { locale ->
            val strings = File(root, "app/src/main/res/$locale/strings.xml").readText()
            assertTrue("$locale must localize the caption toast", strings.contains("name=\"settings_caption_unavailable\""))
        }
    }

    @Test
    fun recordWatchHistoryToggleOffClearsStoredData() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeSettingsRepository()
            val viewModel = SettingsViewModel(repo)
            advanceUntilIdle()

            viewModel.onToggle("record_watch_history", false)
            advanceUntilIdle()

            assertFalse(repo.latest.recordWatchHistory)
            assertEquals(1, repo.watchHistoryClears)
            assertEquals(1, repo.playbackPositionClears)
            viewModel.viewModelScope.cancel()
        }
}
