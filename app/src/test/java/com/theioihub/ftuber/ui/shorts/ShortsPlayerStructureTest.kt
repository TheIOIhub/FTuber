package com.theioihub.ftuber.ui.shorts

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * JVM-testable structural pins for the two Compose-only invariants. Actual
 * rendering/visual behavior is exercised on the device (see the task report).
 */
class ShortsPlayerStructureTest {
    private val root = File(System.getProperty("ftuber.root") ?: ".")

    @Test
    fun shortsPlayer_isComposedUnconditionallyWithNullableSource() {
        val screen = source(SCREEN)
        val player = source(PLAYER)

        assertTrue("screen must pass the nullable source straight through", screen.contains("ShortsPlayer(source = source,"))
        assertFalse("screen must not conditionally compose the player", screen.contains("if (source != null)"))
        assertTrue("call-site source must be nullable", screen.contains("val source = currentDetails?.streams?.firstOrNull()"))
        assertTrue("player must accept a nullable source", player.contains("source: PlaybackSource?"))
    }

    @Test
    fun shortsPlayer_reusesOneRememberedPlayerAcrossSources() {
        val player = source(PLAYER)

        assertTrue("player is remembered once", Regex("""remember\s*\{""").containsMatchIn(player))
        assertFalse("remember must not be keyed by source", Regex("""remember\s*\([^)]*source""").containsMatchIn(player))
        assertTrue("disposal is tied to the player only", player.contains("DisposableEffect(player)"))
        assertTrue("null source stops and clears", player.contains("if (source == null)") && player.contains("player.clearMediaItems()"))
        assertTrue("non-null source sets a media source", player.contains("player.setMediaSource(buildMediaSource(source, 0))"))
        assertTrue("the player is released exactly once, on disposal", Regex("""player\.release\(\)""").findAll(player).count() == 1)
    }

    @Test
    fun shortsPlayer_exposesPlayerWithoutBreakingSingleInstance() {
        val player = source(PLAYER)

        assertTrue(
            "player must expose an onPlayerReady callback",
            player.contains("onPlayerReady: (Player) -> Unit = {}"),
        )
        assertTrue(
            "the player is still released exactly once, on disposal",
            Regex("""player\.release\(\)""").findAll(player).count() == 1,
        )
    }

    @Test
    fun shortsEmptyState_andLoadMoreError_haveRetryAffordances() {
        val screen = source(SCREEN)

        assertTrue("success branch must exist", screen.contains("is UiState.Success ->"))
        assertTrue("empty success must be detected", screen.contains("data.isEmpty()"))
        assertTrue("empty state must have its own string", screen.contains("R.string.shorts_empty"))
        assertTrue("loadMore failure must be surfaced", screen.contains("loadMoreError"))
        assertTrue("loadMore error uses the existing retry string", screen.contains("stringResource(R.string.error_load_more)"))
        assertTrue("Ukrainian empty string", source(VALUES).contains("name=\"shorts_empty\""))
        assertTrue("English empty string", source(VALUES_EN).contains("name=\"shorts_empty\""))
    }

    private fun source(relativePath: String): String = File(root, relativePath).readText()

    private companion object {
        const val SCREEN = "app/src/main/java/com/theioihub/ftuber/ui/shorts/ShortsScreen.kt"
        const val PLAYER = "player/src/main/java/com/theioihub/ftuber/player/ShortsPlayer.kt"
        const val VALUES = "app/src/main/res/values/strings.xml"
        const val VALUES_EN = "app/src/main/res/values-en/strings.xml"
    }
}
