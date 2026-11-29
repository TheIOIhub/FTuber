package com.theioihub.ftuber.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Sheet presentation state belongs here, not in `PlayerSettingsSheet`: that
 * file must stay free of its own `remember` state so per-video settings remain
 * hoisted in [VideoPlayer].
 */
@Composable
@Suppress("FunctionName")
internal fun AnimatedSheetContent(content: @Composable () -> Unit) {
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    AnimatedVisibility(
        visible = entered,
        enter = fadeIn(animationSpec = tween(MotionSpec.SHEET_ENTER_MS)),
        exit = fadeOut(animationSpec = tween(MotionSpec.SHEET_ENTER_MS)),
    ) {
        content()
    }
}

/** Animated drag handle reused by the player's settings, audio and quality sheets. */
@Composable
@Suppress("FunctionName")
internal fun PlayerSheetDragHandle() {
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val width by
        animateDpAsState(
            targetValue = if (entered) 32.dp else 0.dp,
            animationSpec = tween(MotionSpec.SHEET_ENTER_MS, easing = FastOutSlowInEasing),
            label = "sheet_drag_handle",
        )
    Box(
        modifier =
            Modifier
                .width(width)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.35f)),
    )
}
