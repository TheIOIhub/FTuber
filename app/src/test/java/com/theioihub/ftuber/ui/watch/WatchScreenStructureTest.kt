package com.theioihub.ftuber.ui.watch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * JVM-testable structure pins for the Watch related shelf. Compose rendering
 * and thumbnails are additionally verified on the device.
 */
class WatchScreenStructureTest {
    private val root = File(System.getProperty("ftuber.root") ?: ".")

    @Test
    fun relatedShelf_followsDetails_andPlayerStaysPinned() {
        val watch = source("app/src/main/java/com/theioihub/ftuber/ui/watch/WatchScreen.kt")
        val nav = source("app/src/main/java/com/theioihub/ftuber/navigation/AppNavHost.kt")

        // Source order: pinned player -> title/channel/description -> related shelf.
        val player = watch.indexOf("VideoPlayer(")
        val details = watch.indexOf("WatchContent(")
        val related = watch.indexOf("VideoCard(")
        assertTrue("player must exist", player >= 0)
        assertTrue("details content must exist", details >= 0)
        assertTrue("related shelf must exist", related >= 0)
        assertTrue("details must follow the player", details > player)
        assertTrue("related shelf must follow the title/channel/description", related > details)

        // Only the info/list column scrolls; the player Box lives outside it.
        val playerBlock =
            watch
                .substringAfter("Column(modifier = contentModifier) {")
                .substringBefore("// Only the info/list column scrolls")
        assertFalse("the player must not scroll away with the list", "verticalScroll" in playerBlock)
        assertTrue("the info/list column must scroll", Regex("""verticalScroll\(scrollState\)""").containsMatchIn(watch))

        // Reuse the Home card exactly once; no second list at the bottom.
        assertEquals(
            "each related video list must be rendered exactly once",
            1,
            Regex("""VideoCard\(video = """).findAll(watch).count(),
        )
        assertEquals(
            "the related heading must appear exactly once",
            1,
            Regex("""R\.string\.watch_related""").findAll(watch).count(),
        )
        assertTrue("reuse the Home card with its thumbnail", Regex("""VideoCard\(video = """).containsMatchIn(watch))

        // Empty related data renders nothing: no fake placeholder.
        assertTrue("empty related must render nothing", Regex("""related\??\.isNotEmpty\(\)""").containsMatchIn(watch))
        assertFalse("no fake placeholder", Regex("""watch_related_empty|related_empty""").containsMatchIn(watch))

        // Tapping a card opens that video through the existing watch route.
        assertTrue("card tap must open that video", Regex("""onRelatedClick\(\w+\.id\)""").containsMatchIn(watch))
        assertTrue(
            "watch route must navigate on a related tap",
            nav.contains("onRelatedClick = { videoId -> navController.navigate(\"watch/\$videoId\") }"),
        )
    }

    @Test
    fun landscape_forcesFullscreen_andHidesSystemBars() {
        val watch = source("app/src/main/java/com/theioihub/ftuber/ui/watch/WatchScreen.kt")

        assertTrue("orientation must be observed", "LocalConfiguration.current" in watch)
        assertTrue("landscape must be detected", "ORIENTATION_LANDSCAPE" in watch)
        assertTrue("rotation must drive the fullscreen state", Regex("""LaunchedEffect\(isLandscape\)""").containsMatchIn(watch))
        assertTrue("landscape enters fullscreen, portrait leaves it", "isFullscreen = isLandscape" in watch)
        assertTrue(
            "the window effect must re-apply on rotation",
            "WatchWindowEffect(isFullscreen = isFullscreen, isLandscape = isLandscape)" in watch,
        )
        assertTrue(
            "fullscreen must draw edge-to-edge instead of leaving a status-bar gap",
            "WindowCompat.setDecorFitsSystemWindows(window, !isFullscreen)" in watch,
        )
        assertTrue(
            "fullscreen must hide the system bars",
            "controller.hide(WindowInsetsCompat.Type.systemBars())" in watch,
        )
        assertTrue(
            "the player must fill the screen in fullscreen",
            Regex("""if \(isFullscreen\) \{\s*\n\s*Modifier\.fillMaxSize\(\)""").containsMatchIn(watch),
        )
    }

    @Test
    fun rotation_doesNotRecreateThePlayerHost() {
        val manifest = source("app/src/main/AndroidManifest.xml")
        assertTrue(
            "orientation changes must not destroy the activity (and its ExoPlayer)",
            "android:configChanges=\"orientation|screenSize|screenLayout|keyboardHidden|smallestScreenSize\"" in manifest,
        )
        val player = source("player/src/main/java/com/theioihub/ftuber/player/VideoPlayer.kt")
        assertTrue(
            "the player instance must not be keyed by quality or source",
            "remember { createExoPlayer(context.applicationContext) }" in player,
        )
    }

    @Test
    fun errorState_doesNotShowAnEndlessSpinnerInThePlayerBox() {
        val watch = source("app/src/main/java/com/theioihub/ftuber/ui/watch/WatchScreen.kt")
        val playerBox =
            watch
                .substringAfter("val details = (state as? UiState.Success)?.data")
                .substringBefore("// Recommended videos")

        assertTrue("the player box must exist", playerBox.isNotBlank())
        assertTrue(
            "the spinner must only run while loading, not forever on an error",
            "state is UiState.Loading" in playerBox,
        )
    }

    @Test
    fun appliedQuality_isPersistedSoAFailedCapIsNotRestoredOnNextLaunch() {
        val watch = source("app/src/main/java/com/theioihub/ftuber/ui/watch/WatchScreen.kt")
        assertTrue(
            "the applied cap must be persisted whenever it changes, including a stream-error fallback to Авто",
            Regex("""LaunchedEffect\(effectiveMaxHeight[^)]*\)""").containsMatchIn(watch),
        )
    }

    private fun source(relativePath: String): String = File(root, relativePath).readText()
}
