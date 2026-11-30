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
class SettingsGestureTest {
    @get:Rule
    val mainDispatcher = Task5DispatcherRule()

    private class FakeSettingsRepository(initial: AppSettings = AppSettings()) : SettingsRepository {
        private val flow = MutableStateFlow(initial)

        override val settings: Flow<AppSettings> = flow

        val latest: AppSettings
            get() = flow.value

        override suspend fun update(transform: (AppSettings) -> AppSettings) {
            flow.value = transform(flow.value)
        }

        override suspend fun clearCachedMetadata() = Unit

        override suspend fun clearWatchHistory() = Unit

        override suspend fun clearPlaybackPositions() = Unit

        override suspend fun clearSearchHistory() = Unit
    }

    @Test
    fun gestureSideRows_areLiveChoicesInVideoAudio() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeSettingsRepository()
            val viewModel = SettingsViewModel(repo)
            viewModel.section(SettingsRows.VIDEO_AUDIO)
            advanceUntilIdle()

            val rows = (viewModel.state.value as UiState.Success).data
            val brightness = rows.first { it.key == "brightness_gesture_side" } as SettingRow.Choice
            val volume = rows.first { it.key == "volume_gesture_side" } as SettingRow.Choice

            assertEquals("LEFT", brightness.value)
            assertEquals("RIGHT", volume.value)
            assertEquals(listOf("LEFT", "RIGHT", "OFF"), brightness.options)
            assertEquals(brightness.options, volume.options)
            assertTrue(brightness.title.isNotBlank())
            assertTrue(volume.title.isNotBlank())
            assertFalse(
                "gesture sides must not be unavailable rows",
                rows.any {
                    (it.key == "brightness_gesture_side" || it.key == "volume_gesture_side") &&
                        it is SettingRow.Unavailable
                },
            )

            viewModel.onChoice("brightness_gesture_side", "RIGHT")
            viewModel.onChoice("volume_gesture_side", "OFF")
            advanceUntilIdle()

            assertEquals("RIGHT", repo.latest.brightnessGestureSide)
            assertEquals("OFF", repo.latest.volumeGestureSide)
            val updated = (viewModel.state.value as UiState.Success).data
            assertEquals(
                "RIGHT",
                (updated.first { it.key == "brightness_gesture_side" } as SettingRow.Choice).value,
            )
            assertEquals(
                "OFF",
                (updated.first { it.key == "volume_gesture_side" } as SettingRow.Choice).value,
            )
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun gestureSideChoice_ignoresUnknownValues() {
        val settings = AppSettings()
        assertEquals(
            settings,
            SettingsRows.applyChoice(settings, "brightness_gesture_side", "MIDDLE"),
        )
        assertEquals(
            "OFF",
            SettingsRows.applyChoice(settings, "volume_gesture_side", "OFF").volumeGestureSide,
        )
    }

    @Test
    fun gestureSides_arePersistedAndLocalized() {
        val uk = source("app/src/main/res/values/strings.xml")
        val en = source("app/src/main/res/values-en/strings.xml")
        listOf(
            "settings_brightness_gesture_side",
            "settings_volume_gesture_side",
            "settings_gesture_side_left",
            "settings_gesture_side_right",
            "settings_gesture_side_off",
        ).forEach { key ->
            assertTrue("$key must have a Ukrainian string", "name=\"$key\"" in uk)
            assertTrue("$key must have an English fallback", "name=\"$key\"" in en)
        }

        val store = source("data/src/main/java/com/theioihub/ftuber/data/datastore/SettingsDataStore.kt")
        assertTrue("brightness side must be persisted", "BRIGHTNESS_GESTURE_SIDE_KEY" in store)
        assertTrue("volume side must be persisted", "VOLUME_GESTURE_SIDE_KEY" in store)
        assertTrue("brightness side must be restored", "brightnessGestureSide =" in store)
        assertTrue("volume side must be restored", "volumeGestureSide =" in store)
    }

    private fun source(relativePath: String): String {
        val root = System.getProperty("ftuber.root") ?: "."
        return File(root, relativePath).readText()
    }
}
