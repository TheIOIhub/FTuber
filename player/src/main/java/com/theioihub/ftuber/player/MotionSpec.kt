package com.theioihub.ftuber.player

/**
 * Player-side mirror of `com.theioihub.ftuber.ui.theme.MotionSpec`.
 *
 * The dependency direction is `app -> player`, so player code cannot import the
 * app's spec. `MotionSpecTest` in `:app` asserts that all four values match.
 */
object MotionSpec {
    const val CONTROL_FADE_MS: Int = 300
    const val SHEET_ENTER_MS: Int = 250
    const val GESTURE_INDICATOR_MS: Int = 600
    const val TAB_TRANSITION_MS: Int = 200
}
