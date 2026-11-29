package com.theioihub.ftuber.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

/** Pins the four Step 3 durations so a "quick tweak" cannot silently change the motion language. */
class MotionSpecTest {
    @Test
    fun motionSpec_valuesArePinned() {
        assertEquals(300, MotionSpec.CONTROL_FADE_MS)
        assertEquals(250, MotionSpec.SHEET_ENTER_MS)
        assertEquals(600, MotionSpec.GESTURE_INDICATOR_MS)
        assertEquals(200, MotionSpec.TAB_TRANSITION_MS)
    }

    @Test
    fun playerMirror_cannotDriftFromAppPin() {
        assertEquals(MotionSpec.CONTROL_FADE_MS, com.theioihub.ftuber.player.MotionSpec.CONTROL_FADE_MS)
        assertEquals(MotionSpec.SHEET_ENTER_MS, com.theioihub.ftuber.player.MotionSpec.SHEET_ENTER_MS)
        assertEquals(
            MotionSpec.GESTURE_INDICATOR_MS,
            com.theioihub.ftuber.player.MotionSpec.GESTURE_INDICATOR_MS,
        )
        assertEquals(MotionSpec.TAB_TRANSITION_MS, com.theioihub.ftuber.player.MotionSpec.TAB_TRANSITION_MS)
    }
}
