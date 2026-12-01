package com.theioihub.ftuber.ui.shorts

import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.model.Account
import com.theioihub.ftuber.domain.model.AccountState
import com.theioihub.ftuber.domain.model.Comment
import com.theioihub.ftuber.domain.model.CommentsPage
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.domain.model.HomeCategory
import com.theioihub.ftuber.domain.model.ShortsPage
import com.theioihub.ftuber.domain.model.Video
import com.theioihub.ftuber.domain.model.VideoDetails
import com.theioihub.ftuber.domain.repository.VideoRepository
import com.theioihub.ftuber.ui.common.UiState
import com.theioihub.ftuber.ui.testing.FakeAccounts
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class ShortsCommentsViewModelTest {
    @get:Rule
    val mainDispatcher = ShortsMainDispatcherRule()

    @Test
    fun comments_loadsFirstPage() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeCommentsRepository(
                    pages = mutableListOf(CommentsPage(listOf(comment("c1"), comment("c2")), "c2")),
                )
            val viewModel = ShortsCommentsViewModel("v1", "comment-v1", repo, FakeAccounts())

            viewModel.load()
            advanceUntilIdle()

            val state = viewModel.state.value as UiState.Success
            assertEquals(listOf(comment("c1"), comment("c2")), state.data.items)
            assertEquals(listOf(Triple("v1", null, "comment-v1")), repo.commentsCalls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun comments_loadMoreAppendsDeduped() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeCommentsRepository(
                    pages =
                        mutableListOf(
                            CommentsPage(listOf(comment("c1"), comment("c2")), "c2"),
                            CommentsPage(listOf(comment("c2"), comment("c3")), null),
                        ),
                )
            val viewModel = ShortsCommentsViewModel("v1", "comment-v1", repo, FakeAccounts())

            viewModel.load()
            advanceUntilIdle()
            viewModel.loadMore()
            advanceUntilIdle()

            val state = viewModel.state.value as UiState.Success
            assertEquals(listOf(comment("c1"), comment("c2"), comment("c3")), state.data.items)
            assertEquals("c2", repo.commentsCalls[1].second)
            assertFalse(state.isRefreshing)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun comments_emptyShowsDedicatedMessage() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeCommentsRepository(pages = mutableListOf(CommentsPage(emptyList(), null)))
            val viewModel = ShortsCommentsViewModel("v1", "comment-v1", repo, FakeAccounts())

            viewModel.load()
            advanceUntilIdle()

            val state = viewModel.state.value as UiState.Success
            assertTrue(state.data.items.isEmpty())
            val root = File(System.getProperty("ftuber.root") ?: ".")
            val sheet = File(root, "app/src/main/java/com/theioihub/ftuber/ui/shorts/ShortsCommentsSheet.kt").readText()
            assertTrue("sheet must render a dedicated empty message", sheet.contains("R.string.shorts_comments_empty"))
            listOf("values", "values-en").forEach { locale ->
                val strings = File(root, "app/src/main/res/$locale/strings.xml").readText()
                assertTrue("$locale must define the empty message", strings.contains("name=\"shorts_comments_empty\""))
            }
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun comments_blankParamsStillFetchByVideoIdAndShowEmptyState() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeCommentsRepository(pages = mutableListOf(CommentsPage(emptyList(), null)))
            // Signed-out baseline: no engagement params, but reading is public.
            val viewModel = ShortsCommentsViewModel("v1", "", repo, FakeAccounts(AccountState.SignedOut))

            viewModel.load()
            advanceUntilIdle()

            assertEquals(listOf(Triple("v1", null, "")), repo.commentsCalls)
            val state = viewModel.state.value as UiState.Success
            assertTrue(state.data.items.isEmpty())
            assertFalse("no write must be attempted while signed out", viewModel.signInRequired.value)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun signedOut_postCommentShowsSignInHint() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeCommentsRepository(pages = mutableListOf(CommentsPage(listOf(comment("c1")), null)))
            val viewModel =
                ShortsCommentsViewModel("v1", "comment-v1", repo, FakeAccounts(AccountState.SignedOut))

            viewModel.post("a comment")
            advanceUntilIdle()

            assertTrue(viewModel.signInRequired.value)
            assertEquals(emptyList<Pair<String, String>>(), repo.postCommentCalls)
            assertEquals(emptyList<Pair<String, String>>(), repo.postReplyCalls)
            assertTrue(viewModel.state.value is UiState.Loading)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun postReply_usesReplyParams() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeCommentsRepository(
                    pages =
                        mutableListOf(
                            CommentsPage(listOf(comment("c1", "READ-c1", "ACTION-c1")), null),
                        ),
                )
            val viewModel =
                ShortsCommentsViewModel(
                    "v1",
                    "comment-v1",
                    repo,
                    FakeAccounts(AccountState.SignedIn(Account("Власник", null, null))),
                )

            viewModel.load()
            advanceUntilIdle()
            viewModel.postReply("c1", "a reply")
            advanceUntilIdle()

            // The read token must never be sent to the create-reply action endpoint.
            assertEquals(listOf("a reply" to "ACTION-c1"), repo.postReplyCalls)
            assertFalse(viewModel.signInRequired.value)
            viewModel.viewModelScope.cancel()
        }

    private fun comment(
        id: String,
        replyContinuation: String? = null,
        createReplyParams: String? = null,
    ) = Comment(
        id = id,
        author = "Author-$id",
        text = "Text-$id",
        replyContinuation = replyContinuation,
        createReplyParams = createReplyParams,
    )

    private class FakeCommentsRepository(
        private val pages: MutableList<CommentsPage>,
    ) : VideoRepository {
        val commentsCalls = mutableListOf<Triple<String, String?, String>>()
        val postCommentCalls = mutableListOf<Pair<String, String>>()
        val postReplyCalls = mutableListOf<Pair<String, String>>()

        override suspend fun home(
            category: HomeCategory,
            continuation: String?,
        ): Result<FeedPage> = Result.success(FeedPage(emptyList(), null))

        override suspend fun shorts(continuation: String?): Result<ShortsPage> = Result.success(ShortsPage(emptyList(), null))

        override suspend fun videoDetails(
            videoId: String,
            maxHeight: Int?,
        ): Result<VideoDetails> = Result.failure(UnsupportedOperationException())

        override suspend fun accountHistory(continuation: String?): Result<FeedPage> = Result.success(FeedPage(emptyList(), null))

        override suspend fun subscriptions(continuation: String?): Result<FeedPage> = Result.success(FeedPage(emptyList(), null))

        override suspend fun notifications(): Result<List<Video>> = Result.success(emptyList())

        override suspend fun comments(
            videoId: String,
            continuation: String?,
            params: String,
        ): Result<CommentsPage> {
            commentsCalls += Triple(videoId, continuation, params)
            val page = if (pages.size == 1) pages.first() else pages.removeAt(0)
            return Result.success(page)
        }

        override suspend fun postComment(
            text: String,
            params: String,
        ): Result<Unit> {
            postCommentCalls += text to params
            return Result.success(Unit)
        }

        override suspend fun postReply(
            text: String,
            params: String,
        ): Result<Unit> {
            postReplyCalls += text to params
            return Result.success(Unit)
        }
    }
}
