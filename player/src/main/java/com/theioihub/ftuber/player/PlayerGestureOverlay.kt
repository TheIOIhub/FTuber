package com.theioihub.ftuber.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlinx.coroutines.delay

// Step 5 pins both the visible lifetime and the fade to the same duration.
private val INDICATOR_DURATION_MS = MotionSpec.GESTURE_INDICATOR_MS.toLong()

/** A press is a hold once it survives this delay without a drag or release. */
private const val HOLD_HINT_DELAY_MS = 400L
private const val DOUBLE_TAP_TIMEOUT_MS = 280L

private sealed interface GestureIndicator {
    data class Brightness(val value: Float) : GestureIndicator

    data class Volume(val value: Float) : GestureIndicator

    data class Screen(val mode: ScreenMode) : GestureIndicator
}

private fun ScreenMode.labelRes(): Int =
    when (this) {
        ScreenMode.FIT -> R.string.player_settings_screen_fit
        ScreenMode.FILL -> R.string.player_settings_screen_fill
        ScreenMode.ZOOM -> R.string.player_settings_screen_zoom
    }

/**
 * Transparent touch layer above the [androidx.media3.ui.PlayerView]. System
 * edge gestures are never consumed; fullscreen vertical swipes drive the
 * configured brightness / volume side ([GestureSide.OFF] disables a gesture),
 * and a two-finger pinch reports a [ScreenMode]. Fullscreen never minimizes.
 * Down/up changes stay unconsumed, and every consume happens only after slop.
 */
