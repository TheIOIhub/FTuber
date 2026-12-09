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
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.displayCutoutPadding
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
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

/** Minimal sink over [ExoPlayer.repeatMode], so the sheet binding is JVM-testable. */
internal interface RepeatModeSink {
    var repeatMode: Int
}

/** Applies the per-video Â«ÐŸÐ¾Ð²Ñ‚Ð¾Ñ€ÑŽÐ²Ð°Ñ‚Ð¸Â» switch to Media3. */
internal fun applyRepeatMode(
    sink: RepeatModeSink,
    enabled: Boolean,
) {
    sink.repeatMode = if (enabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
}

private class ExoPlayerRepeatModeSink(private val player: ExoPlayer) : RepeatModeSink {
    override var repeatMode: Int
        get() = player.repeatMode
        set(value) {
            player.repeatMode = value
        }
}

/** Where a freshly attached source should resume, and whether it should play. */
internal data class PlaybackResume(
    val positionMs: Long,
    val shouldPlay: Boolean,
)

/**
 * A quality switch swaps the URL on the *same* player: keep the live position
 * and the user's play/pause choice instead of restarting from the stored mark.
 * Only the very first source of a video starts at [startPositionMs].
 */
internal fun resumeForNewSource(
    currentPositionMs: Long,
    hasPrepared: Boolean,
    wasPlaying: Boolean,
    startPositionMs: Long,
): PlaybackResume =
    if (hasPrepared && currentPositionMs >= 0L) {
        PlaybackResume(currentPositionMs, wasPlaying)
    } else {
        PlaybackResume(startPositionMs, true)
    }

/** Minimal target over Media3's track-selection parameters, so the cap is JVM-testable. */
internal interface TrackSelectionTarget {
    var parameters: TrackSelectionParameters
}

/**
 * Re-applies the current quality cap to the track selector. The parser has
 * already chosen one video rung per source, but Media3 still filters that rung
 * by height: a player created at 360p keeps its stale cap forever unless it is
 * refreshed here, so a 1080p upgrade would render black video with audio.
 * `null` (Â«ÐÐ²Ñ‚Ð¾Â») clears the constraint again.
 */
internal fun applyTrackCap(
    target: TrackSelectionTarget,
    newBuilder: () -> TrackSelectionParameters.Builder,
    maxHeight: Int?,
) {
    val cap = maxHeight?.takeIf { it > 0 }
    target.parameters =
        newBuilder()
            .apply { if (cap != null) setMaxVideoSize(Int.MAX_VALUE, cap) }
            .build()
}

private class ExoPlayerTrackSelectionTarget(
    private val player: ExoPlayer,
    private val context: Context,
) : TrackSelectionTarget {
    override var parameters: TrackSelectionParameters
        get() = player.trackSelectionParameters
        set(value) {
            player.trackSelectionParameters = value
        }

    fun newBuilder(): TrackSelectionParameters.Builder = TrackSelectionParameters.Builder(context)
}

internal fun createExoPlayer(context: Context): ExoPlayer {
    val audioAttributes =
        AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
    return ExoPlayer.Builder(context)
        .setAudioAttributes(audioAttributes, true)
        .build()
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
    videoKey: String = "",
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
    onOpenInBrowser: () -> Unit = {},
) {
    val context = LocalContext.current
    val exoPlayer = remember { createExoPlayer(context.applicationContext) }
    val repeatModeSink = remember(exoPlayer) { ExoPlayerRepeatModeSink(exoPlayer) }
    val trackSelectionTarget =
        remember(exoPlayer) { ExoPlayerTrackSelectionTarget(exoPlayer, context.applicationContext) }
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

    // Keyed by video, not by source: a quality switch changes the stream URL but
    // keeps the same video, so its sheet state and selected track must survive.
    var selectedTrackIndex by remember(videoKey) { mutableIntStateOf(0) }
    var resumeAtMs by remember(videoKey) { mutableLongStateOf(startPositionMs) }
    var showTrackSelector by remember(videoKey) { mutableStateOf(false) }
    var showQualitySelector by remember(videoKey) { mutableStateOf(false) }
    var showSettingsSheet by remember(videoKey) { mutableStateOf(false) }
    var hasPrepared by remember(videoKey) { mutableStateOf(false) }
    // Per-video settings outlive the sheet and quality switches.
    var videoSettings by remember(videoKey) { mutableStateOf(PlayerVideoSettings()) }
    var screenModeSelectedByUser by remember(videoKey) { mutableStateOf(false) }
    // AppSettings stores side names (:player owns the enum); the per-video sheet
    // switches can disable either gesture regardless of the persisted side.
    val gestureSides =
        remember(
            settings.brightnessGestureSide,
            settings.volumeGestureSide,
            videoSettings.brightnessGesture,
            videoSettings.volumeGesture,
        ) {
            PlayerGestures.effectiveGestureSides(
                brightnessEnabled = videoSettings.brightnessGesture,
                volumeEnabled = videoSettings.volumeGesture,
                brightnessSide = PlayerGestures.gestureSide(settings.brightnessGestureSide, GestureSide.LEFT),
                volumeSide = PlayerGestures.gestureSide(settings.volumeGestureSide, GestureSide.RIGHT),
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

    // Bind the live sheet switches to Media3. Both effects are keyed by the
    // value they own so a change is applied without recreating the player.
    LaunchedEffect(repeatModeSink, videoSettings.repeat) {
        applyRepeatMode(repeatModeSink, videoSettings.repeat)
    }

    LaunchedEffect(trackSelectionTarget, maxHeight) {
        applyTrackCap(trackSelectionTarget, { trackSelectionTarget.newBuilder() }, maxHeight)
    }

    LaunchedEffect(exoPlayer, videoSettings.playbackSpeed) {
        exoPlayer.playbackParameters = PlaybackParameters(videoSettings.playbackSpeed)
    }

    LaunchedEffect(exoPlayer, videoSettings.sleepTimerMinutes, videoKey) {
        val minutes = videoSettings.sleepTimerMinutes ?: return@LaunchedEffect
        if (minutes == -1) {
            while (true) {
                delay(500L)
                if (exoPlayer.playbackState == Player.STATE_ENDED) {
                    exoPlayer.pause()
                    break
                }
            }
        } else if (minutes > 0) {
            delay(minutes * 60_000L)
            exoPlayer.pause()
        }
    }

    LaunchedEffect(isFullscreen, videoKey) {
        if (isFullscreen && !screenModeSelectedByUser && videoSettings.screenMode == ScreenMode.FIT.ordinal) {
            videoSettings = videoSettings.copy(screenMode = ScreenMode.ZOOM.ordinal)
        }
    }

    LaunchedEffect(source, selectedTrackIndex) {
        // Same ExoPlayer instance: swap the media source in place. The live
        // position and play/pause state survive; only a new video starts over.
        val resume =
            resumeForNewSource(
                currentPositionMs = exoPlayer.currentPosition,
                hasPrepared = hasPrepared,
                wasPlaying = exoPlayer.isPlaying,
                startPositionMs = resumeAtMs,
            )
        exoPlayer.setMediaSource(buildMediaSource(source, selectedTrackIndex))
        exoPlayer.prepare()
        exoPlayer.seekTo(resume.positionMs)
        if (resume.shouldPlay) exoPlayer.play() else exoPlayer.pause()
        hasPrepared = true
    }

    LaunchedEffect(interactionTick) {
        if (!controlsVisible) return@LaunchedEffect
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
                    isClickable = false
                    isFocusable = false
                    isFocusableInTouchMode = false
                    setOnTouchListener { _, _ -> false }
                    layoutParams =
                        ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                }
            },
            update = { view ->
                view.player = exoPlayer
                view.isClickable = false
                view.isFocusable = false
                view.isFocusableInTouchMode = false
                view.setOnTouchListener { _, _ -> false }
                view.resizeMode =
                    when (screenMode) {
                        ScreenMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        ScreenMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        ScreenMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    }
            },
        )

        // Gesture layer: catches drags/pinch in empty areas (controls are rendered on top).
        if (!videoSettings.locked) {
            PlayerGestureOverlay(
                isFullscreen = isFullscreen,
                currentPositionMs = { exoPlayer.currentPosition },
                durationMs = { durationMs },
                onSeek = { exoPlayer.seekTo(it) },
                onBrightness = { applyBrightness(context, it) },
                onScreenMode = { mode ->
                    screenModeSelectedByUser = true
                    videoSettings = videoSettings.copy(screenMode = mode.ordinal)
                },
                onVolume = { normalized ->
                    val target =
                        (normalized * maxStreamVolume).toInt().coerceIn(0, maxStreamVolume)
                    audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                },
                onMinimize = onMinimize,
                onInteract = {
                    controlsVisible = true
                    interactionTick += 1
                },
                onTap = {
                    controlsVisible = !controlsVisible
                    interactionTick += 1
                },
                gestureSides = gestureSides,
                initialBrightness = initialBrightness,
                initialVolume = initialVolume,
                showHoldHint = settings.holdHint,
            )
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                androidx.compose.material3.TextButton(onClick = { videoSettings = videoSettings.copy(locked = false) }) {
                    androidx.compose.material3.Text(text = stringResource(R.string.player_unlock), color = Color.White)
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(animationSpec = tween(MotionSpec.CONTROL_FADE_MS)),
            exit = fadeOut(animationSpec = tween(MotionSpec.CONTROL_FADE_MS)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            PlayerTopBar(
                onBack = {
                    if (isFullscreen) onFullscreenChange(false) else onMinimize()
                },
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
                modifier = if (isFullscreen) Modifier.displayCutoutPadding() else Modifier,
            )
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(animationSpec = tween(MotionSpec.CONTROL_FADE_MS)),
            exit = fadeOut(animationSpec = tween(MotionSpec.CONTROL_FADE_MS)),
            modifier = Modifier.align(Alignment.Center),
        ) {
            PlayerCenterControls(
                isPlaying = isPlaying,
                onRewind = { exoPlayer.seekBy(-10_000L) },
                onTogglePlay = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                onForward = { exoPlayer.seekBy(10_000L) },
            )
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(animationSpec = tween(MotionSpec.CONTROL_FADE_MS)),
            exit = fadeOut(animationSpec = tween(MotionSpec.CONTROL_FADE_MS)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            PlayerBottomBar(
                positionMs = positionMs,
                durationMs = durationMs,
                isFullscreen = isFullscreen,
                onSeekTo = { exoPlayer.seekTo(it) },
                onToggleFullscreen = { onFullscreenChange(!isFullscreen) },
                modifier = if (isFullscreen) Modifier.displayCutoutPadding() else Modifier,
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
                        showHigher = settings.showHigherResolutions,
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
                onVideoSettings = {
                    if (it.screenMode != videoSettings.screenMode) screenModeSelectedByUser = true
                    videoSettings = it
                },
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
                onOpenInBrowser = onOpenInBrowser,
                onDismiss = { showSettingsSheet = false },
            )
        }
    }
}

