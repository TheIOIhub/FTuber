package com.theioihub.ftuber.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
