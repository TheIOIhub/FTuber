package com.theioihub.ftuber.player

import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Behavior tests for the three player-sheet switches that used to be inert.
 * Production code exposes the smallest possible sink/target so the binding can
 * be exercised on the JVM without a real Media3 player or a Compose host.
 */
@Suppress("DEPRECATION") // the context-free Media3 Builder is intentional in these JVM tests
class PlayerSettingsBindingTest {
    private class FakeRepeatSink : RepeatModeSink {
        override var repeatMode: Int = Player.REPEAT_MODE_OFF
    }

    private class FakeTrackSelectionTarget : TrackSelectionTarget {
        override var parameters: TrackSelectionParameters = TrackSelectionParameters.Builder().build()
    }

    @Test
    fun repeatToggle_appliesExoPlayerRepeatMode() {
        val sink = FakeRepeatSink()
        var videoSettings = PlayerVideoSettings()

        applyRepeatMode(sink, videoSettings.repeat)
        assertEquals(Player.REPEAT_MODE_OFF, sink.repeatMode)

        // The sheet calls toggleRepeat() and the player must rebind immediately.
        videoSettings = videoSettings.toggleRepeat()
        applyRepeatMode(sink, videoSettings.repeat)
        assertEquals(Player.REPEAT_MODE_ONE, sink.repeatMode)

        videoSettings = videoSettings.toggleRepeat()
        applyRepeatMode(sink, videoSettings.repeat)
        assertEquals(Player.REPEAT_MODE_OFF, sink.repeatMode)
    }

    @Test
    fun disabledGestureToggle_suppressesPersistedSide() {
        // Settings still name physical sides; the per-video switch must win.
        val persistedBrightness = GestureSide.LEFT
        val persistedVolume = GestureSide.RIGHT

        val bothOn =
            PlayerGestures.effectiveGestureSides(true, true, persistedBrightness, persistedVolume)
        assertEquals(persistedBrightness to persistedVolume, bothOn)

        val brightnessOff =
            PlayerGestures.effectiveGestureSides(false, true, persistedBrightness, persistedVolume)
        assertEquals(GestureSide.OFF to GestureSide.RIGHT, brightnessOff)
        assertFalse(PlayerGestures.isOnSide(100f, 1_000f, brightnessOff.first))
        assertEquals(
            0.4f,
            PlayerGestures.brightnessValue(brightnessOff.first, 0.4f, -200f, 400f),
            0.0001f,
        )

        val volumeOff =
            PlayerGestures.effectiveGestureSides(true, false, persistedBrightness, persistedVolume)
        assertEquals(GestureSide.LEFT to GestureSide.OFF, volumeOff)
        assertFalse(PlayerGestures.isOnSide(900f, 1_000f, volumeOff.second))

        val bothOff =
            PlayerGestures.effectiveGestureSides(false, false, persistedBrightness, persistedVolume)
        assertEquals(GestureSide.OFF to GestureSide.OFF, bothOff)
    }

    @Test
    fun qualitySwitch_preservesPositionAndPlayingStateOnTheSamePlayer() {
        // A quality change swaps the media source on the existing ExoPlayer.
        val switch =
            resumeForNewSource(
                currentPositionMs = 42_000L,
                hasPrepared = true,
                wasPlaying = true,
                startPositionMs = 5_000L,
            )
        assertEquals(42_000L, switch.positionMs)
        assertTrue(switch.shouldPlay)

        // A paused player stays paused, and the stored position is still ignored.
        val paused =
            resumeForNewSource(
                currentPositionMs = 42_000L,
                hasPrepared = true,
                wasPlaying = false,
                startPositionMs = 5_000L,
            )
        assertEquals(42_000L, paused.positionMs)
        assertFalse(paused.shouldPlay)

        // The very first source still starts from the persisted position.
        val first =
            resumeForNewSource(
                currentPositionMs = 0L,
                hasPrepared = false,
                wasPlaying = false,
                startPositionMs = 5_000L,
            )
        assertEquals(5_000L, first.positionMs)
        assertTrue(first.shouldPlay)
    }

    @Test
    fun fullscreenGesture_canNeverMinimize() {
        for (downwardDragPx in listOf(0f, 30f, 200f, 2_000f)) {
            assertFalse(
                PlayerGestures.shouldMinimizeDrag(
                    fullscreen = true,
                    startedInEdge = false,
                    downwardDragPx = downwardDragPx,
                    thresholdPx = 120f,
                ),
            )
        }
        // Non-fullscreen keeps the existing contract: a real downward drag away
        // from system edges may minimize.
        assertTrue(
            PlayerGestures.shouldMinimizeDrag(
                fullscreen = false,
                startedInEdge = false,
                downwardDragPx = 200f,
                thresholdPx = 120f,
            ),
        )
        assertFalse(
            PlayerGestures.shouldMinimizeDrag(
                fullscreen = false,
                startedInEdge = true,
                downwardDragPx = 200f,
                thresholdPx = 120f,
            ),
        )
    }

    @Test
    fun portraitFullscreen_bothSideLayoutsDriveTheRightGesture() {
        listOf(
            GestureSide.LEFT to GestureSide.RIGHT,
            GestureSide.RIGHT to GestureSide.LEFT,
        ).forEach { (persistedBrightness, persistedVolume) ->
            val sides =
                PlayerGestures.effectiveGestureSides(true, true, persistedBrightness, persistedVolume)
            assertEquals(persistedBrightness to persistedVolume, sides)
            assertTrue(PlayerGestures.isOnSide(100f, 720f, sides.first) == (persistedBrightness == GestureSide.LEFT))
            assertTrue(PlayerGestures.isOnSide(620f, 720f, sides.second) == (persistedVolume == GestureSide.RIGHT))
            // System edges stay unconsumed for either layout.
            assertFalse(PlayerGestures.shouldConsumeGesture(12f, 600f, 720f, 1456f))
            assertFalse(PlayerGestures.shouldConsumeGesture(708f, 600f, 720f, 1456f))
        }
    }

    @Test
    fun qualityCapUpgrade_replacesStaleMedia3Cap() {
        val target = FakeTrackSelectionTarget()
        val newBuilder = { TrackSelectionParameters.Builder() }

        applyTrackCap(target, newBuilder, 360)
        assertEquals(360, target.parameters.maxVideoHeight)

        // The parser now selects the single 1080p adaptive rung. The selector
        // must follow the new cap instead of filtering that rung out at 360.
        applyTrackCap(target, newBuilder, 1080)
        assertEquals(1080, target.parameters.maxVideoHeight)

        applyTrackCap(target, newBuilder, null)
        assertEquals(Int.MAX_VALUE, target.parameters.maxVideoHeight)
    }
}
