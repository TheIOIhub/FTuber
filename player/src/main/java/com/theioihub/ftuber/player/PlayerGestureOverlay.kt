package com.theioihub.ftuber.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * Transparent touch layer above the [androidx.media3.ui.PlayerView]. System
 * edge gestures are never consumed; fullscreen vertical swipes drive
 * brightness (left half) and volume (right half). Fullscreen never minimizes.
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
    onMinimize: () -> Unit,
    onInteract: () -> Unit,
    modifier: Modifier = Modifier,
    initialBrightness: Float = 0.5f,
    initialVolume: Float = 0.5f,
) {
    val density = LocalDensity.current
    var brightness by remember { mutableFloatStateOf(initialBrightness.coerceIn(0.05f, 1f)) }
    var volume by remember { mutableFloatStateOf(initialVolume.coerceIn(0f, 1f)) }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .pointerInput(isFullscreen) {
                    detectTapGestures(
                        onTap = { onInteract() },
                        onDoubleTap = { offset ->
                            val target =
                                PlayerGestures.seekTarget(
                                    tapX = offset.x,
                                    width = size.width.toFloat(),
                                    currentMs = currentPositionMs(),
                                    durationMs = durationMs(),
                                )
                            onSeek(target)
                            onInteract()
                        },
                    )
                }
                .pointerInput(isFullscreen) {
                    awaitEachGesture {
                        val down =
                            awaitFirstDown(
                                requireUnconsumed = false,
                                pass = PointerEventPass.Initial,
                            )
                        val start = down.position
                        val startedInEdge =
                            !PlayerGestures.shouldConsumeGesture(
                                x = start.x,
                                y = start.y,
                                width = size.width.toFloat(),
                                height = size.height.toFloat(),
                                edgeDp = with(density) { 48.dp.toPx() },
                            )
                        if (startedInEdge) {
                            // Leave the whole gesture untouched: no down, move or up
                            // change is consumed, so the OS keeps its edge gesture.
                            return@awaitEachGesture
                        }

                        var downwardDrag = 0f
                        var minimizeSent = false
                        onInteract()

                        fun applyDrag(dragAmount: Offset) {
                            if (isFullscreen) {
                                if (start.x < size.width / 2f) {
                                    brightness =
                                        PlayerGestures.brightnessValue(
                                            current = brightness,
                                            deltaY = dragAmount.y,
                                            height = size.height.toFloat(),
                                        )
                                    onBrightness(brightness)
                                } else {
                                    val delta =
                                        PlayerGestures.volumeDelta(
                                            deltaY = dragAmount.y,
                                            height = size.height.toFloat(),
                                            max = 1f,
                                        )
                                    volume = (volume + delta).coerceIn(0f, 1f)
                                    onVolume(volume)
                                }
                            } else if (!minimizeSent && dragAmount.y > 0f) {
                                downwardDrag += dragAmount.y
                                val threshold = with(density) { 120.dp.toPx() }
                                if (
                                    downwardDrag > threshold &&
                                    PlayerGestures.shouldMinimize(
                                        fullscreen = isFullscreen,
                                        edge = startedInEdge,
                                    )
                                ) {
                                    minimizeSent = true
                                    onMinimize()
                                }
                            }
                        }

                        fun mayConsume(change: PointerInputChange) =
                            PlayerGestures.shouldConsumeChange(
                                isDown = change.changedToDownIgnoreConsumed(),
                                isUp = change.changedToUpIgnoreConsumed(),
                                startedInEdge = startedInEdge,
                            )

                        // Track slop ourselves: the sibling tap detector may mark
                        // the down as consumed, which makes awaitTouchSlopOrCancellation
                        // cancel before any drag is delivered. Raw deltas keep drags
                        // alive while taps still reach the sibling detector.
                        val touchSlop = with(density) { 8.dp.toPx() }
                        var accumulated = Offset.Zero
                        var passedSlop = false
                        while (true) {
                            val change =
                                awaitPointerEvent(PointerEventPass.Initial)
                                    .changes
                                    .firstOrNull { it.id == down.id }
                                    ?: break
                            if (change.changedToUpIgnoreConsumed()) {
                                onInteract()
                                break
                            }
                            val dragAmount = change.positionChangeIgnoreConsumed()
                            accumulated += dragAmount
                            if (!passedSlop && accumulated.getDistance() < touchSlop) continue
                            if (!passedSlop) {
                                passedSlop = true
                                if (mayConsume(change)) change.consume()
                                applyDrag(accumulated)
                            } else {
                                if (mayConsume(change)) change.consume()
                                applyDrag(dragAmount)
                            }
                        }
                    }
                },
    )
}
