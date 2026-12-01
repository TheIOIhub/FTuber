@file:Suppress("FunctionName")

package com.theioihub.ftuber.ui.shorts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.theioihub.ftuber.R
import com.theioihub.ftuber.domain.model.Short
import com.theioihub.ftuber.domain.model.VideoDetails
import com.theioihub.ftuber.player.ShortsPlayer
import com.theioihub.ftuber.ui.common.UiState
import com.theioihub.ftuber.ui.theme.FTuberGreen
import com.theioihub.ftuber.ui.theme.MotionSpec
import kotlinx.coroutines.launch

/**
 * Immersive Shorts tab. One [ShortsPlayer] lives behind a transparent vertical
 * pager, so every page is a different clip but Media3 is never recreated.
 */
@Composable
internal fun ShortsScreen(
    initialVideoId: String? = null,
    onBack: () -> Unit,
) {
    val viewModel: ShortsViewModel = hiltViewModel()
    val state by viewModel.state.collectAsState()
    val streams by viewModel.streams.collectAsState()
    val loadMoreError by viewModel.loadMoreError.collectAsState()
    val scope = rememberCoroutineScope()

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
    val currentDetails = current?.id?.let { streams[it] }
    val source = currentDetails?.streams?.firstOrNull()
    var frameReadyFor by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { viewModel.load() }
    LaunchedEffect(initialVideoId) {
        if (initialVideoId != null) viewModel.resolve(initialVideoId)
    }
    LaunchedEffect(activeId) {
        activeId?.let(viewModel::resolve)
    }
    LaunchedEffect(activeIndex, items) {
        viewModel.prefetch((activeIndex - 1..activeIndex + 1).mapNotNull { items.getOrNull(it)?.id })
    }
    LaunchedEffect(current?.id, source) {
        frameReadyFor = null
    }
    // "Swipeless" continuation: fetch more before the user reaches the end.
    LaunchedEffect(currentIndex, items.size) {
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

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        // Always composed: only `source` changes between clips, never the player instance.
        ShortsPlayer(source = source, modifier = Modifier.fillMaxSize(), onError = {
            current?.id?.let(viewModel::onStreamError)
        }, onFirstFrame = {
            current?.id?.let { frameReadyFor = it }
        })

        if (items.isEmpty()) {
            LoadingOrError(state = state, onRetry = viewModel::refresh)
        } else {
            VerticalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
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
        }

        current?.let { short ->
            Column(
                modifier =
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(0.82f)
                        .padding(horizontal = 16.dp, vertical = 24.dp),
            ) {
                Text(
                    text = "@${short.channelName}",
                    color = FTuberGreen,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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

private fun String.asShort(details: VideoDetails) =
    Short(
        id = this,
        title = details.video.title,
        channelName = details.video.channelName,
        thumbnailUrl = details.video.thumbnailUrl,
        durationMillis = details.video.durationMillis,
    )
