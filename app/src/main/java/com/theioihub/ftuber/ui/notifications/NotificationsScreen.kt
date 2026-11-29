@file:Suppress("FunctionName")

package com.theioihub.ftuber.ui.notifications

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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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

/** Notifications is opened from the Home bell; empty and error both offer Retry. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NotificationsScreen(
    onSignIn: () -> Unit,
    onVideoClick: (String) -> Unit,
    onBack: () -> Unit,
) {
    val viewModel: NotificationsViewModel = hiltViewModel()
    val state by viewModel.state.collectAsState()
    val needsSignIn by viewModel.needsSignIn.collectAsState()

    LaunchedEffect(Unit) { viewModel.load() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.notifications)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.shorts_back))
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::refresh) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.shorts_refresh),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            if (needsSignIn) {
                SignInPrompt(stringResource(R.string.sign_in_required_notifications), onSignIn)
            }
            when (val current = state) {
                UiState.Loading -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
                is UiState.Success -> {
                    if (current.data.isEmpty()) {
                        AccountEmptyState(stringResource(R.string.notifications_empty), viewModel::refresh)
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            items(current.data, key = { it.id }) { video ->
                                VideoCard(video = video, onClick = { onVideoClick(video.id) })
                            }
                        }
                    }
                }
                is UiState.Error -> AccountErrorState(viewModel::refresh)
            }
        }
    }
}