@Composable
@Suppress("FunctionName")
fun PlayerGestureOverlay(
    isFullscreen: Boolean,
    currentPositionMs: () -> Long,
    durationMs: () -> Long,
    onSeek: (Long) -> Unit,
    onBrightness: (Float) -> Unit,
    onVolume: (Float) -> Unit,
    onScreenMode: (ScreenMode) -> Unit,
    onMinimize: () -> Unit,
    onInteract: () -> Unit,
    modifier: Modifier = Modifier,
    initialBrightness: Float = 0.5f,
    initialVolume: Float = 0.5f,
    gestureSides: Pair<GestureSide, GestureSide> = GestureSide.LEFT to GestureSide.RIGHT,
    showHoldHint: Boolean = true,
    onTap: () -> Unit = onInteract,
) {
    val density = LocalDensity.current
    var brightness by remember { mutableFloatStateOf(initialBrightness.coerceIn(0.05f, 1f)) }
    var volume by remember { mutableFloatStateOf(initialVolume.coerceIn(0f, 1f)) }
    var indicator by remember { mutableStateOf<GestureIndicator?>(null) }
    var indicatorVisible by remember { mutableStateOf(false) }
    var indicatorToken by remember { mutableIntStateOf(0) }
    var pressed by remember { mutableStateOf(false) }
    var holdHintVisible by remember { mutableStateOf(false) }
    val indicatorAlpha by
        animateFloatAsState(
            targetValue = if (indicatorVisible) 1f else 0f,
            animationSpec = tween(MotionSpec.GESTURE_INDICATOR_MS),
            label = "gesture_indicator",
        )

    fun showIndicator(value: GestureIndicator) {
        indicator = value
        indicatorToken += 1
        indicatorVisible = true
    }

    LaunchedEffect(indicatorToken) {
        if (indicatorToken == 0) return@LaunchedEffect
        delay(INDICATOR_DURATION_MS)
        indicatorVisible = false
    }

    // The hint is only a label: it never consumes a pointer event, so edge
    // gestures and the tap/double-tap detector keep their existing behavior.
    LaunchedEffect(pressed, showHoldHint) {
        if (!showHoldHint || !pressed) {
            holdHintVisible = false
            return@LaunchedEffect
        }
        delay(HOLD_HINT_DELAY_MS)
        holdHintVisible = true
    }

    var lastTapAtMs by remember { mutableLongStateOf(0L) }
    var lastTapX by remember { mutableFloatStateOf(0f) }
    var lastTapY by remember { mutableFloatStateOf(0f) }
    var pendingTap by remember { mutableStateOf<Offset?>(null) }

    LaunchedEffect(pendingTap) {
        val tap = pendingTap ?: return@LaunchedEffect
        delay(DOUBLE_TAP_TIMEOUT_MS)
        if (pendingTap == tap) {
            pendingTap = null
            onTap()
        }
    }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .pointerInput(isFullscreen, gestureSides) {
                    awaitEachGesture {
                        val down =
                            awaitFirstDown(
                                requireUnconsumed = false,
                                pass = PointerEventPass.Initial,
                            )
                        val start = down.position
                        pressed = true
                        val edgePx = with(density) { 48.dp.toPx() }
                        val startedInEdge =
                            !PlayerGestures.shouldConsumeGesture(
                                x = start.x,
                                y = start.y,
                                width = size.width.toFloat(),
                                height = size.height.toFloat(),
                                edgeDp = edgePx,
                            )
                        if (startedInEdge) {
                            pressed = false
                            return@awaitEachGesture
                        }

                        val (brightnessSide, volumeSide) = gestureSides
                        val active = mutableMapOf(down.id to down.position)
                        val edgeStarts = mutableSetOf<PointerId>()
                        val touchSlop = with(density) { 8.dp.toPx() }
                        val doubleTapSlop = with(density) { 48.dp.toPx() }
                        val slop = GestureSlopState(touchSlop)
                        var accumulated = Offset.Zero
                        var downwardDrag = 0f
                        var minimizeSent = false
                        var pinchMode: ScreenMode? = null
                        var pinching = false
                        var consumedDrag = false

                        fun mayConsume(change: PointerInputChange) =
                            PlayerGestures.shouldConsumeChange(
                                isDown = change.changedToDownIgnoreConsumed(),
                                isUp = change.changedToUpIgnoreConsumed(),
                                startedInEdge = startedInEdge || change.id in edgeStarts,
                            )

                        // Raw deltas keep drags alive while the sibling tap detector
                        // still receives taps; nothing is consumed before slop.
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            event.changes.forEach { change ->
                                if (change.changedToUpIgnoreConsumed()) {
                                    active.remove(change.id)
                                    edgeStarts.remove(change.id)
                                } else if (change.changedToDownIgnoreConsumed() && change.id !in active) {
                                    active[change.id] = change.position
                                    val edge =
                                        !PlayerGestures.shouldConsumeGesture(
                                            x = change.position.x,
                                            y = change.position.y,
                                            width = size.width.toFloat(),
                                            height = size.height.toFloat(),
                                            edgeDp = edgePx,
                                        )
                                    if (edge) edgeStarts.add(change.id)
                                }
                            }
                            if (down.id !in active) {
                                pressed = false
                                if (!consumedDrag && !pinching && active.isEmpty()) {
                                    val now = System.currentTimeMillis()
                                    val dt = now - lastTapAtMs
                                    val dx = abs(start.x - lastTapX)
                                    val dy = abs(start.y - lastTapY)
                                    if (dt in 0..DOUBLE_TAP_TIMEOUT_MS && dx <= doubleTapSlop && dy <= doubleTapSlop) {
                                        pendingTap = null
                                        lastTapAtMs = 0L
                                        val target =
                                            PlayerGestures.seekTarget(
                                                tapX = start.x,
                                                width = size.width.toFloat(),
                                                currentMs = currentPositionMs(),
                                                durationMs = durationMs(),
                                            )
                                        onSeek(target)
                                        onInteract()
                                    } else {
                                        lastTapAtMs = now
                                        lastTapX = start.x
                                        lastTapY = start.y
                                        pendingTap = start
                                    }
                                } else {
                                    pendingTap = null
                                }
                                break
                            }
                            val live = event.changes.filter { it.id in active }
                            if (live.isEmpty()) continue
                            live.forEach { active[it.id] = it.position }

                            if (isFullscreen && active.size >= 2) {
                                pinching = true
                                val points = active.values.take(2)
                                val distance = (points[0] - points[1]).getDistance()
                                // Nothing is published or consumed until the fingers
                                // have actually moved beyond slop.
                                val pinchAlreadyPassed = slop.pinchPassed
                                slop.pinchFrame(distance)?.let { mode ->
                                    if (mode != pinchMode) {
                                        pinchMode = mode
                                        onScreenMode(mode)
                                        showIndicator(GestureIndicator.Screen(mode))
                                    }
                                }
                                if (slop.pinchPassed) {
                                    live.forEach { change -> if (mayConsume(change)) change.consume() }
                                    consumedDrag = true
                                    if (!pinchAlreadyPassed) onInteract()
                                }
                                continue
                            } else if (pinching && active.size < 2) {
                                // Pinch ended: the remaining finger must re-enter slop
                                // before it can resume a brightness/volume drag.
                                slop.endPinch()
                                pinchMode = null
                                accumulated = Offset.Zero
                                pinching = false
                            }

                            if (active.size != 1) continue
                            val change = live.first()
                            val dragAmount = change.positionChangeIgnoreConsumed()
                            accumulated += dragAmount
                            if (!slop.dragPassed && accumulated.getDistance() < touchSlop) continue
                            val dragJustPassed = !slop.dragPassed
                            val applied = if (slop.dragPassed) dragAmount else accumulated
                            if (mayConsume(change)) change.consume()
                            slop.markDragPassed()
                            consumedDrag = true
                            if (dragJustPassed) onInteract()

                            if (!isFullscreen) {
                                // Fullscreen never reaches this branch: no swipe
                                // direction can minimize the player there.
                                if (!minimizeSent && applied.y > 0f) {
                                    downwardDrag += applied.y
                                    val threshold = with(density) { 120.dp.toPx() }
                                    if (
                                        PlayerGestures.shouldMinimizeDrag(
                                            fullscreen = false,
                                            startedInEdge = startedInEdge,
                                            downwardDragPx = downwardDrag,
                                            thresholdPx = threshold,
                                        )
                                    ) {
                                        minimizeSent = true
                                        onMinimize()
                                    }
                                }
                                continue
                            }

                            val width = size.width.toFloat()
                            when {
                                brightnessSide != GestureSide.OFF &&
                                    PlayerGestures.isOnSide(start.x, width, brightnessSide) -> {
                                    brightness =
                                        PlayerGestures.brightnessValue(
                                            side = brightnessSide,
                                            current = brightness,
                                            deltaY = applied.y,
                                            height = size.height.toFloat(),
                                        )
                                    onBrightness(brightness)
                                    showIndicator(GestureIndicator.Brightness(brightness))
                                }
                                volumeSide != GestureSide.OFF &&
                                    PlayerGestures.isOnSide(start.x, width, volumeSide) -> {
                                    val delta =
                                        PlayerGestures.volumeDelta(
                                            deltaY = applied.y,
                                            height = size.height.toFloat(),
                                            max = 1f,
                                        )
                                    volume = (volume + delta).coerceIn(0f, 1f)
                                    onVolume(volume)
                                    showIndicator(GestureIndicator.Volume(volume))
                                }
                            }
                        }
                    }
                },
    ) {
        if (indicatorAlpha > 0f) {
            val label =
                when (val shown = indicator) {
                    is GestureIndicator.Brightness ->
                        stringResource(R.string.player_indicator_brightness, (shown.value * 100).toInt())

                    is GestureIndicator.Volume ->
                        stringResource(R.string.player_indicator_volume, (shown.value * 100).toInt())

                    is GestureIndicator.Screen -> stringResource(shown.mode.labelRes())
                    null -> ""
                }
            Box(
                modifier =
                    Modifier
                        .align(Alignment.Center)
                        .alpha(indicatorAlpha)
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Text(text = label, color = Color.White, fontSize = 18.sp)
            }
        }
        if (showHoldHint && holdHintVisible) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 48.dp)
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(text = stringResource(R.string.player_hold_hint), color = Color.White, fontSize = 14.sp)
            }
        }
    }
}

