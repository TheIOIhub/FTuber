@file:Suppress("FunctionName")
@file:OptIn(ExperimentalMaterial3Api::class)

package com.theioihub.ftuber.ui.shorts

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.theioihub.ftuber.R
import com.theioihub.ftuber.domain.model.PlaybackSource
import com.theioihub.ftuber.domain.model.ReactionKind
import com.theioihub.ftuber.domain.model.Short
import com.theioihub.ftuber.domain.model.VideoDetails
import com.theioihub.ftuber.domain.util.Formatters
import com.theioihub.ftuber.player.AudioTrackSelector
import com.theioihub.ftuber.player.QualitySelector
import com.theioihub.ftuber.player.ShortsPlayer
import com.theioihub.ftuber.ui.common.UiState
import com.theioihub.ftuber.ui.theme.FTuberGreen
import com.theioihub.ftuber.ui.theme.MotionSpec
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.theioihub.ftuber.player.R as PlayerR

/**
 * Immersive Shorts tab. One [ShortsPlayer] lives behind a transparent vertical
 * pager, so every page is a different clip but Media3 is never recreated. The
 * overlay only reads the handed-out instance; it never creates or releases one.
 */
@Composable
internal fun ShortsScreen(
    initialVideoId: String? = null,
    onBack: () -> Unit,
    /** Optional hook fired when comments open; the full-height sheet is owned here. */
    onCommentsClick: () -> Unit = {},
    onChannelClick: (String) -> Unit = {},
    onSignIn: () -> Unit = {},
) {
    val context = LocalContext.current
    val viewModel: ShortsViewModel = hiltViewModel()
    val state by viewModel.state.collectAsState()
    val streams by viewModel.streams.collectAsState()
    val engagement by viewModel.engagement.collectAsState()
    val preferredAudioLanguage by viewModel.preferredAudioLanguage.collectAsState()
    val actionError by viewModel.actionError.collectAsState()
    val loadMoreError by viewModel.loadMoreError.collectAsState()
    val indexOffset by viewModel.indexOffset.collectAsState()
    val hasMore by viewModel.hasMore.collectAsState()
    val scope = rememberCoroutineScope()

    var player by remember { mutableStateOf<Player?>(null) }
    var controlsVisible by remember { mutableStateOf(true) }
    var chromeHidden by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var positionMs by remember { mutableStateOf(0L) }
    var selectedHeight by remember { mutableStateOf<Int?>(null) }
    var selectedAudioIndex by remember { mutableIntStateOf(0) }
    var showAudioPicker by remember { mutableStateOf(false) }
    var showQualityPicker by remember { mutableStateOf(false) }
    var showComments by remember { mutableStateOf(false) }
    // Freeze the clip and its comment params when the sheet opens: the pager
    // must stay where it was while the sheet covers it.
    var commentsTarget by remember { mutableStateOf<Pair<String, String>?>(null) }

    fun pokeControls() {
        controlsVisible = true
        interactionTick += 1
    }

    // Any interaction restarts the same three-second window.
    LaunchedEffect(controlsVisible, interactionTick, showAudioPicker, showQualityPicker) {
        if (!controlsVisible || showAudioPicker || showQualityPicker) return@LaunchedEffect
        delay(3000L)
        controlsVisible = false
    }
    LaunchedEffect(player, controlsVisible) {
        while (controlsVisible && player != null) {
            positionMs = player?.currentPosition ?: 0L
            delay(200L)
        }
    }
    LaunchedEffect(actionError) {
        if (actionError == null) return@LaunchedEffect
        delay(4000L)
        viewModel.onActionErrorShown()
    }

    val feed = (state as? UiState.Success)?.data.orEmpty()
    val initialDetails = initialVideoId?.let { streams[it] }
    val items =
        if (initialVideoId != null && initialDetails != null && feed.none { it.id == initialVideoId }) {
            listOf(initialVideoId.asShort(initialDetails)) + feed
        } else {
            feed
        }

    val pagerState = rememberPagerState(pageCount = { items.size })
    val currentIndex = pagerState.settledPage.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    val activeIndex = pagerState.currentPage.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    val activeId = items.getOrNull(activeIndex)?.id
    val current = items.getOrNull(currentIndex)
    val resolvedDetails = current?.id?.let { streams[it] }
    val currentEngagement = current?.id?.let { engagement[it] }
    // The picker choices only reorder the already-resolved streams/audio tracks,
    // so the same single player is reused and no extra stream is fetched.
    val currentDetails = resolvedDetails?.withSelection(selectedHeight, selectedAudioIndex)
    val source = currentDetails?.streams?.firstOrNull()
    val durationMs = player?.duration?.takeIf { it > 0 } ?: current?.durationMillis ?: 0L
    var frameReadyFor by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { viewModel.load() }
    LaunchedEffect(initialVideoId) {
        if (initialVideoId != null) viewModel.resolve(initialVideoId)
    }
    LaunchedEffect(activeId) {
        activeId?.let(viewModel::resolve)
    }
    LaunchedEffect(current?.id, resolvedDetails, preferredAudioLanguage) {
        selectedHeight = null
        val tracks =
            (resolvedDetails?.streams?.firstOrNull() as? PlaybackSource.Merged)?.audioTracks.orEmpty()
        selectedAudioIndex = Formatters.preferredAudioTrackIndex(tracks, preferredAudioLanguage)
    }
    LaunchedEffect(activeIndex, items) {
        viewModel.prefetch((activeIndex - 1..activeIndex + 1).mapNotNull { items.getOrNull(it)?.id })
    }
    LaunchedEffect(current?.id, source) {
        frameReadyFor = null
    }
    // Report the initial settled page too: Task 7's authenticated engagement
    // read is driven exclusively by onPageChanged.
    LaunchedEffect(currentIndex, items.size) {
        if (items.isEmpty()) return@LaunchedEffect
        viewModel.onPageChanged(currentIndex)
        if (currentIndex >= items.size - 2) viewModel.loadMore()
    }

    var didScrollToInitial by remember(initialVideoId) { mutableStateOf(false) }
    LaunchedEffect(items, didScrollToInitial, initialVideoId) {
        if (didScrollToInitial || initialVideoId == null) return@LaunchedEffect
        val index = items.indexOfFirst { it.id == initialVideoId }
        if (index >= 0) {
            pagerState.scrollToPage(index)
            didScrollToInitial = true
        }
    }

    // The ViewModel drops trimmed head items; move the pager by the same delta
    // so the settled clip does not visually jump.
    var appliedOffset by remember { mutableIntStateOf(0) }
    LaunchedEffect(indexOffset) {
        val delta = indexOffset - appliedOffset
        appliedOffset = indexOffset
        if (delta > 0 && items.isNotEmpty()) {
            pagerState.scrollToPage((pagerState.settledPage - delta).coerceIn(0, items.size - 1))
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        // Always composed: only `source` changes between clips, never the player instance.
        val onPlayerError: (Throwable) -> Unit = { current?.id?.let(viewModel::onStreamError) }
        val onPlayerReady: (Player) -> Unit = { player = it }
        val onFirstFrame: () -> Unit = { current?.id?.let { frameReadyFor = it } }
        val fill = Modifier.fillMaxSize()
        ShortsPlayer(source = source, onPlayerError, fill, onPlayerReady = onPlayerReady, onFirstFrame = onFirstFrame)

        val tapLabel =
            stringResource(if (chromeHidden) R.string.shorts_show_controls else R.string.shorts_hide_controls)
        if (items.isEmpty()) {
            LoadingOrError(state = state, onRetry = viewModel::refresh)
        } else {
            VerticalPager(
                state = pagerState,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = {
                                    if (chromeHidden) {
                                        chromeHidden = false
                                        pokeControls()
                                    } else {
                                        controlsVisible = !controlsVisible
                                        interactionTick += 1
                                    }
                                },
                            )
                        }
                        .semantics { contentDescription = tapLabel },
            ) { page ->
                Box(modifier = Modifier.fillMaxSize()) {
                    val short = items[page]
                    AnimatedVisibility(
                        visible = page != currentIndex || frameReadyFor != current?.id,
                        enter = fadeIn(animationSpec = tween(MotionSpec.TAB_TRANSITION_MS)),
                        exit = fadeOut(animationSpec = tween(MotionSpec.TAB_TRANSITION_MS)),
                    ) {
                        AsyncImage(
                            model = short.thumbnailUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }

        if (!chromeHidden) {
            if (loadMoreError != null && items.isNotEmpty()) {
                Row(
                    modifier =
                        Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 80.dp, start = 16.dp, end = 16.dp)
                            .background(Color.Black.copy(alpha = 0.78f))
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.error_load_more),
                        color = Color.White,
                        fontSize = 12.sp,
                    )
                    TextButton(onClick = viewModel::loadMore) {
                        Text(text = stringResource(R.string.retry), color = FTuberGreen)
                    }
                }
            } else if (!hasMore && items.isNotEmpty() && currentIndex >= items.lastIndex) {
                Row(
                    modifier =
                        Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 80.dp, start = 16.dp, end = 16.dp)
                            .background(Color.Black.copy(alpha = 0.78f))
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.shorts_end_of_feed),
                        color = Color.White,
                        fontSize = 12.sp,
                    )
                    TextButton(
                        onClick = {
                            viewModel.refresh()
                            scope.launch { pagerState.scrollToPage(0) }
                        },
                    ) {
                        Text(text = stringResource(R.string.shorts_refresh_feed), color = FTuberGreen)
                    }
                }
            }

            Row(
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.shorts_back),
                        tint = Color.White,
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium,
                    color = FTuberGreen,
                )
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = {
                        viewModel.refresh()
                        scope.launch { pagerState.scrollToPage(0) }
                    },
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.shorts_refresh),
                        tint = Color.White,
                    )
                }
                IconButton(
                    onClick = {
                        chromeHidden = true
                        controlsVisible = false
                    },
                ) {
                    Icon(
                        imageVector = Icons.Filled.VisibilityOff,
                        contentDescription = stringResource(R.string.shorts_hide_controls),
                        tint = Color.White,
                    )
                }
            }

            if (controlsVisible) {
                current?.let { short ->
                    val channelClick = {
                        currentEngagement?.channelId?.takeIf { it.isNotBlank() }?.let(onChannelClick)
                        pokeControls()
                    }
                    val shareLabel = stringResource(R.string.shorts_share)
                    val shareClick = {
                        val intent =
                            Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "https://www.youtube.com/shorts/${short.id}")
                            }
                        context.startActivity(Intent.createChooser(intent, shareLabel))
                        pokeControls()
                    }
                    val likeClick = {
                        pokeControls()
                        if (currentEngagement?.liked == true) {
                            viewModel.react(ReactionKind.REMOVE_LIKE)
                        } else {
                            viewModel.react(ReactionKind.LIKE)
                        }
                    }
                    val dislikeClick = {
                        pokeControls()
                        viewModel.react(ReactionKind.DISLIKE)
                    }

                    Column(
                        modifier =
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 8.dp, bottom = 112.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        RailAction(
                            icon = {
                                Icon(
                                    Icons.Filled.Audiotrack,
                                    contentDescription = stringResource(PlayerR.string.player_audio_track),
                                    tint = Color.White,
                                )
                            },
                            label = null,
                            onClick = {
                                pokeControls()
                                showAudioPicker = true
                            },
                        )
                        RailAction(
                            icon = {
                                Icon(
                                    Icons.Filled.HighQuality,
                                    contentDescription = stringResource(PlayerR.string.player_quality),
                                    tint = Color.White,
                                )
                            },
                            label = null,
                            onClick = {
                                pokeControls()
                                showQualityPicker = true
                            },
                        )
                        RailAction(
                            icon = {
                                Icon(
                                    Icons.Filled.ThumbUp,
                                    contentDescription = stringResource(R.string.shorts_like),
                                    tint = if (currentEngagement?.liked == true) FTuberGreen else Color.White,
                                )
                            },
                            label = currentEngagement?.likeCountText?.takeIf { it.isNotBlank() },
                            onClick = likeClick,
                        )
                        RailAction(
                            icon = {
                                Icon(
                                    Icons.Filled.ThumbDown,
                                    contentDescription = stringResource(R.string.shorts_dislike),
                                    tint = if (currentEngagement?.disliked == true) FTuberGreen else Color.White,
                                )
                            },
                            label = null,
                            onClick = dislikeClick,
                        )
                        RailAction(
                            icon = {
                                Icon(
                                    Icons.AutoMirrored.Filled.Comment,
                                    contentDescription = stringResource(R.string.shorts_comments),
                                    tint = Color.White,
                                )
                            },
                            label = currentEngagement?.commentCountText?.takeIf { it.isNotBlank() },
                            onClick = {
                                pokeControls()
                                // A stale reaction banner must not be mistaken for a comments failure.
                                viewModel.onActionErrorShown()
                                commentsTarget = current.id to currentEngagement?.commentParams.orEmpty()
                                showComments = true
                                onCommentsClick()
                            },
                        )
                        RailAction(
                            icon = {
                                Icon(
                                    Icons.Filled.Share,
                                    contentDescription = stringResource(R.string.shorts_share),
                                    tint = Color.White,
                                )
                            },
                            label = null,
                            onClick = shareClick,
                        )
                    }

                    Column(
                        modifier =
                            Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth(0.82f)
                                .padding(start = 16.dp, end = 8.dp, bottom = 56.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val avatarUrl = currentEngagement?.channelAvatarUrl.orEmpty()
                            if (avatarUrl.isNotBlank()) {
                                AsyncImage(
                                    model = avatarUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier =
                                        Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .clickable(onClick = channelClick),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.AccountCircle,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(36.dp).clickable(onClick = channelClick),
                                )
                            }
                            Spacer(Modifier.size(8.dp))
                            Text(
                                text = "@${short.channelName}",
                                color = FTuberGreen,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable(onClick = channelClick),
                            )
                            Spacer(Modifier.weight(1f))
                            if (currentEngagement?.channelId?.isNotBlank() == true) {
                                TextButton(
                                    onClick = {
                                        pokeControls()
                                        viewModel.toggleSubscribe()
                                    },
                                ) {
                                    Text(
                                        text =
                                            stringResource(
                                                if (currentEngagement.subscribed) {
                                                    R.string.shorts_unsubscribe
                                                } else {
                                                    R.string.shorts_subscribe
                                                },
                                            ),
                                        color = FTuberGreen,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = short.title,
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (currentDetails != null && source == null) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.watch_stream_unavailable),
                                color = Color.White,
                                fontSize = 12.sp,
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = { viewModel.retryStream(short.id) }) {
                                Text(stringResource(R.string.retry))
                            }
                        }
                    }

                    Slider(
                        value = positionMs.coerceAtMost(durationMs).toFloat(),
                        valueRange = 0f..durationMs.coerceAtLeast(1L).toFloat(),
                        onValueChange = { value ->
                            pokeControls()
                            positionMs = value.toLong()
                            player?.seekTo(value.toLong())
                        },
                        modifier =
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .height(16.dp),
                        colors =
                            SliderDefaults.colors(
                                thumbColor = FTuberGreen,
                                activeTrackColor = FTuberGreen,
                            ),
                    )
                }
            }

            actionError?.let { error ->
                val message =
                    when (error) {
                        ShortsActionError.SignInRequired -> stringResource(R.string.shorts_sign_in_required)
                        is ShortsActionError.Failed -> stringResource(R.string.shorts_action_failed)
                    }
                Row(
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(start = 16.dp, end = 16.dp, bottom = 72.dp)
                            .background(Color.Black.copy(alpha = 0.85f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = message,
                        color = Color.White,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = viewModel::onActionErrorShown) {
                        Text(text = stringResource(R.string.shorts_dismiss), color = FTuberGreen)
                    }
                }
            }

            if (showAudioPicker) {
                val audioTracks =
                    (resolvedDetails?.streams?.firstOrNull() as? PlaybackSource.Merged)?.audioTracks.orEmpty()
                ModalBottomSheet(onDismissRequest = { showAudioPicker = false }) {
                    AudioTrackSelector(
                        tracks = audioTracks,
                        selectedIndex = selectedAudioIndex,
                        onSelect = { index ->
                            selectedAudioIndex = index
                            showAudioPicker = false
                            pokeControls()
                        },
                    )
                }
            }

            if (showQualityPicker) {
                ModalBottomSheet(
                    onDismissRequest = { showQualityPicker = false },
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                ) {
                    QualitySelector(
                        selectedMaxHeight = selectedHeight,
                        onSelect = { height ->
                            selectedHeight = height
                            showQualityPicker = false
                            pokeControls()
                        },
                        showHigher = false,
                    )
                }
            }
        }

        // Drawn over the unchanged pager/player; no navigation route is pushed.
        // The frozen target is the normal path; the fallback guarantees a non-null
        // video id even if the feed changes while the sheet is being opened.
        if (showComments) {
            val (videoId, params) =
                commentsTarget ?: (current?.id to currentEngagement?.commentParams.orEmpty())
            if (videoId != null) {
                ShortsCommentsSheet(
                    videoId = videoId,
                    params = params,
                    onDismiss = { showComments = false },
                    onSignIn = onSignIn,
                )
            }
        }
    }
}

