@file:Suppress("FunctionName")

package com.theioihub.ftuber.ui.watch

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.view.WindowManager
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.theioihub.ftuber.R
import com.theioihub.ftuber.domain.model.VideoDetails
import com.theioihub.ftuber.player.VideoPlayer
import com.theioihub.ftuber.ui.common.UiState
import com.theioihub.ftuber.ui.home.VideoCard
import com.theioihub.ftuber.ui.theme.FTuberGreen
import com.theioihub.ftuber.ui.theme.FTuberSurfaceMuted

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

/**
 * This screen is the single owner of fullscreen state; the window behavior
 * follows it. Hiding the bars is not enough on its own: the decor must also
 * stop fitting system windows, otherwise the content keeps a status-bar gap
 * (very visible in landscape, where that gap sits on the left edge). The
 * effect is keyed by orientation too, so rotating re-applies immersive mode
 * even when the fullscreen flag itself did not change. Bars are restored on
 * every exit, including back navigation away from the route.
 */
@Composable
private fun WatchWindowEffect(isFullscreen: Boolean, isLandscape: Boolean) {
    val view = LocalView.current
    DisposableEffect(isFullscreen, isLandscape) {
        val window = view.context.findActivity()?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            WindowCompat.setDecorFitsSystemWindows(window, !isFullscreen)
            @Suppress("DEPRECATION")
            window.attributes = window.attributes.also {
                it.layoutInDisplayCutoutMode =
                    if (isFullscreen) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
            }
            if (isFullscreen) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.show(WindowInsetsCompat.Type.systemBars())
                WindowCompat.setDecorFitsSystemWindows(window, true)
                @Suppress("DEPRECATION")
                window.attributes = window.attributes.also {
                    it.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                }
            }
        }
    }
}

@Composable
internal fun WatchScreen(
    videoId: String,
    onBack: () -> Unit,
) {
    WatchScreen(videoId = videoId, onBack = onBack, onRelatedClick = {}, onChannelClick = {})
}

