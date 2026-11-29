@file:OptIn(ExperimentalMaterial3Api::class)

package com.theioihub.ftuber.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.theioihub.ftuber.domain.model.AppSettings
import com.theioihub.ftuber.domain.model.PlaybackSource
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient

/** Mirrors `UserAgent.forClient(UserAgent.ANDROID_CLIENT)` from :data. */
private const val PLAYER_USER_AGENT =
    "com.google.android.youtube/20.10.38 (Linux; U; Android 12; uk-UA; Mobile) gzip"
private const val PLAYER_REFERER = "https://www.youtube.com/"

internal fun dataSourceFactory(): DataSource.Factory {
    val properties = mapOf("User-Agent" to PLAYER_USER_AGENT, "Referer" to PLAYER_REFERER)
    val okHttp =
        runCatching {
            OkHttpDataSource.Factory(OkHttpClient.Builder().build())
                .setUserAgent(PLAYER_USER_AGENT)
                .setDefaultRequestProperties(properties)
        }.getOrNull()
    return okHttp
        ?: DefaultHttpDataSource.Factory()
            .setUserAgent(PLAYER_USER_AGENT)
            .setDefaultRequestProperties(properties)
}

internal fun progressiveSource(
    factory: DataSource.Factory,
    url: String,
): MediaSource {
    return ProgressiveMediaSource.Factory(factory).createMediaSource(MediaItem.fromUri(url))
}

internal fun buildMediaSource(
    source: PlaybackSource,
    trackIndex: Int,
): MediaSource {
    val factory = dataSourceFactory()
    return when (source) {
        is PlaybackSource.Progressive -> progressiveSource(factory, source.url)
        is PlaybackSource.Merged -> {
            val video = progressiveSource(factory, source.videoUrl)
            val audio = selectAudioTrack(source.audioTracks, trackIndex)
            if (audio == null) video else MergingMediaSource(video, progressiveSource(factory, audio.url))
        }
        is PlaybackSource.Hls ->
            HlsMediaSource.Factory(factory).createMediaSource(MediaItem.fromUri(source.url))
    }
}

internal fun createExoPlayer(
    context: Context,
    maxHeight: Int?,
): ExoPlayer {
    val audioAttributes =
        AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
    val player =
        ExoPlayer.Builder(context)
            .setAudioAttributes(audioAttributes, true)
            .build()
    if (maxHeight != null && maxHeight > 0) {
        player.trackSelectionParameters =
            TrackSelectionParameters.Builder(context)
                .setMaxVideoSize(Int.MAX_VALUE, maxHeight)
                .build()
    }
    return player
}

