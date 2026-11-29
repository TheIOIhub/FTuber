package com.theioihub.ftuber.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.theioihub.ftuber.ui.theme.MotionSpec

/**
 * Reusable gesture feedback pill for app-level Compose surfaces. Visibility is
 * driven by [visible]; the fade is the pinned [MotionSpec.GESTURE_INDICATOR_MS]
 * duration, with no extra animation library.
 *
 * The player renders its own pill because dependencies point `app -> player`;
 * both use the same pinned duration.
 */
@Composable
@Suppress("FunctionName")
fun GestureIndicator(
    label: String,
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    val alpha by
        animateFloatAsState(
            targetValue = if (visible) 1f else 0f,
            animationSpec = tween(MotionSpec.GESTURE_INDICATOR_MS),
            label = "gesture_indicator",
        )
    if (alpha > 0f) {
        Box(
            modifier =
                modifier
                    .alpha(alpha)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = label, color = Color.White, fontSize = 18.sp)
        }
    }
}