@Composable
internal fun WatchScreen(
    videoId: String,
    onBack: () -> Unit,
    onRelatedClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val viewModel: WatchViewModel = hiltViewModel()
    val state by viewModel.state.collectAsState()
    val startPositionMs by viewModel.startPositionMs.collectAsState()
    val playerSettings by viewModel.playerSettings.collectAsState()
    val effectiveMaxHeight by viewModel.effectiveMaxHeight.collectAsState()
    val settingsReady by viewModel.settingsReady.collectAsState()
    // The Activity handles configChanges itself, so rotation does not recreate the
    // player; LocalConfiguration still updates and drives the fullscreen flag.
    val configuration = LocalConfiguration.current
    val isLandscape =
        configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
            configuration.screenWidthDp > configuration.screenHeightDp
    var isFullscreen by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    WatchWindowEffect(isFullscreen = isFullscreen, isLandscape = isLandscape)

    // Landscape is the fullscreen gesture surface: the player fills the screen,
    // the bars are hidden and brightness/volume swipes are live there. Portrait
    // restores the normal scrolling page. A manual fullscreen choice in portrait
    // survives until the orientation changes.
    LaunchedEffect(isLandscape) {
        // Landscape → fullscreen, portrait → normal page.
        isFullscreen = isLandscape
    }

    // Wait for the persisted cap to be seeded before fetching, so the highlighted
    // quality and the applied playback cap can never disagree after a cold start.
    LaunchedEffect(videoId, settingsReady) {
        if (!settingsReady) return@LaunchedEffect
        viewModel.load(videoId, effectiveMaxHeight)
    }

    // Persist the cap that actually plays, including a stream-error fallback to
    // Â«ÐÐ²Ñ‚Ð¾Â», so a rejected quality is not restored on the next launch.
    LaunchedEffect(effectiveMaxHeight, settingsReady) {
        if (!settingsReady) return@LaunchedEffect
        viewModel.onPlayerSetting("max_height", effectiveMaxHeight)
    }

    val contentModifier =
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .then(if (isFullscreen) Modifier else Modifier.statusBarsPadding())
    val details = (state as? UiState.Success)?.data

    Column(modifier = contentModifier) {
        Box(
            modifier =
                if (isFullscreen) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                },
        ) {
            if (details != null && startPositionMs != null) {
                val source = details.streams.firstOrNull()
                if (source != null) {
                    VideoPlayer(
                        source = source,
                        videoKey = details.video.id,
                        startPositionMs = startPositionMs!!,
                        isFullscreen = isFullscreen,
                        onPosition = { positionMs -> viewModel.savePosition(positionMs) },
                        onFullscreenChange = { fullscreen -> isFullscreen = fullscreen },
                        onMinimize = onBack,
                        onQualitySelected = { cap -> viewModel.setQuality(cap) },
                        onError = { error ->
                            isFullscreen = false
                            viewModel.onPlaybackError(error)
                        },
                        maxHeight = effectiveMaxHeight,
                        settings = playerSettings,
                        onSetting = viewModel::onPlayerSetting,
                        onOpenInBrowser = {
                            val url = "https://www.youtube.com/watch?v=${details.video.id}"
                            context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                        },
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.watch_stream_unavailable),
                            color = Color.White,
                        )
                    }
                }
            } else {
                // Only a real load spins. On an error the retryable message lives
                // in WatchContent below; an endless spinner here reads as "still
                // loading" and hides the fact that playback actually failed.
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (state is UiState.Loading) {
                        CircularProgressIndicator(color = FTuberGreen)
                    }
                }
            }
        }

        // Only the info/list column scrolls; the player Box above stays pinned
        // to the top of the screen while the title, channel and related list move.
        if (!isFullscreen) {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .verticalScroll(scrollState),
            ) {
                WatchContent(
                    state = state,
                    onRetry = viewModel::retryStream,
                    onChannelClick = onChannelClick,
                )

                // Recommended videos sit after the title/channel/description so
                // they no longer bury the video's own details. Empty related data
                // renders nothing; each card reuses the Home VideoCard.
                if (details != null && details.related.isNotEmpty()) {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(
                            text = stringResource(R.string.watch_related),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                        )
                        Spacer(Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            details.related.forEach { related ->
                                VideoCard(video = related, onClick = { onRelatedClick(related.id) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchContent(
    state: UiState<VideoDetails>,
    onRetry: () -> Unit,
    onChannelClick: (String) -> Unit,
) {
    when (state) {
        UiState.Loading -> Unit
        is UiState.Error -> {
            Column(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.error_load), color = Color.White)
                Spacer(Modifier.height(12.dp))
                Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
            }
        }
        is UiState.Success -> WatchDetails(details = state.data, onChannelClick = onChannelClick)
    }
}

@Composable
private fun WatchDetails(
    details: VideoDetails,
    onChannelClick: (String) -> Unit,
) {
    val video = details.video
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(
            text = video.title,
            style = MaterialTheme.typography.titleLarge,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        val metadata = listOf(video.viewCountText, video.publishedText).filter { it.isNotBlank() }
        Text(
            text = metadata.joinToString(" â€¢ "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(14.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                if (video.channelId.isNotBlank()) Modifier.clickable { onChannelClick(video.channelId) } else Modifier,
        ) {
            AsyncImage(
                model = video.channelAvatarUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(FTuberSurfaceMuted),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = video.channelName, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = stringResource(R.string.watch_subscribe_unavailable),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        ExpandableDescription(description = details.description)

        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.AutoMirrored.Filled.Comment, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.watch_comments_unavailable))
        }
    }
}

@Composable
private fun ExpandableDescription(description: String) {
    var expanded by remember(description) { mutableStateOf(false) }
    val text = description.ifBlank { stringResource(R.string.watch_description_unavailable) }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(FTuberSurfaceMuted)
                .clickable { expanded = !expanded }
                .padding(12.dp),
    ) {
        Text(
            text = stringResource(R.string.watch_description),
            style = MaterialTheme.typography.labelMedium,
            color = FTuberGreen,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
            maxLines = if (expanded) Int.MAX_VALUE else 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(if (expanded) R.string.watch_show_less else R.string.watch_show_more),
            color = FTuberGreen,
            fontSize = 12.sp,
        )
    }
}








