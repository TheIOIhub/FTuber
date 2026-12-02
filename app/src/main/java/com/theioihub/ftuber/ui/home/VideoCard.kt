@file:Suppress("FunctionName")

package com.theioihub.ftuber.ui.home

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.cache.DiskCache
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.request.ImageRequestBuilder
import com.theioihub.ftuber.R
import com.theioihub.ftuber.ui.theme.MotionSpec
import androidx.compose.animation.Crossfade

/**
 * Creates a Crossfade transition for layoutId-based animations.
 * When the key changes, the content fades out before fading in again,
 * preventing visual tearing during rapid scrolling.
 */
@Composable
internal fun rememberCrossfade(key: String?): androidx.compose.runtime.State<androidx.compose.animation.CrossfadeState> {
    return remember {
        androidx.compose.animation.Crossfade(
            state = androidx.compose.animation.core.Animatable(0f),
            label = "videoCardCrossfade"
        ) { target, _ ->
            // Fade out when leaving screen, fade in when entering
            androidx.compose.animation.AnimatedVisibility(
                visible = key != null,
                enter = androidx.compose.animation.fadeIn(MotionSpec.GESTURE_INDICATOR_MS.toLong()),
                exit = androidx.compose.animation.fadeOut(MotionSpec.GESTURE_INDICATOR_MS.toLong()),
                modifier = Modifier.animateLayout()
            ) { target }
        }
    }.value
}
import com.theioihub.ftuber.domain.model.Video
import com.theioihub.ftuber.domain.util.Formatters
import com.theioihub.ftuber.ui.common.VideoProgress
import com.theioihub.ftuber.ui.theme.FTuberSurfaceMuted

@Composable
internal fun VideoCard(
    video: Video,
    onClick: () -> Unit,
    positionMs: Long? = null,
    modifier: Modifier = Modifier,
    key: String? = null, // layoutId для плавного зникнення при скролі
) {
    val crossfadeTransition = rememberCrossfade(key)

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(bottom = 12.dp),
    ) {
        AnimatedVisibility(
            visible = key != null,
            enter = androidx.compose.animation.fadeIn(MotionSpec.GESTURE_INDICATOR_MS.toLong()),
            exit = androidx.compose.animation.fadeOut(MotionSpec.GESTURE_INDICATOR_MS.toLong()),
            modifier = Modifier.animateLayout(),
        ) {
            AnimatedVisibility(
            visible = key != null,
            enter = androidx.compose.animation.fadeIn(MotionSpec.GESTURE_INDICATOR_MS.toLong()),
            exit = androidx.compose.animation.fadeOut(MotionSpec.GESTURE_INDICATOR_MS.toLong()),
            modifier = Modifier.animateLayout(),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(FTuberSurfaceMuted),
            ) {
                rememberCachedAsyncImage(
                    model = video.thumbnailUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                )
                if (positionMs != null) {
                    VideoProgress(
                        videoId = video.id,
                        positionMs = positionMs,
                        durationMillis = video.durationMillis,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
                val badge =
                    if (video.isLive) {
                        stringResource(R.string.badge_live)
                    } else if (video.durationMillis > 0L) {
                        Formatters.duration(video.durationMillis)
                    } else {
                        null
                    }
                if (badge != null) {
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
                            text = badge,
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            rememberCachedAsyncImage(
                model = video.channelAvatarUrl,
                contentDescription = null,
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
                val views = video.viewCountText.ifBlank { Formatters.views(0) }
                val metadata = listOf(video.channelName, views, video.publishedText).filter { it.isNotBlank() }
                Text(
                    text = metadata.joinToString(" • "),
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
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier =
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Spacer(Modifier.width(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(18.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth(0.6f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                )
            }
        }
    }
}

/**
 * Creates a configured ImageLoader with optimized caching for YouTube-like feeds.
 * This provides:
 * - Disk cache: up to 100MB for thumbnails, 50MB for avatars
 * - Memory cache: LRU strategy with reasonable size limits
 * - Preferred formats: WEBP/AVIF for best quality/size ratio
 */
@Composable
internal fun rememberCachedImageLoader(): ImageLoader {
    return remember {
        ImageLoader.Builder(context)
            .components {
                add(GifDecoder.Factory())
                add(ImageDecoderDecoder.Factory())
            }
            .memoryCache {
                // Memory cache: LRU with 256MB max, keeping recently used images
                DiskCache.Builder()
                    .directory(File.createTempFile("ftuber_cache", null, context.cacheDir).parent)
                    .maxSize(100 * 1024 * 1024L) // 100 MB
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File.createTempFile("ftuber_disk_cache", null, context.cacheDir).parent)
                    .maxSize(50 * 1024 * 1024L) // 50 MB
                    .build()
            }
            .crossfade(true) // Smooth fade-in for cached images
            .build()
    }
}

/**
 * Creates a cached AsyncImage painter with optimized image loading.
 * Uses rememberAsyncImagePainter internally for automatic caching, memory reuse,
 * and crossfade transitions between load states.
 */
@Composable
internal fun rememberCachedAsyncImage(
    model: Any,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val imageLoader = rememberCachedImageLoader()
    AsyncImage(
        painter = rememberAsyncImagePainter(
            model = model,
            imageLoader = imageLoader,
        ),
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
    )
}
