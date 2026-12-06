package com.theioihub.ftuber.ui.home

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Structure pins for home-screen animation/optimization changes (no Compose UI tests in project). */
class HomeScreenAnimationStructureTest {
    private val root = File(System.getProperty("ftuber.root") ?: ".")

    @Test
    fun homeScreen_usesLifecycleAwareCollection() {
        val home = source("app/src/main/java/com/theioihub/ftuber/ui/home/HomeScreen.kt")
        assertTrue(
            "state flows should be collected lifecycle-aware",
            "collectAsStateWithLifecycle()" in home,
        )
    }

    @Test
    fun homeScreen_animatesStateTransitionsAndRefreshIndicator() {
        val home = source("app/src/main/java/com/theioihub/ftuber/ui/home/HomeScreen.kt")
        assertTrue("screen state should animate", "AnimatedContent(" in home || "Crossfade(" in home)
        assertTrue("refresh indicator should animate visibility", "AnimatedVisibility(" in home)
    }

    @Test
    fun homeFeed_usesLazyItemAnimationsAndContentType() {
        val home = source("app/src/main/java/com/theioihub/ftuber/ui/home/HomeScreen.kt")
        assertTrue("feed items should animate", "animateItem(" in home)
        assertTrue("feed items should declare contentType", "contentType =" in home)
    }

    @Test
    fun images_useCrossfade() {
        val home = source("app/src/main/java/com/theioihub/ftuber/ui/home/HomeScreen.kt")
        val card = source("app/src/main/java/com/theioihub/ftuber/ui/home/VideoCard.kt")
        assertTrue("video card thumbnail should crossfade", "crossfade(" in card)
        assertTrue("shorts shelf thumbnail should crossfade", "crossfade(" in home)
    }

    @Test
    fun skeleton_hasShimmerAnimation() {
        val card = source("app/src/main/java/com/theioihub/ftuber/ui/home/VideoCard.kt")
        assertTrue(
            "skeleton should use shimmer/infinite transition",
            "rememberInfiniteTransition(" in card || "shimmer(" in card.lowercase() || "shimmer" in card,
        )
    }

    @Test
    fun videoProgress_animatesFraction() {
        val progress = source("app/src/main/java/com/theioihub/ftuber/ui/common/VideoProgress.kt")
        assertTrue("progress width should animate", "animateFloatAsState(" in progress)
    }

    private fun source(relativePath: String): String = File(root, relativePath).readText()
}
