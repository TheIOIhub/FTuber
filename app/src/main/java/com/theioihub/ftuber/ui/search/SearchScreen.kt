@file:Suppress("FunctionName")

package com.theioihub.ftuber.ui.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.theioihub.ftuber.R
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.ui.common.AccountEmptyState
import com.theioihub.ftuber.ui.common.AccountErrorState
import com.theioihub.ftuber.ui.common.UiState
import com.theioihub.ftuber.ui.home.VideoCard

/** Search is reached from Home, so it owns a back action instead of a tab. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchScreen(
    onBack: () -> Unit,
    onVideoClick: (String) -> Unit,
) {
    val viewModel: SearchViewModel = hiltViewModel()
    val query by viewModel.query.collectAsState()
    val state by viewModel.state.collectAsState()
    val suggestions by viewModel.suggestions.collectAsState()
    val history by viewModel.history.collectAsState()
    val showThumbnails by viewModel.showThumbnails.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.search)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.search_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            OutlinedTextField(
                value = query,
                onValueChange = viewModel::onQueryChange,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                singleLine = true,
                placeholder = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Filled.Clear,
                                contentDescription = stringResource(R.string.search_clear_query),
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { viewModel.submit(query) }),
            )

            when {
                query.isBlank() -> {
                    HistoryList(
                        entries = history,
                        onPick = viewModel::submit,
                        onClear = viewModel::clearHistory,
                    )
                }
                suggestions.isNotEmpty() -> {
                    SuggestionList(entries = suggestions, onPick = viewModel::submit)
                }
                else -> {
                    SearchResults(
                        state = state,
                        showThumbnails = showThumbnails,
                        onRetry = viewModel::refresh,
                        onLoadMore = viewModel::loadMore,
                    ) {
                        onVideoClick(it)
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryList(
    entries: List<String>,
    onPick: (String) -> Unit,
    onClear: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.search_history),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f),
        )
        if (entries.isNotEmpty()) {
            TextButton(onClick = onClear) {
                Text(stringResource(R.string.search_clear_history))
            }
        }
    }
    if (entries.isEmpty()) {
        Text(
            text = stringResource(R.string.search_history_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
    ) {
        items(entries, key = { it }) { query ->
            QueryRow(text = query, isHistory = true, onClick = { onPick(query) })
        }
    }
}

@Composable
private fun SuggestionList(
    entries: List<String>,
    onPick: (String) -> Unit,
) {
    Text(
        text = stringResource(R.string.search_suggestions),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
    ) {
        items(entries, key = { it }) { suggestion ->
            QueryRow(text = suggestion, isHistory = false, onClick = { onPick(suggestion) })
        }
    }
}

@Composable
private fun QueryRow(
    text: String,
    isHistory: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isHistory) {
            Icon(
                imageVector = Icons.Filled.History,
                contentDescription = null,
                modifier = Modifier.padding(end = 12.dp),
            )
        }
        Text(text = text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SearchResults(
    state: UiState<FeedPage>,
    showThumbnails: Boolean,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onVideoClick: (String) -> Unit,
) {
    AnimatedVisibility(visible = state is UiState.Success && state.isRefreshing) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
    }
    when (state) {
        UiState.Loading -> Unit
        is UiState.Success -> {
            if (state.data.items.isEmpty()) {
                AccountEmptyState(stringResource(R.string.search_empty), onRetry)
                return
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(state.data.items, key = { it.id }) { video ->
                    VideoCard(video = video, onClick = { onVideoClick(video.id) }, showThumbnail = showThumbnails)
                }
                if (state.data.continuation != null) {
                    item {
                        Button(onClick = onLoadMore, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.load_more))
                        }
                    }
                }
            }
        }
        is UiState.Error -> AccountErrorState(onRetry)
    }
}
