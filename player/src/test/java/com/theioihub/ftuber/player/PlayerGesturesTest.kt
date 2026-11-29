package com.theioihub.ftuber.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PlayerGesturesTest {
    @Test
    fun edgeSwipe_isNotConsumed_andNeverMinimizes() {
        assertTrue(PlayerGestures.isEdgeStart(12f, 600f, 1080f, 1920f))
        assertFalse(PlayerGestures.isEdgeStart(540f, 600f, 1080f, 1920f))

        val minimizeCalls = mutableListOf<Boolean>()
        val onMinimize: () -> Unit = { minimizeCalls.add(true) }

        fun dispatchGesture(
            fullscreen: Boolean,
            edge: Boolean,
        ) {
            if (PlayerGestures.shouldMinimize(fullscreen, edge)) onMinimize()
        }

        dispatchGesture(fullscreen = true, edge = true)
        dispatchGesture(fullscreen = true, edge = false)
        dispatchGesture(fullscreen = false, edge = true)
        assertTrue("System edges and fullscreen must never minimize", minimizeCalls.isEmpty())

        dispatchGesture(fullscreen = false, edge = false)
        assertEquals(1, minimizeCalls.size)
    }

    @Test
    fun shouldConsumeGesture_edgeStartsAreNotConsumed_centerIsConsumed() {
        assertFalse(PlayerGestures.shouldConsumeGesture(12f, 600f, 1080f, 1920f))
        assertFalse(PlayerGestures.shouldConsumeGesture(1068f, 600f, 1080f, 1920f))
        assertFalse(PlayerGestures.shouldConsumeGesture(540f, 12f, 1080f, 1920f))
        assertFalse(PlayerGestures.shouldConsumeGesture(540f, 1908f, 1080f, 1920f))
        assertTrue(PlayerGestures.shouldConsumeGesture(540f, 600f, 1080f, 1920f))
        assertTrue(PlayerGestures.shouldConsumeGesture(100f, 600f, 1080f, 1920f, 48f))
    }

    @Test
    fun shouldConsumeChange_skipsDownUpAndEdgeStarts() {
        assertTrue(
            PlayerGestures.shouldConsumeChange(
                isDown = false,
                isUp = false,
                startedInEdge = false,
            ),
        )
        assertFalse(
            PlayerGestures.shouldConsumeChange(
                isDown = true,
                isUp = false,
                startedInEdge = false,
            ),
        )
        assertFalse(
            PlayerGestures.shouldConsumeChange(
                isDown = false,
                isUp = true,
                startedInEdge = false,
            ),
        )
        assertFalse(
            PlayerGestures.shouldConsumeChange(
                isDown = false,
                isUp = false,
                startedInEdge = true,
            ),
        )
    }

    @Test
    fun seekTarget_leftThirdGoesBack_rightThirdGoesForward() {
        assertEquals(5_000L, PlayerGestures.seekTarget(100f, 1_200f, 15_000L, 60_000L))
        assertEquals(15_000L, PlayerGestures.seekTarget(600f, 1_200f, 15_000L, 60_000L))
        assertEquals(25_000L, PlayerGestures.seekTarget(1_100f, 1_200f, 15_000L, 60_000L))
        assertEquals(0L, PlayerGestures.seekTarget(100f, 1_200f, 5_000L, 60_000L))
        assertEquals(60_000L, PlayerGestures.seekTarget(1_100f, 1_200f, 55_000L, 60_000L))
    }

    @Test
    fun brightnessValue_isClamped() {
        assertEquals(0.05f, PlayerGestures.brightnessValue(0.1f, 1_000f, 400f), 0.0001f)
        assertEquals(1f, PlayerGestures.brightnessValue(0.9f, -1_000f, 400f), 0.0001f)
        assertEquals(1f, PlayerGestures.brightnessValue(0.5f, -200f, 400f), 0.0001f)
        assertEquals(0.5f, PlayerGestures.brightnessValue(0.5f, 0f, 400f), 0.0001f)
    }

    @Test
    fun volumeDelta_respectsMax() {
        assertEquals(50f, PlayerGestures.volumeDelta(-200f, 400f, 100f), 0.0001f)
        assertEquals(-50f, PlayerGestures.volumeDelta(200f, 400f, 100f), 0.0001f)
        assertEquals(100f, PlayerGestures.volumeDelta(-1_000f, 400f, 100f), 0.0001f)
        assertEquals(-100f, PlayerGestures.volumeDelta(1_000f, 400f, 100f), 0.0001f)
        assertEquals(0f, PlayerGestures.volumeDelta(-200f, 0f, 100f), 0.0001f)
    }

    @Test
    fun gestureSides_mapBothConfigurations() {
        assertEquals(
            GestureSide.LEFT to GestureSide.RIGHT,
            PlayerGestures.mapGestureSides(GestureSide.LEFT, GestureSide.RIGHT),
        )
        assertEquals(
            GestureSide.RIGHT to GestureSide.LEFT,
            PlayerGestures.mapGestureSides(GestureSide.RIGHT, GestureSide.LEFT),
        )
        assertEquals(
            GestureSide.OFF to GestureSide.RIGHT,
            PlayerGestures.mapGestureSides(GestureSide.OFF, GestureSide.RIGHT),
        )
        assertEquals(
            GestureSide.LEFT to GestureSide.OFF,
            PlayerGestures.mapGestureSides(GestureSide.LEFT, GestureSide.OFF),
        )
        assertEquals(
            GestureSide.OFF to GestureSide.OFF,
            PlayerGestures.mapGestureSides(GestureSide.OFF, GestureSide.OFF),
        )
        // Only one gesture can own a physical side: brightness wins, volume is disabled.
        assertEquals(
            GestureSide.LEFT to GestureSide.OFF,
            PlayerGestures.mapGestureSides(GestureSide.LEFT, GestureSide.LEFT),
        )
        assertEquals(
            GestureSide.RIGHT to GestureSide.OFF,
            PlayerGestures.mapGestureSides(GestureSide.RIGHT, GestureSide.RIGHT),
        )

        assertTrue(PlayerGestures.isOnSide(100f, 1_000f, GestureSide.LEFT))
        assertFalse(PlayerGestures.isOnSide(100f, 1_000f, GestureSide.RIGHT))
        assertTrue(PlayerGestures.isOnSide(900f, 1_000f, GestureSide.RIGHT))
        assertFalse(PlayerGestures.isOnSide(500f, 1_000f, GestureSide.OFF))

        val overlay = source("player/src/main/java/com/theioihub/ftuber/player/PlayerGestureOverlay.kt")
        val player = source("player/src/main/java/com/theioihub/ftuber/player/VideoPlayer.kt")
        assertTrue("overlay must accept mapped gesture sides", "gestureSides: Pair<GestureSide, GestureSide>" in overlay)
        assertTrue("overlay must report pinch screen modes", "onScreenMode" in overlay)
        assertTrue("overlay must use the gated pinch helper", "slop.pinchFrame(" in overlay)
        assertTrue("player must pass gesture sides to the overlay", "gestureSides = gestureSides" in player)
        assertTrue("player must apply the pinch screen mode", "RESIZE_MODE_" in player)
    }

    @Test
    fun pinchScaleToScreenMode_thresholds() {
        assertEquals(ScreenMode.FILL, PlayerGestures.pinchScaleToScreenMode(200f, 200f))
        assertEquals(ScreenMode.FILL, PlayerGestures.pinchScaleToScreenMode(200f, 228f))
        assertEquals(ScreenMode.ZOOM, PlayerGestures.pinchScaleToScreenMode(200f, 230f))
        assertEquals(ScreenMode.ZOOM, PlayerGestures.pinchScaleToScreenMode(200f, 400f))
        assertEquals(ScreenMode.FILL, PlayerGestures.pinchScaleToScreenMode(200f, 172f))
        assertEquals(ScreenMode.FIT, PlayerGestures.pinchScaleToScreenMode(200f, 170f))
        assertEquals(ScreenMode.FIT, PlayerGestures.pinchScaleToScreenMode(200f, 100f))
        // Degenerate distances are neutral: never divide by zero.
        assertEquals(ScreenMode.FILL, PlayerGestures.pinchScaleToScreenMode(0f, 200f))
        assertEquals(ScreenMode.FILL, PlayerGestures.pinchScaleToScreenMode(200f, 0f))
    }

    @Test
    fun shouldMinimize_neverInFullscreen() {
        assertFalse(PlayerGestures.shouldMinimize(fullscreen = true, edge = false))
        assertFalse(PlayerGestures.shouldMinimize(fullscreen = true, edge = true))
        assertFalse(PlayerGestures.shouldMinimize(fullscreen = false, edge = true))
        assertTrue(PlayerGestures.shouldMinimize(fullscreen = false, edge = false))
    }

    @Test
    fun brightnessGesture_offDoesNotChangeValue() {
        assertEquals(
            0.4f,
            PlayerGestures.brightnessValue(GestureSide.OFF, 0.4f, -200f, 400f),
            0.0001f,
        )
        assertEquals(
            0.9f,
            PlayerGestures.brightnessValue(GestureSide.LEFT, 0.4f, -200f, 400f),
            0.0001f,
        )
        val overlay = source("player/src/main/java/com/theioihub/ftuber/player/PlayerGestureOverlay.kt")
        assertTrue("overlay must use the side-aware brightness helper", "side = brightnessSide" in overlay)
    }

    @Test
    fun pinchFrame_noMovementDoesNotChangeScreenMode() {
        val slop = GestureSlopState(touchSlopPx = 8f)
        // First two-finger frame only records the starting distance.
        assertNull(slop.pinchFrame(200f))
        assertFalse(slop.pinchPassed)
        // Repeated contact without movement must not publish a mode / indicator.
        assertNull(slop.pinchFrame(200f))
        assertNull(slop.pinchFrame(200.5f))
        assertFalse(slop.pinchPassed)
        // Once slop is passed the exact ±15 % thresholds still apply.
        assertEquals(ScreenMode.ZOOM, slop.pinchFrame(230f))
        assertTrue(slop.pinchPassed)
        val shrinking = GestureSlopState(touchSlopPx = 8f)
        assertNull(shrinking.pinchFrame(200f))
        assertEquals(ScreenMode.FIT, shrinking.pinchFrame(170f))

        val overlay = source("player/src/main/java/com/theioihub/ftuber/player/PlayerGestureOverlay.kt")
        assertTrue("overlay must publish only gated pinch frames", "slop.pinchFrame(" in overlay)
        assertTrue("overlay must gate consumption on slop", "slop.pinchPassed" in overlay)
    }

    @Test
    fun pinchEnd_resetsDragSlopForRemainingFinger() {
        val slop = GestureSlopState(touchSlopPx = 8f)
        assertNull(slop.pinchFrame(200f))
        assertEquals(ScreenMode.ZOOM, slop.pinchFrame(260f))
        slop.markDragPassed()
        assertTrue(slop.dragPassed)

        slop.endPinch()
        assertFalse("remaining finger must re-enter drag slop", slop.dragPassed)
        assertFalse(slop.pinchPassed)
        assertNull("a new two-finger contact starts from neutral", slop.pinchFrame(200f))

        val overlay = source("player/src/main/java/com/theioihub/ftuber/player/PlayerGestureOverlay.kt")
        assertTrue("pinch end must reset slop state", "slop.endPinch()" in overlay)
        assertTrue("pinch end must clear accumulated drag", "accumulated = Offset.Zero" in overlay)
    }

    private fun source(relativePath: String): String {
        val root = System.getProperty("ftuber.root") ?: "."
        return File(root, relativePath).readText()
    }
}
