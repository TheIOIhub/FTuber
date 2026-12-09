@file:Suppress("FunctionName")

package com.theioihub.ftuber.ui.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.theioihub.ftuber.R
import com.theioihub.ftuber.domain.model.Video
import com.theioihub.ftuber.domain.util.Formatters
import com.theioihub.ftuber.ui.common.VideoProgress
import com.theioihub.ftuber.ui.theme.FTuberSurfaceMuted

@Composable
internal fun VideoCard(
    video: Video,
    onClick: () -> Unit,
    positionMs: Long? = null,
    showThumbnail: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val thumbnailRequest =
        remember(video.thumbnailUrl) {
            ImageRequest.Builder(context)
                .data(video.thumbnailUrl)
                .crossfade(250)
                .build()
        }
    val avatarRequest =
        remember(video.channelAvatarUrl) {
            ImageRequest.Builder(context)
                .data(video.channelAvatarUrl)
                .crossfade(200)
                .build()
        }
    val badge =
        remember(video.isLive, video.durationMillis) {
            when {
                video.isLive -> null
                video.durationMillis > 0L -> Formatters.duration(video.durationMillis)
                else -> null
            }
        }
    val liveBadge = if (video.isLive) stringResource(R.string.badge_live) else null
    val metadata =
        remember(video.channelName, video.viewCountText, video.publishedText) {
            buildList(3) {
                if (video.channelName.isNotBlank()) add(video.channelName)
                add(video.viewCountText.ifBlank { Formatters.views(0) })
                if (video.publishedText.isNotBlank()) add(video.publishedText)
            }.joinToString(" • ")
        }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(bottom = 12.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(FTuberSurfaceMuted),
        ) {
            if (showThumbnail) {
                AsyncImage(
                    model = thumbnailRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (positionMs != null) {
                VideoProgress(
                    videoId = video.id,
                    positionMs = positionMs,
                    durationMillis = video.durationMillis,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
            val badgeText = liveBadge ?: badge
            if (badgeText != null) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color =
                        if (video.isLive) MaterialTheme.colorScheme.error else Color.Black.copy(alpha = 0.78f),
                    modifier =
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp),
                ) {
                    Text(
                        text = badgeText,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            AsyncImage(
                model = avatarRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = metadata,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun VideoSkeleton(modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .shimmer(),
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier =
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .shimmer(),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(18.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .shimmer(),
                )
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth(0.6f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .shimmer(),
                )
            }
        }
    }
}

private fun Modifier.shimmer(): Modifier =
    composed {
        val transition = rememberInfiniteTransition(label = "home-shimmer")
        val offset by
            transition.animateFloat(
                initialValue = -900f,
                targetValue = 1400f,
                animationSpec = infiniteRepeatable(tween(durationMillis = 1100, easing = LinearEasing)),
                label = "home-shimmer-offset",
            )
        val base = MaterialTheme.colorScheme.surfaceVariant
        val highlight = base.copy(alpha = 0.45f)
        background(
            Brush.linearGradient(
                colors = listOf(base, highlight, base),
                start = Offset(offset, 0f),
                end = Offset(offset + 700f, 0f),
            ),
        )
    }