private fun ExoPlayer.seekBy(deltaMs: Long) {
    val upperBound = duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
    seekTo((currentPosition + deltaMs).coerceIn(0L, upperBound))
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

private fun applyBrightness(
    context: Context,
    value: Float,
) {
    val activity = context.findActivity() ?: return
    val attributes = activity.window.attributes
    attributes.screenBrightness = value.coerceIn(0.05f, 1f)
    activity.window.attributes = attributes
}

/**
 * Step 1 Media3 host. A real [PlayerView] renders video with `useController =
 * false`; all controls are Compose, auto-hiding after 3 seconds. Selecting an
 * audio track rebuilds the Merged source with that track's url, restores the
 * previous position and resumes. A quality choice is reported upward through
 * [onQualitySelected] because this module depends only on `:domain`; the host
 * re-fetches the source with that max-height cap. Media URL failures are
 * reported through [onError] so the host can show a retry affordance.
 * Fullscreen is owned by the host and passed back in as [isFullscreen]; this
 * composable only requests transitions through [onFullscreenChange].
 */
@Composable
@Suppress("FunctionName")
fun VideoPlayer(
    source: PlaybackSource,
    startPositionMs: Long,
    isFullscreen: Boolean,
    onPosition: (Long) -> Unit,
    onFullscreenChange: (Boolean) -> Unit,
    onMinimize: () -> Unit,
    onQualitySelected: (Int?) -> Unit,
    onError: (Throwable) -> Unit,
    maxHeight: Int? = null,
    settings: AppSettings = AppSettings(),
    onSetting: (String, Any) -> Unit = { _, _ -> Unit },
) {
    val context = LocalContext.current
    val exoPlayer = remember { createExoPlayer(context.applicationContext, maxHeight) }
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val maxStreamVolume = remember { audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 1 }
    val initialBrightness =
        remember {
            context.findActivity()?.window?.attributes?.screenBrightness?.takeIf { it > 0f } ?: 0.5f
        }
    val initialVolume =
        remember {
            val current = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
            current.toFloat() / maxStreamVolume.toFloat()
        }

    var selectedTrackIndex by remember(source) { mutableIntStateOf(0) }
    var resumeAtMs by remember(source) { mutableLongStateOf(startPositionMs) }
    var showTrackSelector by remember(source) { mutableStateOf(false) }
    var showQualitySelector by remember(source) { mutableStateOf(false) }
    var showSettingsSheet by remember(source) { mutableStateOf(false) }
    // Per-video settings outlive the sheet: they reset only when the source changes.
    var videoSettings by remember(source) { mutableStateOf(PlayerVideoSettings()) }
    // AppSettings stores side names (:player owns the enum); OFF disables a gesture.
    val gestureSides =
        remember(settings.brightnessGestureSide, settings.volumeGestureSide) {
            PlayerGestures.mapGestureSides(
                brightness = PlayerGestures.gestureSide(settings.brightnessGestureSide, GestureSide.LEFT),
                volume = PlayerGestures.gestureSide(settings.volumeGestureSide, GestureSide.RIGHT),
            )
        }
    // Screen mode is per video, so the sheet and a pinch share one source of truth.
    val screenMode = ScreenMode.entries.getOrElse(videoSettings.screenMode) { ScreenMode.FIT }
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }

    val tracks = (source as? PlaybackSource.Merged)?.audioTracks.orEmpty()
    val currentOnPosition by rememberUpdatedState(onPosition)
    val currentOnError by rememberUpdatedState(onError)

    DisposableEffect(exoPlayer) {
        val listener =
            object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }

                override fun onPlayerError(error: PlaybackException) {
                    currentOnError(error)
                }
            }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            currentOnPosition(exoPlayer.currentPosition)
            exoPlayer.release()
        }
    }

    LaunchedEffect(exoPlayer) {
        while (true) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.takeIf { it != C.TIME_UNSET } ?: 0L
            delay(250L)
        }
    }

    LaunchedEffect(exoPlayer) {
        while (true) {
            delay(1_000L)
            if (exoPlayer.isPlaying) currentOnPosition(exoPlayer.currentPosition)
        }
    }

    LaunchedEffect(source, selectedTrackIndex) {
        exoPlayer.setMediaSource(buildMediaSource(source, selectedTrackIndex))
        exoPlayer.prepare()
        exoPlayer.seekTo(resumeAtMs)
        exoPlayer.play()
    }

    LaunchedEffect(interactionTick) {
        controlsVisible = true
        delay(3_000L)
        controlsVisible = false
    }

    BackHandler(enabled = isFullscreen) {
        onFullscreenChange(false)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    player = exoPlayer
                    layoutParams =
                        ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                }
            },
            update = { view ->
                view.player = exoPlayer
                view.resizeMode =
                    when (screenMode) {
                        ScreenMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        ScreenMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        ScreenMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    }
            },
        )

        PlayerGestureOverlay(
            isFullscreen = isFullscreen,
            currentPositionMs = { exoPlayer.currentPosition },
            durationMs = { durationMs },
            onSeek = { exoPlayer.seekTo(it) },
            onBrightness = { applyBrightness(context, it) },
            onScreenMode = { mode -> videoSettings = videoSettings.copy(screenMode = mode.ordinal) },
            onVolume = { normalized ->
                val target =
                    (normalized * maxStreamVolume).toInt().coerceIn(0, maxStreamVolume)
                audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            },
            onMinimize = onMinimize,
            onInteract = { interactionTick += 1 },
            gestureSides = gestureSides,
            initialBrightness = initialBrightness,
            initialVolume = initialVolume,
        )

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(animationSpec = tween(MotionSpec.CONTROL_FADE_MS)),
            exit = fadeOut(animationSpec = tween(MotionSpec.CONTROL_FADE_MS)),
        ) {
            PlayerControls(
                modifier = Modifier.fillMaxSize(),
                isPlaying = isPlaying,
                positionMs = positionMs,
                durationMs = durationMs,
                isFullscreen = isFullscreen,
                onBack = {
                    if (isFullscreen) {
                        onFullscreenChange(false)
                    } else {
                        onMinimize()
                    }
                },
                onTogglePlay = {
                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                },
                onRewind = { exoPlayer.seekBy(-10_000L) },
                onForward = { exoPlayer.seekBy(10_000L) },
                onSeekTo = { exoPlayer.seekTo(it) },
                onToggleFullscreen = { onFullscreenChange(!isFullscreen) },
                onOpenAudioTracks = {
                    showTrackSelector = true
                    interactionTick += 1
                },
                onOpenQuality = {
                    showQualitySelector = true
                    interactionTick += 1
                },
                onOpenSettings = {
                    showSettingsSheet = true
                    interactionTick += 1
                },
            )
        }

        if (showTrackSelector) {
            ModalBottomSheet(
                onDismissRequest = { showTrackSelector = false },
                dragHandle = { PlayerSheetDragHandle() },
            ) {
                AnimatedSheetContent {
                    AudioTrackSelector(
                        tracks = tracks,
                        selectedIndex = selectedTrackIndex,
                        onSelect = { index ->
                            if (selectAudioTrack(tracks, index) != null) {
                                resumeAtMs = exoPlayer.currentPosition
                                selectedTrackIndex = index
                            }
                            showTrackSelector = false
                        },
                    )
                }
            }
        }

        if (showQualitySelector) {
            // Open fully expanded: all nine ladder entries stay reachable.
            ModalBottomSheet(
                onDismissRequest = { showQualitySelector = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                dragHandle = { PlayerSheetDragHandle() },
            ) {
                AnimatedSheetContent {
                    QualitySelector(
                        selectedMaxHeight = maxHeight,
                        onSelect = { cap ->
                            showQualitySelector = false
                            onQualitySelected(cap)
                        },
                    )
                }
            }
        }

        if (showSettingsSheet) {
            PlayerSettingsSheet(
                settings = settings,
                onSetting = onSetting,
                videoSettings = videoSettings,
                onVideoSettings = { videoSettings = it },
                appliedMaxHeight = maxHeight,
                onAudioTracks = {
                    showSettingsSheet = false
                    showTrackSelector = true
                    interactionTick += 1
                },
                onQuality = {
                    showSettingsSheet = false
                    showQualitySelector = true
                    interactionTick += 1
                },
                onDismiss = { showSettingsSheet = false },
            )
        }
    }
}
