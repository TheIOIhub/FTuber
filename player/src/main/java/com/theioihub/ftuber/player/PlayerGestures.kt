package com.theioihub.ftuber.player

import kotlin.math.abs

/** Physical side a vertical gesture is bound to; [OFF] disables that gesture. */
enum class GestureSide {
    LEFT,
    RIGHT,
    OFF,
}

/** Resize mode produced by a pinch: shrink to fit, neutral fill, spread to zoom. */
enum class ScreenMode {
    FIT,
    FILL,
    ZOOM,
}

/**
 * Per-gesture slop state shared by the pinch and single-pointer branches of the
 * overlay. A pinch publishes nothing until the fingers actually move beyond
 * [touchSlopPx]; a two-finger contact with no movement therefore never writes a
 * screen mode or shows an indicator. [endPinch] also drops the single-pointer
 * slop, so the finger that remains after a pinch cannot resume a brightness /
 * volume drag without re-entering slop.
 */
class GestureSlopState(private val touchSlopPx: Float) {
    private var pinchStart = 0f

    var pinchPassed: Boolean = false
        private set

    var dragPassed: Boolean = false
        private set

    /** Returns the mode to publish for this frame, or null before pinch slop. */
    fun pinchFrame(currentDistance: Float): ScreenMode? {
        if (pinchStart <= 0f) {
            pinchStart = currentDistance
            return null
        }
        if (!pinchPassed && abs(currentDistance - pinchStart) < touchSlopPx) return null
        pinchPassed = true
        return PlayerGestures.pinchScaleToScreenMode(pinchStart, currentDistance)
    }

    fun markDragPassed() {
        dragPassed = true
    }

    fun endPinch() {
        pinchStart = 0f
        pinchPassed = false
        dragPassed = false
    }
}

/**
 * Pure, Android-free gesture math for the player. The caller converts dp to the
 * coordinate space of the touched view before passing [edgeDp]; the default 48f
 * therefore describes a 48 dp edge on a 1x density screen.
 */
object PlayerGestures {
    private const val MIN_BRIGHTNESS = 0.05f
    private const val MAX_BRIGHTNESS = 1f
    private const val DEFAULT_EDGE = 48f
    private const val PINCH_FIT_FACTOR = 0.85f
    private const val PINCH_ZOOM_FACTOR = 1.15f

    /**
     * Resolves the two configured gesture sides into `(brightnessSide, volumeSide)`.
     * Both gestures cannot own the same physical side: brightness keeps it and
     * volume is disabled ([GestureSide.OFF]). [GestureSide.OFF] inputs pass through.
     */
    fun mapGestureSides(
        brightness: GestureSide,
        volume: GestureSide,
    ): Pair<GestureSide, GestureSide> =
        if (brightness != GestureSide.OFF && brightness == volume) {
            brightness to GestureSide.OFF
        } else {
            brightness to volume
        }

    /** Parses a persisted side name, falling back when the value is unknown or absent. */
    fun gestureSide(
        value: String,
        fallback: GestureSide,
    ): GestureSide = GestureSide.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: fallback

    /**
     * Sides actually used by the overlay. The player sheet's per-video switches
     * take precedence over the persisted side choice: an OFF switch disables its
     * gesture even when Settings still names LEFT/RIGHT. Conflicts are resolved
     * exactly as in [mapGestureSides] after the switches are applied.
     */
    fun effectiveGestureSides(
        brightnessEnabled: Boolean,
        volumeEnabled: Boolean,
        brightnessSide: GestureSide,
        volumeSide: GestureSide,
    ): Pair<GestureSide, GestureSide> =
        mapGestureSides(
            if (brightnessEnabled) brightnessSide else GestureSide.OFF,
            if (volumeEnabled) volumeSide else GestureSide.OFF,
        )

    /** True when [x] lies on the requested half of a view of [width]. */
    fun isOnSide(
        x: Float,
        width: Float,
        side: GestureSide,
    ): Boolean {
        if (width <= 0f || side == GestureSide.OFF) return false
        return if (x < width / 2f) side == GestureSide.LEFT else side == GestureSide.RIGHT
    }

