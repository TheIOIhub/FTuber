package com.theioihub.ftuber.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PlayerControlsTest {
    private val root = File(System.getProperty("ftuber.root") ?: ".")

    @Test
    fun fullscreenControl_isIconOnlyWithContentDescription() {
        val controls = source("player/src/main/java/com/theioihub/ftuber/player/PlayerControls.kt")

        assertTrue(
            "fullscreen must be an IconButton wired to the toggle",
            Regex("""IconButton\(onClick = onToggleFullscreen\)""").containsMatchIn(controls),
        )
        assertTrue(
            "enter-fullscreen icon",
            Regex("""Icons\.(Filled\.)?FullscreenExit""").containsMatchIn(controls),
        )
        assertTrue(
            "exit-fullscreen icon",
            Regex("""Icons\.(Filled\.)?Fullscreen\b""").containsMatchIn(controls),
        )
        assertTrue(
            "the icon must carry a localized content description",
            Regex("""contentDescription\s*=\s*stringResource\(""").containsMatchIn(controls),
        )
        assertTrue("reuse the existing fullscreen label", "R.string.player_fullscreen" in controls)
        assertTrue("reuse the existing exit-fullscreen label", "R.string.player_exit_fullscreen" in controls)

        assertFalse(
            "the toggle must not be a clickable Text",
            "clickable(onClick = onToggleFullscreen)" in controls,
        )
        assertFalse(
            "fullscreen strings must not be rendered as a word label",
            Regex("""text\s*=\s*stringResource\(\s*if \(isFullscreen\)""").containsMatchIn(controls),
        )

        val uk = source("player/src/main/res/values/strings.xml")
        val en = source("player/src/main/res/values-en/strings.xml")
        listOf("player_fullscreen", "player_exit_fullscreen").forEach { key ->
            assertTrue("missing uk $key", "name=\"$key\"" in uk)
            assertTrue("missing en $key", "name=\"$key\"" in en)
        }
    }

    @Test
    fun progressControls_areThinAndKeepSeekAndTimeLabels() {
        val controls = source("player/src/main/java/com/theioihub/ftuber/player/PlayerControls.kt")
        val bar = controls.substringAfter("PlayerBottomBar(")

        assertTrue("progress slider must be thinner than the default", "Modifier.height(20.dp)" in bar)
        assertTrue("slider thumb must be small", "Modifier.size(10.dp)" in bar)
        assertTrue("seek callback must stay wired", "onValueChange = { onSeekTo(it.toLong()) }" in bar)
        assertTrue("time labels must stay localized", "Formatters.duration(positionMs)" in bar)
        assertTrue("duration label must stay localized", "Formatters.duration(durationMs)" in bar)
        assertTrue("time text must be smaller", "fontSize = 10.sp" in bar)
    }

    @Test
    fun controlsLayout_containsTopCenterBottomSections() {
        val controls = source("player/src/main/java/com/theioihub/ftuber/player/PlayerControls.kt")

        assertTrue("controls root must fill available player size", "Column(modifier = modifier.fillMaxSize())" in controls)
        assertTrue("top bar must include back action", "Icons.AutoMirrored.Filled.ArrowBack" in controls)
        assertTrue("center must include play/pause action", "onTogglePlay" in controls)
        assertTrue("bottom must include fullscreen toggle", "onToggleFullscreen" in controls)
        assertTrue("quality action must remain", "onOpenQuality" in controls)
        assertTrue("settings action must remain", "onOpenSettings" in controls)
    }

    private fun source(relativePath: String): String = File(root, relativePath).readText()
}
