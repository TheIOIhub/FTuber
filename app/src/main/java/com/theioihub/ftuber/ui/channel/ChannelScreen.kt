@file:Suppress("FunctionName")

package com.theioihub.ftuber.ui.channel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.theioihub.ftuber.R
import com.theioihub.ftuber.domain.model.ChannelDetails
import com.theioihub.ftuber.domain.model.ChannelInfo
import com.theioihub.ftuber.ui.common.UiState
import com.theioihub.ftuber.ui.home.VideoCard
import com.theioihub.ftuber.ui.theme.FTuberSurfaceMuted

/** Public channel reached from a video's author row. No sign-in is required. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChannelScreen(
    channelId: String,
    onBack: () -> Unit,
    onVideoClick: (String) -> Unit,
) {
    val viewModel: ChannelViewModel = hiltViewModel()
    val state by viewModel.state.collectAsState()
    val loadMoreError by viewModel.loadMoreError.collectAsState()

    LaunchedEffect(channelId) { viewModel.load(channelId) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text =
                            (state as? UiState.Success)?.data?.info?.name?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.channel_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.channel_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        when (val current = state) {
            UiState.Loading ->
                Box(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            is UiState.Error ->
                Column(
                    modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(R.string.error_load))
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { viewModel.load(channelId) }) {
                        Text(stringResource(R.string.retry))
                    }
                }
            is UiState.Success ->
                ChannelContent(
                    details = current.data,
                    isRefreshing = current.isRefreshing,
                    loadMoreError = loadMoreError,
                    padding = padding,
                    onLoadMore = viewModel::loadMore,
                    onRetryLoadMore = viewModel::retryLoadMore,
                    onVideoClick = onVideoClick,
                )
        }
    }
}

@Composable
private fun ChannelContent(
    details: ChannelDetails,
    isRefreshing: Boolean,
    loadMoreError: Throwable?,
    padding: PaddingValues,
    onLoadMore: () -> Unit,
    onRetryLoadMore: () -> Unit,
    onVideoClick: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = padding,
    ) {
        item {
            ChannelHeader(info = details.info)
            Text(
                text = stringResource(R.string.channel_uploads),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(8.dp))
        }
        if (details.videos.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.channel_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
        items(details.videos, key = { it.id }) { video ->
            VideoCard(
                video = video,
                onClick = { onVideoClick(video.id) },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        item {
            when {
                loadMoreError != null -> {
                    Text(
                        text = stringResource(R.string.error_load_more),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(onClick = onRetryLoadMore) {
                        Text(stringResource(R.string.retry))
                    }
                }
                details.continuation != null -> {
                    if (isRefreshing) {
                        CircularProgressIndicator()
                    } else {
                        OutlinedButton(
                            onClick = onLoadMore,
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                        ) {
                            Text(stringResource(R.string.load_more))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelHeader(info: ChannelInfo) {
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = info.avatarUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(FTuberSurfaceMuted),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = info.name.ifBlank { stringResource(R.string.channel_title) },
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text =
                        info.subscriberCountText?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.channel_subscribers_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        val description =
            info.description?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.channel_description_unavailable)
        Text(text = description, style = MaterialTheme.typography.bodyMedium)
    }
}
