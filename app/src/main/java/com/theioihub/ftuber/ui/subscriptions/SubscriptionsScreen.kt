@file:Suppress("FunctionName")

package com.theioihub.ftuber.ui.subscriptions

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.theioihub.ftuber.R
import com.theioihub.ftuber.ui.common.AccountEmptyState
import com.theioihub.ftuber.ui.common.AccountErrorState
import com.theioihub.ftuber.ui.common.SignInPrompt
import com.theioihub.ftuber.ui.common.UiState
import com.theioihub.ftuber.ui.home.VideoCard

/** Subscriptions is a bottom tab; the feed is a two-column paged grid. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SubscriptionsScreen(
    onSignIn: () -> Unit,
    onVideoClick: (String) -> Unit,
) {
    val viewModel: SubscriptionsViewModel = hiltViewModel()
    val state by viewModel.state.collectAsState()
    val needsSignIn by viewModel.needsSignIn.collectAsState()

    LaunchedEffect(Unit) { viewModel.load() }

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.tab_subscriptions)) }) },
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            if (needsSignIn) {
                SignInPrompt(stringResource(R.string.sign_in_required_subscriptions), onSignIn)
            }
            when (val current = state) {
                UiState.Loading -> Unit
                is UiState.Success -> {
                    if (current.isRefreshing) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
                    }
                    if (current.data.items.isEmpty()) {
                        AccountEmptyState(stringResource(R.string.subscriptions_empty), viewModel::refresh)
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            items(current.data.items, key = { it.id }) { video ->
                                VideoCard(
                                    video = video,
                                    onClick = { onVideoClick(video.id) },
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                            }
                            if (current.data.continuation != null && !current.isRefreshing) {
                                item(span = { GridItemSpan(2) }) {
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
