package com.theioihub.ftuber

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * JVM-testable pins for the Compose-only wiring of the final-fix wave. Visual
 * behavior is additionally checked on the device (see final-fix-report.md).
 */
class FinalFixStructureTest {
    private val root = File(System.getProperty("ftuber.root") ?: ".")

    @Test
    fun mediaErrors_areForwardedFromBothPlayersToTheirViewModels() {
        val videoPlayer = source("player/src/main/java/com/theioihub/ftuber/player/VideoPlayer.kt")
        val shortsPlayer = source("player/src/main/java/com/theioihub/ftuber/player/ShortsPlayer.kt")
        val watchViewModel = source("app/src/main/java/com/theioihub/ftuber/ui/watch/WatchViewModel.kt")
        val shortsViewModel = source("app/src/main/java/com/theioihub/ftuber/ui/shorts/ShortsViewModel.kt")
        val watchScreen = source("app/src/main/java/com/theioihub/ftuber/ui/watch/WatchScreen.kt")
        val shortsScreen = source("app/src/main/java/com/theioihub/ftuber/ui/shorts/ShortsScreen.kt")

        assertTrue(videoPlayer.contains("onError: (Throwable) -> Unit"))
        assertTrue(videoPlayer.contains("override fun onPlayerError"))
        assertTrue(videoPlayer.contains("currentOnError(error)"))
        assertTrue(shortsPlayer.contains("onError: (Throwable) -> Unit"))
        assertTrue(shortsPlayer.contains("override fun onPlayerError"))
        assertTrue(shortsPlayer.contains("currentOnError(error)"))

        assertTrue(watchViewModel.contains("fun onPlaybackError(error: Throwable)"))
        assertTrue(watchViewModel.contains("fun retryStream()"))
        assertTrue(shortsViewModel.contains("fun onStreamError(videoId: String)"))
        assertTrue(shortsViewModel.contains("fun retryStream(videoId: String)"))
        assertTrue(watchScreen.contains("onError ="))
        assertTrue(shortsScreen.contains("onError ="))
        assertTrue(shortsScreen.contains("viewModel.retryStream("))
    }

    @Test
    fun fullscreen_isOwnedByWatchScreenAndSurvivesQualitySwitches() {
        val screen = source("app/src/main/java/com/theioihub/ftuber/ui/watch/WatchScreen.kt")
        val player = source("player/src/main/java/com/theioihub/ftuber/player/VideoPlayer.kt")

        assertTrue(screen.contains("var isFullscreen by remember { mutableStateOf(false) }"))
        assertTrue(screen.contains("WatchWindowEffect(isFullscreen = isFullscreen, isLandscape = isLandscape)"))
        assertTrue(screen.contains("isFullscreen = isFullscreen,"))
        assertTrue(
            "fullscreen must reset to normal on a portrait route load",
            screen.contains("isFullscreen = isLandscape"),
        )
        assertTrue(player.contains("isFullscreen: Boolean,"))
        assertTrue(player.contains("BackHandler(enabled = isFullscreen)"))
        assertTrue(player.contains("onFullscreenChange(false)"))
        assertFalse("player must not keep its own fullscreen state", player.contains("var isFullscreen by remember"))
        assertFalse("no swipe-to-minimize was added", player.contains("onMinimize = { ->"))
    }

    @Test
    fun homeShelf_usesTheRealDedupedShortsFeed() {
        val screen = source("app/src/main/java/com/theioihub/ftuber/ui/home/HomeScreen.kt")
        val viewModel = source("app/src/main/java/com/theioihub/ftuber/ui/home/HomeViewModel.kt")

        assertTrue(
            screen.contains("val shorts by viewModel.shorts.collectAsStateWithLifecycle()") ||
                screen.contains("val shorts by viewModel.shorts.collectAsState()"),
        )
        assertTrue(
            "home shelf should render the real shorts feed",
            screen.contains("ShortsShelf(shorts = shorts, onShortClick = onShortClick"),
        )
        assertFalse("ordinary Home videos must not masquerade as Shorts", screen.contains("state.data.items.take(6)"))
        assertTrue(
            "home shelf should load shorts through repository",
            viewModel.contains("repo.shorts(null)") || viewModel.contains("repo.shortsRefresh()"),
        )
        assertTrue(viewModel.contains("ShortsMerger.merge("))
    }

    @Test
    fun homeEmptySuccess_hasDedicatedMessageAndRetry() {
        val screen = source("app/src/main/java/com/theioihub/ftuber/ui/home/HomeScreen.kt")
        val uk = source("app/src/main/res/values/strings.xml")
        val en = source("app/src/main/res/values-en/strings.xml")

        assertTrue(screen.contains("state.data.items.isEmpty()"))
        assertTrue(screen.contains("R.string.home_empty"))
        assertTrue(screen.contains("EmptyState(onRetry = viewModel::refresh)"))
        assertTrue(uk.contains("name=\"home_empty\""))
        assertTrue(en.contains("name=\"home_empty\""))
    }

    @Test
    fun playerStrings_resolveToBothUkrainianAndEnglish() {
        val uk = source("player/src/main/res/values/strings.xml")
        val en = source("player/src/main/res/values-en/strings.xml")
        val controls = source("player/src/main/java/com/theioihub/ftuber/player/PlayerControls.kt")
        val formatters = source("domain/src/main/java/com/theioihub/ftuber/domain/util/Formatters.kt")

        val names =
            listOf(
                "player_audio_track",
                "player_audio_video_quality",
                "player_audio_tracks_unavailable",
                "player_quality",
                "player_quality_auto",
                "player_back",
                "player_pip_unavailable",
                "player_rewind",
                "player_forward",
                "player_play",
                "player_live",
                "player_exit_fullscreen",
                "player_fullscreen",
                "player_unknown_track",
                "player_language_codes",
                "player_language_names",
            )
        names.forEach { name ->
            assertTrue("missing uk $name", uk.contains("name=\"$name\""))
            assertTrue("missing en $name", en.contains("name=\"$name\""))
        }
        assertTrue(en.contains("Audio track"))
        assertTrue(en.contains("Audio tracks unavailable"))
        assertTrue(en.contains(">Auto<"))
        assertTrue(en.contains(">English<"))

        assertTrue(controls.contains("stringResource(R.string.player_"))
        assertTrue(controls.contains("stringArrayResource(R.array.player_language_codes)"))
        val cyrillic = Regex("[А-Яа-яІіЇїЄєҐґ]")
        val quoted = Regex("\"[^\"]*\"").findAll(controls).map { it.value }.toList()
        val hardcodedUkrainian = quoted.filter { cyrillic.containsMatchIn(it) }
        assertTrue(
            "only the canonical 'Авто' ladder label may stay a literal: $hardcodedUkrainian",
            hardcodedUkrainian.all { it == "\"Авто\"" },
        )
        assertTrue(formatters.contains("languageNames: Map<String, String>"))
    }

    private fun source(relativePath: String): String = File(root, relativePath).readText()
}
