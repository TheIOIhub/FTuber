package com.theioihub.ftuber.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PlayerSettingsSheetTest {
    @Test
    fun playerSheet_reusesPlayerSelectors() {
        val sheet = source("player/src/main/java/com/theioihub/ftuber/player/PlayerSettingsSheet.kt")
        val player = source("player/src/main/java/com/theioihub/ftuber/player/VideoPlayer.kt")
        val controls = source("player/src/main/java/com/theioihub/ftuber/player/PlayerControls.kt")
        val watch = source("app/src/main/java/com/theioihub/ftuber/ui/watch/WatchScreen.kt")

        assertTrue("sheet must delegate audio tracks to the existing selector", "onAudioTracks()" in sheet)
        assertTrue("sheet must delegate quality to the existing selector", "onQuality()" in sheet)
        assertFalse("sheet must not copy the quality ladder", "144p" in sheet)
        assertFalse("sheet must not copy the top quality", "2160p" in sheet)
        assertFalse("sheet must not duplicate audio-track label formatting", "audioTrackLabel" in sheet)

        assertTrue("player must reuse AudioTrackSelector", "AudioTrackSelector(" in player)
        assertTrue("player must reuse QualitySelector", "QualitySelector(" in player)
        assertTrue("sheet gear must open both selectors", "onAudioTracks = " in player && "onQuality = " in player)
        assertTrue("player must host the sheet", "PlayerSettingsSheet(" in player)
        assertTrue("top bar must expose a gear", "Icons.Filled.Settings" in controls || "Icons.Default.Settings" in controls)

        assertFalse("watch screen must not duplicate the audio menu", "AudioTrackSelector" in watch)
        assertFalse("watch screen must not duplicate the quality menu", "QualitySelector" in watch)
    }

    @Test
    fun playerSettingsRows_exactIdsAndLabels() {
        val expected =
            listOf(
                "quality" to "Якість",
                "audio_track" to "Аудіодоріжка",
                "repeat" to "Повторювати",
                "screen_mode" to "Режим екрана",
                "brightness_gesture" to "Жест яскравості",
                "volume_gesture" to "Жест гучності",
                "lock_screen" to "Блокування екрана",
                "speed" to "Швидкість",
                "timer" to "Таймер сну",
                "sound" to "Звук",
                "original_audio" to "Оригінальна аудіодоріжка",
                "content_language" to "Мова контента",
                "cast" to "Трансляція",
                "browser" to "Переглядач",
                "subtitles" to "Субтитри",
            )
        assertEquals(expected.map { it.first }, PlayerSettingsRows.ids)
        expected.forEach { (id, label) -> assertEquals(label, PlayerSettingsRows.label(id)) }
        assertEquals("unknown_id", PlayerSettingsRows.label("unknown_id"))
        assertEquals(
            listOf("Відтворення", "Зображення", "Інше"),
            PlayerSettingsRows.groups,
        )
        assertEquals(
            PlayerSettingsRows.ids.toSet(),
            PlayerSettingsRows.groups.flatMap { PlayerSettingsRows.idsInGroup(it) }.toSet(),
        )
    }

    @Test
    fun playerSettingsRows_unavailableRowsMarked() {
        val required = listOf("cast", "subtitles", "sound", "content_language")
        assertTrue(required.all { it in PlayerSettingsRows.unavailableIds })
        assertTrue(PlayerSettingsRows.unavailableIds.all { it in PlayerSettingsRows.ids })
        assertFalse("speed must be available", "speed" in PlayerSettingsRows.unavailableIds)
        assertFalse("timer must be available", "timer" in PlayerSettingsRows.unavailableIds)
        assertFalse("lock_screen must be available", "lock_screen" in PlayerSettingsRows.unavailableIds)
        assertFalse("browser must be available", "browser" in PlayerSettingsRows.unavailableIds)

        val sheet = source("player/src/main/java/com/theioihub/ftuber/player/PlayerSettingsSheet.kt")
        assertTrue("unavailable rows need an explicit label", "R.string.player_settings_unavailable" in sheet)
        assertTrue("unavailable rows must be disabled", "enabled = !unavailable" in sheet)
        assertTrue("current values must use the accent color", "AccentGreen" in sheet)
    }

    @Test
    fun perVideoSettingsSurviveSheetDismissal() {
        // The state object lives in the player, so a dismissed/reopened sheet only re-renders it.
        var state = PlayerVideoSettings()
        state = state.toggleRepeat().nextScreenMode().toggleBrightnessGesture().toggleVolumeGesture()
        assertTrue(state.repeat)
        assertEquals(1, state.screenMode)
        assertFalse(state.brightnessGesture)
        assertFalse(state.volumeGesture)

        val player = source("player/src/main/java/com/theioihub/ftuber/player/VideoPlayer.kt")
        val sheet = source("player/src/main/java/com/theioihub/ftuber/player/PlayerSettingsSheet.kt")
        assertTrue(
            "per-video state must survive a quality switch (same video key)",
            "remember(videoKey) { mutableStateOf(PlayerVideoSettings()) }" in player,
        )
        assertTrue("sheet must receive hoisted state", "videoSettings = videoSettings" in player)
        assertFalse("sheet must not own per-video remembers", "mutableStateOf(false)" in sheet)
    }

    @Test
    fun qualityHighlightMatchesAppliedCap() {
        val player = source("player/src/main/java/com/theioihub/ftuber/player/VideoPlayer.kt")
        val sheet = source("player/src/main/java/com/theioihub/ftuber/player/PlayerSettingsSheet.kt")
        assertTrue(
            "player must pass the cap actually applied to playback into the sheet",
            "appliedMaxHeight = maxHeight" in player,
        )
        assertTrue(
            "sheet must default to the persisted cap only when no applied cap is supplied",
            "appliedMaxHeight: Int? = settings.maxHeight" in sheet,
        )
        assertTrue("quality value must read the applied cap", "when (appliedMaxHeight)" in sheet)
    }

    @Test
    fun screenMode_appliesInFullscreenToo() {
        val player = source("player/src/main/java/com/theioihub/ftuber/player/VideoPlayer.kt")
        assertTrue("PlayerView resize mode must follow the shared per-video state", "view.resizeMode =" in player)
        assertTrue("all three modes must be reachable", "RESIZE_MODE_FILL" in player)
        assertTrue("FIT must be reachable", "RESIZE_MODE_FIT" in player)
        assertTrue("ZOOM must be reachable", "RESIZE_MODE_ZOOM" in player)
    }

    @Test
    fun sheetToggles_areBoundToPlayerEffects() {
        val player = source("player/src/main/java/com/theioihub/ftuber/player/VideoPlayer.kt")

        assertTrue("repeat switch must reach Media3", "applyRepeatMode(repeatModeSink" in player)
        assertTrue("gesture switches must feed the overlay", "effectiveGestureSides(" in player)
        assertTrue("quality cap must be refreshed when it changes", "applyTrackCap(trackSelectionTarget" in player)
    }

    @Test
    fun higherRungsHiddenWhenDisabled() {
        val options = PlayerSettingsRows.qualityOptions(showHigher = false)
        assertEquals("auto", options.first())
        assertTrue("240p" in options)
        assertTrue("1080p" in options)
        assertFalse("1440p must stay hidden", "1440p" in options)
        assertFalse("2160p must stay hidden", "2160p" in options)
    }

    @Test
    fun higherRungsVisibleWhenEnabled() {
        val options = PlayerSettingsRows.qualityOptions(showHigher = true)
        assertTrue("1440p" in options)
        assertTrue("2160p" in options)
        assertEquals(
            PlayerSettingsRows.qualityOptions(false) + listOf("1440p", "2160p"),
            options,
        )

        // The picker must actually use the catalog, not the unfiltered ladder.
        val controls = source("player/src/main/java/com/theioihub/ftuber/player/PlayerControls.kt")
        val selector = controls.substringAfter("fun QualitySelector(").substringBefore("/**\n * Custom Step 1 controls")
        assertTrue("picker must consume the gated catalog", "PlayerSettingsRows.qualityOptions(showHigher)" in selector)
    }

    @Test
    fun holdHintReachesGestureOverlay() {
        val player = source("player/src/main/java/com/theioihub/ftuber/player/VideoPlayer.kt")
        val overlay = source("player/src/main/java/com/theioihub/ftuber/player/PlayerGestureOverlay.kt")
        assertTrue("hold hint preference must reach the overlay", "showHoldHint = settings.holdHint" in player)
        assertTrue("overlay must expose the hold hint switch", "showHoldHint: Boolean" in overlay)
        assertTrue("hint label must come from resources", "R.string.player_hold_hint" in overlay)

        val uk = source("player/src/main/res/values/strings.xml")
        val en = source("player/src/main/res/values-en/strings.xml")
        assertTrue("player_hold_hint" in uk && "player_hold_hint" in en)
    }

    private fun source(relativePath: String): String {
        val root = System.getProperty("ftuber.root") ?: "."
        return File(root, relativePath).readText()
    }
}
