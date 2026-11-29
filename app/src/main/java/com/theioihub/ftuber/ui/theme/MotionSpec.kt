package com.theioihub.ftuber.ui.theme

/**
 * The four pinned Step 3 motion durations, in milliseconds. Every consumer is
 * a Compose `tween`/`spring`; no animation dependency is added.
 *
 * `:player` cannot depend on `:app` (the arrow points the other way), so it
 * carries a mirror of these values. `MotionSpecTest` checks both sides so the
 * two declarations cannot drift apart.
 */
object MotionSpec {
    const val CONTROL_FADE_MS: Int = 300
    const val SHEET_ENTER_MS: Int = 250
    const val GESTURE_INDICATOR_MS: Int = 600
    const val TAB_TRANSITION_MS: Int = 200
}