    /**
     * Pinch resize with a ±15 % dead zone: spreading by at least 15 % zooms,
     * pinching by at least 15 % fits, anything in between (and degenerate
     * distances) stays neutral [ScreenMode.FILL].
     */
    fun pinchScaleToScreenMode(
        startDistance: Float,
        currentDistance: Float,
    ): ScreenMode {
        if (startDistance <= 0f || currentDistance <= 0f) return ScreenMode.FILL
        return when {
            currentDistance >= startDistance * PINCH_ZOOM_FACTOR -> ScreenMode.ZOOM
            currentDistance <= startDistance * PINCH_FIT_FACTOR -> ScreenMode.FIT
            else -> ScreenMode.FILL
        }
    }

    /** True when the gesture began in a system edge, which must stay unconsumed. */
    fun isEdgeStart(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        edgeDp: Float = DEFAULT_EDGE,
    ): Boolean {
        if (width <= 0f || height <= 0f) return false
        val edge = edgeDp.coerceAtLeast(0f)
        return x <= edge || x >= width - edge || y <= edge || y >= height - edge
    }

    /**
     * True when pointer events may be consumed: a gesture that starts in a system
     * edge must be left untouched so the OS can handle it. Production callers use
     * this before consuming any pointer change.
     */
    fun shouldConsumeGesture(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        edgeDp: Float = DEFAULT_EDGE,
    ): Boolean = !isEdgeStart(x, y, width, height, edgeDp)

    /**
     * True only for a post-slop move of a gesture allowed to consume events.
     * Down/up changes stay visible to sibling detectors (tap/double-tap), and
     * edge-start changes stay visible to the OS. Touch slop is applied by the
     * caller before this predicate is used.
     */
    fun shouldConsumeChange(
        isDown: Boolean,
        isUp: Boolean,
        startedInEdge: Boolean,
    ): Boolean = !startedInEdge && !isDown && !isUp

    /**
     * Minimizing is allowed only for a normal (non-fullscreen) gesture that did
     * not start in a system edge. Fullscreen never minimizes, for any edge value.
     */
    fun shouldMinimize(
        fullscreen: Boolean,
        edge: Boolean,
    ): Boolean = !fullscreen && !edge

    /**
     * Complete minimize decision for a vertical drag. Fullscreen — portrait or
     * landscape — can never minimize, regardless of drag distance or edge.
     */
    fun shouldMinimizeDrag(
        fullscreen: Boolean,
        startedInEdge: Boolean,
        downwardDragPx: Float,
        thresholdPx: Float,
    ): Boolean =
        !fullscreen &&
            !startedInEdge &&
            downwardDragPx > thresholdPx &&
            shouldMinimize(fullscreen, startedInEdge)

    /** Double-tap seek: left third rewinds, right third advances, middle is a no-op. */
    fun seekTarget(
        tapX: Float,
        width: Float,
        currentMs: Long,
        durationMs: Long,
        stepMs: Long = 10_000L,
    ): Long {
        if (width <= 0f) return currentMs.coerceAtLeast(0L)
        val target =
            when {
                tapX < width / 3f -> currentMs - stepMs
                tapX > width * 2f / 3f -> currentMs + stepMs
                else -> currentMs
            }
        val upperBound = if (durationMs > 0L) durationMs else Long.MAX_VALUE
        return target.coerceIn(0L, upperBound)
    }

    /** Drag up brightens, drag down dims; the result is always within 0.05–1. */
    fun brightnessValue(
        current: Float,
        deltaY: Float,
        height: Float,
    ): Float {
        if (height <= 0f) return current.coerceIn(MIN_BRIGHTNESS, MAX_BRIGHTNESS)
        return (current - deltaY / height).coerceIn(MIN_BRIGHTNESS, MAX_BRIGHTNESS)
    }

    /** Side-aware brightness: [GestureSide.OFF] leaves the current value untouched. */
    fun brightnessValue(
        side: GestureSide,
        current: Float,
        deltaY: Float,
        height: Float,
    ): Float = if (side == GestureSide.OFF) current.coerceIn(MIN_BRIGHTNESS, MAX_BRIGHTNESS) else brightnessValue(current, deltaY, height)

    /**
     * Drag up returns a positive volume change (down negative), never larger in
     * magnitude than [max]. The caller adds it to the current volume.
     */
    fun volumeDelta(
        deltaY: Float,
        height: Float,
        max: Float,
    ): Float {
        if (height <= 0f || max <= 0f) return 0f
        return (-deltaY / height * max).coerceIn(-max, max)
    }
}
