@file:Suppress("FunctionName")

package com.theioihub.ftuber.ui.history

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.theioihub.ftuber.R
import com.theioihub.ftuber.ui.common.AccountEmptyState
import com.theioihub.ftuber.ui.common.AccountErrorState
import com.theioihub.ftuber.ui.common.Feedback
import com.theioihub.ftuber.ui.common.SignInPrompt
import com.theioihub.ftuber.ui.common.UiState
import com.theioihub.ftuber.ui.home.VideoCard
import com.theioihub.ftuber.ui.theme.FTuberGreen

/** History is reached from Profile, so it owns a back action instead of a tab. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistoryScreen(
    onSignIn: () -> Unit,
    onVideoClick: (String) -> Unit,
    onBack: () -> Unit,
) {
    val viewModel: HistoryViewModel = hiltViewModel()
    val state by viewModel.state.collectAsState()
    val useRemote by viewModel.useRemoteHistory.collectAsState()
    val needsSignIn by viewModel.needsSignIn.collectAsState()
    val remoteFallback by viewModel.remoteFallback.collectAsState()
    val positions by viewModel.positions.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val loadFailedText = stringResource(R.string.error_load)
    val loadMoreFailedText = stringResource(R.string.error_load_more)

    LaunchedEffect(Unit) { viewModel.load() }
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
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.history_title))
                        if (useRemote) {
                            Text(
                                text = stringResource(R.string.history_youtube_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.shorts_back))
                    }
                },
                actions = {
                    FilterChip(
                        selected = useRemote,
                        onClick = { viewModel.setUseRemoteHistory(!useRemote) },
                        label = {
                            Text(
                                stringResource(
                                    if (useRemote) R.string.history_remote_source else R.string.history_local_source,
                                ),
                            )
                        },
                        colors =
                            FilterChipDefaults.filterChipColors(
                                selectedContainerColor = FTuberGreen.copy(alpha = 0.18f),
                                selectedLabelColor = FTuberGreen,
                            ),
                    )
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            if (needsSignIn) {
                SignInPrompt(stringResource(R.string.sign_in_required_history), onSignIn)
            }
            if (remoteFallback) {
                Text(
                    text = stringResource(R.string.history_fallback),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            when (val current = state) {
                UiState.Loading -> Unit
                is UiState.Success -> {
                    if (current.isRefreshing) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
                    }
                    if (current.data.items.isEmpty()) {
                        AccountEmptyState(stringResource(R.string.history_empty), viewModel::refresh)
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            items(current.data.items, key = { it.id }) { video ->
                                VideoCard(
                                    video = video,
                                    onClick = { onVideoClick(video.id) },
                                    positionMs = positions[video.id],
                                )
                            }
                            if (current.data.continuation != null && !current.isRefreshing) {
                                item {
                                    Button(onClick = viewModel::loadMore, modifier = Modifier.fillMaxWidth()) {
                                        Text(stringResource(R.string.load_more))
                                    }
                                }
                            }
                        }
                    }
                }
                is UiState.Error -> AccountErrorState(viewModel::refresh)
            }
        }
    }
}
