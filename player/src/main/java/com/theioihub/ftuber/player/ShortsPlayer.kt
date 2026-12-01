package com.theioihub.ftuber.player

import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.theioihub.ftuber.domain.model.PlaybackSource

/**
 * Shorts host: a single Media3 player instance survives every pager page, each
 * clip loops, and the watch screen's controls/gestures never compete with the
 * vertical pager. The view uses `useController = false` like [VideoPlayer].
 *
 * [source] is nullable on purpose: the screen composes this exactly once for
 * the whole pager, so an unresolved clip must stop/clear the player rather than
 * removing the composable (which would release the player and break reuse).
 * Media URL failures are reported through [onError] so the screen can offer a
 * retry for the current clip. The single instance is handed to [onPlayerReady]
 * once so hosts can drive their own overlay controls without owning an ExoPlayer.
 */
@Composable
@Suppress("FunctionName")
fun ShortsPlayer(
    source: PlaybackSource?,
    onError: (Throwable) -> Unit,
    modifier: Modifier = Modifier,
    onPlayerReady: (Player) -> Unit = {},
    onFirstFrame: () -> Unit = {},
) {
    val context = LocalContext.current
    val currentOnError by rememberUpdatedState(onError)
    val currentOnFirstFrame by rememberUpdatedState(onFirstFrame)
    val player =
        remember {
            createExoPlayer(context.applicationContext).apply {
                repeatMode = Player.REPEAT_MODE_ONE
            }
        }

    LaunchedEffect(player) { onPlayerReady(player) }

    DisposableEffect(player) {
        val listener =
            object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    currentOnError(error)
                }

                override fun onRenderedFirstFrame() {
                    currentOnFirstFrame()
                }
            }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(player, source) {
        if (source == null) {
            // Keep the instance and its surface; the next resolved clip reuses both.
            player.stop()
            player.clearMediaItems()
            player.playWhenReady = false
        } else {
            player.setMediaSource(buildMediaSource(source, 0))
            player.prepare()
            player.seekTo(0L)
            player.play()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                this.player = player
                layoutParams =
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
            }
        },
        update = { it.player = player },
    )
}
