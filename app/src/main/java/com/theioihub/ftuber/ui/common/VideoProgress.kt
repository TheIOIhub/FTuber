@file:Suppress("FunctionName")

package com.theioihub.ftuber.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.theioihub.ftuber.R
import com.theioihub.ftuber.ui.theme.FTuberGreen

/**
 * Thin bottom bar for a saved playback position. [videoId] identifies the item
 * for callers; the bar itself only needs the two durations and renders no text.
 */
@Composable
internal fun VideoProgress(
    videoId: String,
    positionMs: Long,
    durationMillis: Long,
    modifier: Modifier = Modifier,
) {
    val targetFraction =
        if (durationMillis > 0L) {
            (positionMs.toFloat() / durationMillis.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
    val fraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 450),
        label = "video-progress",
    )
    val description = stringResource(R.string.video_progress)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(FTuberGreen.copy(alpha = 0.28f))
                .semantics { contentDescription = description },
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth(fraction)
                    .height(3.dp)
                    .background(FTuberGreen),
        )
    }
}
