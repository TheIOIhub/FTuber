@file:Suppress("FunctionName")

package com.theioihub.ftuber.ui.shorts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil.compose.AsyncImage
import com.theioihub.ftuber.R
import com.theioihub.ftuber.domain.model.Comment
import com.theioihub.ftuber.domain.model.CommentsPage
import com.theioihub.ftuber.domain.repository.AccountRepository
import com.theioihub.ftuber.domain.repository.VideoRepository
import com.theioihub.ftuber.ui.common.AccountEmptyState
import com.theioihub.ftuber.ui.common.AccountErrorState
import com.theioihub.ftuber.ui.common.SignInPrompt
import com.theioihub.ftuber.ui.common.UiState
import com.theioihub.ftuber.ui.theme.FTuberGreen
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.delay

/**
 * Full-height comments overlay. It is composed above the Shorts content, so the
 * pager position and the single Media3 player behind it are never torn down.
 */
@Composable
internal fun ShortsCommentsSheet(
    videoId: String,
    params: String,
    onDismiss: () -> Unit,
    onSignIn: () -> Unit = {},
) {
    val context = LocalContext.current
    val entryPoint =
        remember {
            EntryPointAccessors.fromApplication(
                context.applicationContext,
                ShortsCommentsEntryPoint::class.java,
            )
        }
    val viewModel: ShortsCommentsViewModel =
        viewModel(
            key = "shorts-comments-$videoId",
            factory =
                viewModelFactory {
                    initializer {
                        ShortsCommentsViewModel(
                            videoId,
                            params,
                            entryPoint.videoRepository(),
                            entryPoint.accountRepository(),
                        )
                    }
                },
        )
    val state by viewModel.state.collectAsState()
    val signInRequired by viewModel.signInRequired.collectAsState()
    val postError by viewModel.postError.collectAsState()
    val loadMoreError by viewModel.loadMoreError.collectAsState()

    LaunchedEffect(Unit) { viewModel.load() }
    LaunchedEffect(signInRequired, postError) {
        if (signInRequired || postError != null) {
            delay(4000L)
            viewModel.onFeedbackShown()
        }
    }

    // Back dismisses the sheet first; the Shorts destination receives it only afterwards.
    BackHandler { onDismiss() }

    // A ModalBottomSheet opens a separate window. Media3's SurfaceView punches
    // through that window, so the sheet can be invisible even though it is
    // composed. Draw a scrim and the full-height panel in THIS composition,
    // above the player in the same window.
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.6f))
                .clickable(onClick = onDismiss),
    ) {
        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.surface)
                    // Consume taps over the panel so the pager below never sees them.
                    .clickable { }
                    .imePadding()
                    .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.shorts_comments),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.shorts_dismiss),
                    )
                }
            }
            HorizontalDivider()
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                when (val current = state) {
                    UiState.Loading ->
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = FTuberGreen)
                        }

                    is UiState.Error -> AccountErrorState(onRetry = viewModel::load)

                    is UiState.Success -> {
                        if (current.data.items.isEmpty()) {
                            AccountEmptyState(
                                message = stringResource(R.string.shorts_comments_empty),
                                onRetry = viewModel::load,
                            )
                        } else {
                            CommentsList(
                                state = current,
                                onLoadMore = viewModel::loadMore,
                                onReply = viewModel::postReply,
                            )
                        }
                    }
                }
            }
            if (loadMoreError != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.error_load_more),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = viewModel::loadMore) {
                        Text(text = stringResource(R.string.retry), color = FTuberGreen)
                    }
                }
            }
            if (signInRequired) {
                SignInPrompt(
                    message = stringResource(R.string.shorts_comments_sign_in_required),
                    onSignIn = onSignIn,
                )
            } else if (postError != null) {
                Text(
                    text = stringResource(R.string.shorts_comments_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
            CommentComposer(onPost = viewModel::post)
        }
    }
}

@Composable
private fun CommentsList(
    state: UiState.Success<CommentsPage>,
    onLoadMore: () -> Unit,
    onReply: (String, String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items = state.data.items, key = { it.id }) { comment ->
            CommentRow(comment = comment, onReply = onReply)
        }
        if (state.data.continuation != null) {
            item {
                TextButton(onClick = onLoadMore, enabled = !state.isRefreshing) {
                    Text(text = stringResource(R.string.load_more), color = FTuberGreen)
                }
            }
        }
    }
}

@Composable
private fun CommentRow(
    comment: Comment,
    onReply: (String, String) -> Unit,
) {
    var replyOpen by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (comment.authorAvatarUrl.isNotBlank()) {
                AsyncImage(
                    model = comment.authorAvatarUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(28.dp).clip(CircleShape),
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.AccountCircle,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(Modifier.size(8.dp))
            Text(
                text = comment.author,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(text = comment.publishedText, style = MaterialTheme.typography.labelSmall)
        }
        Text(text = comment.text, style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (comment.likeCountText.isNotBlank()) {
                Text(text = comment.likeCountText, style = MaterialTheme.typography.labelSmall)
            }
            Spacer(Modifier.weight(1f))
            if (!comment.createReplyParams.isNullOrBlank()) {
                TextButton(onClick = { replyOpen = !replyOpen }) {
                    Text(text = stringResource(R.string.shorts_comments_reply), color = FTuberGreen)
                }
            }
        }
        if (replyOpen) {
            ReplyComposer(
                onSend = { text ->
                    onReply(comment.id, text)
                    replyOpen = false
                },
                onCancel = { replyOpen = false },
            )
        }
    }
}

@Composable
private fun ReplyComposer(
    onSend: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text(stringResource(R.string.shorts_comments_hint)) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = {
                onSend(text)
                text = ""
            },
            enabled = text.isNotBlank(),
        ) {
            Text(text = stringResource(R.string.shorts_comments_send), color = FTuberGreen)
        }
        TextButton(onClick = onCancel) {
            Text(text = stringResource(R.string.cancel))
        }
    }
}

@Composable
private fun CommentComposer(onPost: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text(stringResource(R.string.shorts_comments_hint)) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        Button(
            onClick = {
                onPost(text)
                text = ""
            },
            enabled = text.isNotBlank(),
        ) {
            Text(text = stringResource(R.string.shorts_comments_send))
        }
    }
}

/** Repositories are supplied here instead of via assisted-injection plumbing. */
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface ShortsCommentsEntryPoint {
    fun videoRepository(): VideoRepository

    fun accountRepository(): AccountRepository
}
