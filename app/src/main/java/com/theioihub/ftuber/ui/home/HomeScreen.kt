@file:Suppress("FunctionName")

package com.theioihub.ftuber.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import com.theioihub.ftuber.domain.model.HomeCategory
import com.theioihub.ftuber.domain.model.Short
import com.theioihub.ftuber.ui.common.Feedback
import com.theioihub.ftuber.ui.common.UiState
import com.theioihub.ftuber.ui.theme.FTuberGreen

@Composable
internal fun HomeScreen(
    onVideoClick: (String) -> Unit,
    onShortClick: (String) -> Unit,
    onNotifications: () -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: HomeViewModel = hiltViewModel()
    val uiState by viewModel.state.collectAsState()
    val selectedCategory by viewModel.category.collectAsState()
    val shorts by viewModel.shorts.collectAsState()
    val positions by viewModel.positions.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val loadFailedText = stringResource(R.string.error_load)
    val loadMoreFailedText = stringResource(R.string.error_load_more)

    LaunchedEffect(Unit) {
        viewModel.feedback.collect { feedback ->
            snackbarHostState.showSnackbar(
                when (feedback) {
                    Feedback.LoadFailed -> loadFailedText
                    Feedback.LoadMoreFailed -> loadMoreFailedText
                },
            )
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            HomeTopBar(
                onNotifications = onNotifications,
                onRefresh = viewModel::refresh,
                onSearch = onSearch,
            )
            CategoryChips(selected = selectedCategory) { category -> viewModel.select(category) }
            when (val state = uiState) {
                UiState.Loading -> FeedSkeleton()
                is UiState.Success -> {
                    if (state.isRefreshing) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
                    }
                    if (state.data.items.isEmpty()) {
                        EmptyState(onRetry = viewModel::refresh)
                        return@Column
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(state.data.items, key = { it.id }) { video ->
                            VideoCard(
                                video = video,
                                onClick = { onVideoClick(video.id) },
                                positionMs = positions[video.id],
                            )
                        }
                        if (shorts.isNotEmpty()) {
                            item {
                                ShortsShelf(shorts = shorts, onShortClick = onShortClick)
                            }
                        }
                        if (state.data.continuation != null && !state.isRefreshing) {
                            item {
                                Button(onClick = viewModel::loadMore, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.load_more))
                                }
                            }
                        }
                    }
                }
                is UiState.Error -> ErrorState(onRetry = viewModel::refresh)
            }
        }
    }
}

@Composable
private fun HomeTopBar(
    onNotifications: () -> Unit,
    onRefresh: () -> Unit,
    onSearch: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.displayLarge,
            color = FTuberGreen,
        )
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onRefresh) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = stringResource(R.string.home_refresh),
            )
        }
        IconButton(onClick = onNotifications) {
            Icon(
                imageVector = Icons.Filled.NotificationsNone,
                contentDescription = stringResource(R.string.notifications),
            )
        }
        IconButton(onClick = onSearch, enabled = true) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = stringResource(R.string.search),
            )
        }
        Box(
            modifier =
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
        )
    }
}

@Composable
private fun CategoryChips(
    selected: HomeCategory,
    onSelect: (HomeCategory) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HomeCategory.entries.forEach { category ->
            FilterChip(
                selected = category == selected,
                onClick = { onSelect(category) },
                label = { Text(categoryLabel(category)) },
                colors =
                    FilterChipDefaults.filterChipColors(
                        selectedContainerColor = FTuberGreen.copy(alpha = 0.18f),
                        selectedLabelColor = FTuberGreen,
                    ),
            )
        }
    }
}

@Composable
private fun categoryLabel(category: HomeCategory): String =
    when (category) {
        HomeCategory.FOR_YOU -> stringResource(R.string.category_for_you)
        HomeCategory.MUSIC -> stringResource(R.string.category_music)
        HomeCategory.GAMING -> stringResource(R.string.category_gaming)
        HomeCategory.MOVIES -> stringResource(R.string.category_movies)
        HomeCategory.SPORTS -> stringResource(R.string.category_sports)
        HomeCategory.NEWS -> stringResource(R.string.category_news)
        HomeCategory.TECHNOLOGY -> stringResource(R.string.category_technology)
    }

@Composable
private fun FeedSkeleton() {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        VideoSkeleton()
        VideoSkeleton()
        VideoSkeleton()
    }
}

@Composable
private fun ErrorState(onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.error_load),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(12.dp))
        Button(onClick = onRetry) {
            Text(stringResource(R.string.retry))
        }
    }
}

@Composable
private fun EmptyState(onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.home_empty),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(12.dp))
        Button(onClick = onRetry) {
            Text(stringResource(R.string.retry))
        }
    }
}

@Composable
private fun ShortsShelf(
    shorts: List<Short>,
    onShortClick: (String) -> Unit,
) {
    Column {
        Text(
            text = stringResource(R.string.shorts_shelf),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            shorts.forEach { short ->
                Column(
                    modifier =
                        Modifier
                            .width(104.dp)
                            .clickable { onShortClick(short.id) },
                ) {
                    AsyncImage(
                        model = short.thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(9f / 16f)
                                .clip(RoundedCornerShape(8.dp)),
                    )
                    Text(
                        text = short.title,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