@Composable
private fun RailAction(
    icon: @Composable () -> Unit,
    label: String?,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(onClick = onClick, content = icon)
        if (label != null) {
            Text(text = label, color = Color.White, fontSize = 10.sp)
        }
    }
}

@Composable
private fun LoadingOrError(
    state: UiState<List<Short>>,
    onRetry: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when (state) {
            UiState.Loading -> CircularProgressIndicator(color = FTuberGreen)

            is UiState.Success -> {
                // A successful but empty feed is terminal until refresh, not a spinner.
                if (state.data.isEmpty()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(text = stringResource(R.string.shorts_empty), color = Color.White)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
                    }
                }
            }

            is UiState.Error -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = stringResource(R.string.error_load), color = Color.White)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
                }
            }
        }
    }
}

/** Reorders the resolved options so the picked one is handed to the player first. */
private fun VideoDetails.withSelection(
    maxHeight: Int?,
    audioIndex: Int,
): VideoDetails {
    val ordered =
        if (maxHeight == null) {
            streams
        } else {
            val match = streams.firstOrNull { it.sourceHeight == maxHeight }
            if (match == null) streams else listOf(match) + streams.filterNot { it === match }
        }
    val first = ordered.firstOrNull()
    val reorderedFirst =
        if (first is PlaybackSource.Merged && audioIndex in first.audioTracks.indices && audioIndex != 0) {
            first.copy(
                audioTracks =
                    listOf(first.audioTracks[audioIndex]) +
                        first.audioTracks.filterIndexed { index, _ -> index != audioIndex },
            )
        } else {
            first
        }
    return copy(streams = if (reorderedFirst == null) ordered else listOf(reorderedFirst) + ordered.drop(1))
}

private val PlaybackSource.sourceHeight: Int?
    get() =
        when (this) {
            is PlaybackSource.Progressive -> height
            is PlaybackSource.Merged -> height
            is PlaybackSource.Hls -> null
        }

private fun String.asShort(details: VideoDetails) =
    Short(
        id = this,
        title = details.video.title,
        channelName = details.video.channelName,
        thumbnailUrl = details.video.thumbnailUrl,
        durationMillis = details.video.durationMillis,
    )
