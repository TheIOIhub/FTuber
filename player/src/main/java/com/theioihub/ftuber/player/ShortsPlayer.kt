package com.theioihub.ftuber.player

import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.theioihub.ftuber.domain.model.PlaybackSource

/**
 * Shorts host: a single Media3 player instance survives every pager page, each
 * clip loops, and the watch screen's controls/gestures never compete with the
 * vertical pager. The view uses `useController = false` like [VideoPlayer].
 */
@Composable
@Suppress("FunctionName")
fun ShortsPlayer(
    source: PlaybackSource,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val player =
        remember {
            createExoPlayer(context.applicationContext, null).apply {
                repeatMode = Player.REPEAT_MODE_ONE
            }
        }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    LaunchedEffect(player, source) {
        player.stop()
        player.setMediaSource(buildMediaSource(source, 0))
        player.prepare()
        player.seekTo(0L)
        player.play()
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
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
