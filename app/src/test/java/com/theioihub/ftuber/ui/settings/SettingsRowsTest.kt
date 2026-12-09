package com.theioihub.ftuber.ui.settings

import com.theioihub.ftuber.domain.model.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Pure catalog pins: a row may look live only when the app consumes its value. */
class SettingsRowsTest {
    private val demoted = mapOf<String, List<String>>()

    @Test
    fun onlyConsumedRowsAreEnabled() {
        val rows = SettingsRows.SECTION_KEYS.flatMap { SettingsRows.rows(it, AppSettings()) }
        val enabledKeys = rows.filter { it.isEnabled }.map { it.key }.toSet()

        assertEquals(
            setOf(
                "default_resolution",
                "stream_resolution",
                "limit_resolution",
                "brightness_gesture_side",
                "volume_gesture_side",
                "show_higher_resolution",
                "show_search_thumbnails",
                "video_format",
                "audio_format",
                "theme",
                "hold_hint",
                "subtitles",
                "tablet_mode",
                "record_watch_history",
                "resume_playback",
                "positions_in_lists",
                "search_history",
                "clear_cached_metadata",
                "clear_watch_history",
                "clear_playback_positions",
                "clear_search_history",
                "app_language",
                "original_audio",
                "content_language",
                "content_country",
                "age_restricted_content",
                "safe_mode",
                "search_suggestions",
                "new_notifications",
                "popular_videos",
                "quick_search_bar",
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

    @Test
    fun videoAudioRowsAreAllLiveIncludingPreviewThumbnails() {
        val rows = SettingsRows.rows(SettingsRows.VIDEO_AUDIO, AppSettings())
        val preview = rows.single { it.key == "show_search_thumbnails" }
        assertTrue("preview thumbnails must be a toggle", preview is SettingRow.Toggle)
        assertTrue(preview.isEnabled)
        assertTrue((preview as SettingRow.Toggle).checked)

        val live = rows
        assertTrue("video/audio must have live rows", live.isNotEmpty())
        assertTrue(
            "unexpected disabled row: ${live.filter { !it.isEnabled }.map { it.key }}",
            live.all { it.isEnabled && it !is SettingRow.Unavailable },
        )
        assertTrue(live.single { it.key == "show_higher_resolution" } is SettingRow.Toggle)
        assertTrue(live.single { it.key == "video_format" } is SettingRow.Choice)
        assertTrue(live.single { it.key == "audio_format" } is SettingRow.Choice)
        assertTrue(live.single { it.key == "stream_resolution" } is SettingRow.Choice)
        assertTrue(live.single { it.key == "limit_resolution" } is SettingRow.Choice)
        assertFalse(SettingsRows.applyToggle(AppSettings(), "show_search_thumbnails", false).showSearchThumbnails)
    }

    @Test
    fun appearanceRowsIncludeCaptionIntent() {
        val rows = SettingsRows.rows(SettingsRows.APPEARANCE, AppSettings())
        val captions = rows.single { it.key == "subtitles" }
        assertTrue("subtitles must hand off to the system caption settings", captions is SettingRow.IntentAction)
        assertEquals("android.settings.CAPTIONING_SETTINGS", (captions as SettingRow.IntentAction).intentAction)
        assertTrue(captions.isEnabled)
        assertTrue(rows.single { it.key == "hold_hint" } is SettingRow.Toggle)
        assertTrue(rows.single { it.key == "tablet_mode" } is SettingRow.Choice)
    }

    @Test
    fun historyRowsIncludeFourClearActions() {
        val clearKeys =
            SettingsRows.rows(SettingsRows.HISTORY_CACHE, AppSettings())
                .filterIsInstance<SettingRow.Action>()
                .map { it.key }
        assertEquals(
            setOf(
                "clear_cached_metadata",
                "clear_watch_history",
                "clear_playback_positions",
                "clear_search_history",
            ),
            clearKeys.toSet(),
        )
        assertEquals("each clear action must appear once", 4, clearKeys.size)
    }

    @Test
    fun contentRowsAreAllLive() {
        val rows = SettingsRows.rows(SettingsRows.CONTENT, AppSettings())
        assertTrue("content must have live rows", rows.isNotEmpty())
        assertTrue(
            "unexpected disabled row: ${rows.filter { !it.isEnabled }.map { it.key }}",
            rows.all { it.isEnabled && it !is SettingRow.Unavailable },
        )
        assertTrue(rows.single { it.key == "app_language" } is SettingRow.Choice)
        assertTrue(rows.single { it.key == "content_language" } is SettingRow.Choice)
        assertTrue(rows.single { it.key == "content_country" } is SettingRow.Choice)
        assertTrue(rows.single { it.key == "safe_mode" } is SettingRow.Toggle)
        assertTrue(rows.single { it.key == "search_suggestions" } is SettingRow.Toggle)
    }

    @Test
    fun higherResolutionsOnlyWhenEnabled() {
        val base = SettingsRows.options("default_resolution", showHigher = false)
        val higher = SettingsRows.options("default_resolution", showHigher = true)
        assertEquals(listOf("auto", "240", "360", "480", "720", "1080"), base)
        assertEquals(base + listOf("1440", "2160"), higher)
        assertEquals(base, SettingsRows.optionValues("default_resolution"))

        fun resolutionOptions(settings: AppSettings): List<String> {
            val row = SettingsRows.rows(SettingsRows.VIDEO_AUDIO, settings).single { it.key == "default_resolution" }
            return (row as SettingRow.Choice).options
        }
        assertEquals(base, resolutionOptions(AppSettings()))
        assertEquals(higher, resolutionOptions(AppSettings().copy(showHigherResolutions = true)))
    }

    @Test
    fun choiceValuesArePinned() {
        assertEquals(
            listOf("none", "240", "360", "480", "720", "1080"),
            SettingsRows.optionValues("mobile_data_limit"),
        )
        assertEquals(listOf("SYSTEM", "uk", "en"), SettingsRows.optionValues("app_language"))
        assertEquals(listOf("uk", "en"), SettingsRows.optionValues("content_language"))
        assertEquals(listOf("UA", "US", "GB", "DE", "PL"), SettingsRows.optionValues("content_country"))
        assertEquals(listOf("AUTO", "PHONE", "TABLET"), SettingsRows.optionValues("tablet_mode"))
        assertEquals(listOf("auto", "360", "480", "720", "1080"), SettingsRows.optionValues("shorts_max_height"))
        assertEquals(listOf("WEBM", "MP4"), SettingsRows.optionValues("video_format"))
        assertEquals(listOf("WEBM", "MP4"), SettingsRows.optionValues("audio_format"))
        // The recon row keys reuse the same pinned lists as the persisted field keys.
        assertEquals(SettingsRows.optionValues("mobile_data_limit"), SettingsRows.optionValues("limit_resolution"))
        assertEquals(SettingsRows.optionValues("shorts_max_height"), SettingsRows.optionValues("stream_resolution"))
    }

    @Test
    fun themeOptionsIncludeBlackAndAreLocalized() {
        val pinned = listOf("SYSTEM", "DARK", "LIGHT", "BLACK")
        assertEquals(pinned, SettingsRows.optionValues("theme"))
        pinned.forEach { value ->
            assertNotNull("theme option $value needs a title resource", SettingsRows.optionTitleRes(value))
        }
    }

    @Test
    fun tabletModePinnedValueIsCanonicalAndLocalized() {
        val pinned = SettingsRows.optionValues("tablet_mode")
        assertEquals("AUTO", AppSettings().tabletMode)
        assertTrue("AUTO must be a pinned tablet_mode option", "AUTO" in pinned)
        pinned.forEach { value ->
            assertNotNull("tablet_mode option $value needs a title resource", SettingsRows.optionTitleRes(value))
        }
        assertNotNull(SettingsRows.optionTitleRes("AUTO"))
    }
}
