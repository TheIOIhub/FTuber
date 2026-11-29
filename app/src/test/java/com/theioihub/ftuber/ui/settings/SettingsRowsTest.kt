package com.theioihub.ftuber.ui.settings

import com.theioihub.ftuber.domain.model.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Pure catalog pins: a row may look live only when the app consumes its value. */
class SettingsRowsTest {
    private val demoted =
        mapOf(
            SettingsRows.APPEARANCE to listOf("hold_hint"),
            SettingsRows.HISTORY_CACHE to listOf("positions_in_lists"),
            SettingsRows.CONTENT to listOf("original_audio"),
            SettingsRows.NOTIFICATIONS to listOf("new_notifications", "popular_videos", "quick_search_bar"),
        )

    @Test
    fun onlyConsumedRowsAreEnabled() {
        val rows = SettingsRows.SECTION_KEYS.flatMap { SettingsRows.rows(it, AppSettings()) }
        val enabledKeys = rows.filter { it.isEnabled }.map { it.key }.toSet()

        assertEquals(
            setOf(
                "default_resolution",
                "brightness_gesture_side",
                "volume_gesture_side",
                "theme",
                "resume_playback",
                "clear_cached_metadata",
                "clear_watch_history",
                "clear_playback_positions",
            ),
            enabledKeys,
        )
        assertTrue("resume must be a live toggle", rows.first { it.key == "resume_playback" } is SettingRow.Toggle)
    }

    @Test
    fun unconsumedTogglesAreExplicitlyUnavailable() {
        demoted.forEach { (section, keys) ->
            keys.forEach { key ->
                val row = SettingsRows.rows(section, AppSettings()).first { it.key == key }
                assertTrue("$key must be an Unavailable row", row is SettingRow.Unavailable)
                assertFalse("$key must be disabled", row.isEnabled)
            }
        }
    }

    @Test
    fun unavailableLabelIsUkrainianAndDisabledInUi() {
        val root = System.getProperty("ftuber.root") ?: "."
        val uk = File(root, "app/src/main/res/values/strings.xml").readText()
        assertTrue("Unavailable rows need the explicit Ukrainian label", "name=\"unavailable\">Недоступно<" in uk)
        val screen = File(root, "app/src/main/java/com/theioihub/ftuber/ui/settings/SettingsScreen.kt").readText()
        assertTrue("Unavailable rows must be disabled", "clickable(enabled = false, onClick = {})" in screen)
        assertTrue("Unavailable rows must show the label", "R.string.unavailable" in screen)
    }
}
