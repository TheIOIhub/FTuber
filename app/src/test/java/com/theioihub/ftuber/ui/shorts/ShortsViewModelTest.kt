package com.theioihub.ftuber.ui.shorts

import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.model.Account
import com.theioihub.ftuber.domain.model.AccountState
import com.theioihub.ftuber.domain.model.AppSettings
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.domain.model.HomeCategory
import com.theioihub.ftuber.domain.model.ReactionKind
import com.theioihub.ftuber.domain.model.Short
import com.theioihub.ftuber.domain.model.ShortEngagement
import com.theioihub.ftuber.domain.model.ShortsPage
import com.theioihub.ftuber.domain.model.Video
import com.theioihub.ftuber.domain.model.VideoDetails
import com.theioihub.ftuber.domain.repository.SettingsRepository
import com.theioihub.ftuber.domain.repository.VideoRepository
import com.theioihub.ftuber.ui.common.UiState
import com.theioihub.ftuber.ui.testing.FakeAccounts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class ShortsViewModelTest {
    @get:Rule
    val mainDispatcher = ShortsMainDispatcherRule()

    @Test
    fun load_emitsFirstPage() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("a"), short("b")), "c1")),
                )
            val viewModel = ShortsViewModel(repo, FakeAccounts(), FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()

            assertEquals(listOf(short("a"), short("b")), (viewModel.state.value as UiState.Success).data)
            assertEquals(1, repo.refreshCalls.size)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun loadMore_appendsDedupedPage() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideoRepository(
                    shortsPages =
                        mutableListOf(
                            ShortsPage(listOf(short("a"), short("b")), "c1"),
                            ShortsPage(listOf(short("b"), short("c"), short("d")), null),
                        ),
                )
            val viewModel = ShortsViewModel(repo, FakeAccounts(), FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()
            viewModel.loadMore()
            advanceUntilIdle()

            val state = viewModel.state.value as UiState.Success
            assertEquals(listOf(short("a"), short("b"), short("c"), short("d")), state.data)
            assertEquals(listOf<String?>("c1"), repo.shortsCalls)
            assertEquals(null, viewModel.loadMoreError.value)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun refresh_loadsFreshClipsInsteadOfReshufflingTheOldFeed() =
        runTest(mainDispatcher.dispatcher) {
            val initial = listOf(short("a"), short("b"))
            val fresh = listOf(short("x"), short("y"), short("z"))
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(emptyList(), null)),
                    refreshPages = mutableListOf(ShortsPage(initial, "c1"), ShortsPage(fresh, null)),
                )
            val viewModel = ShortsViewModel(repo, FakeAccounts(), FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()
            assertEquals(initial, (viewModel.state.value as UiState.Success).data)

            viewModel.refresh()
            advanceUntilIdle()

            assertEquals(fresh, (viewModel.state.value as UiState.Success).data)
            assertEquals(2, repo.refreshCalls.size)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun loadMore_failureSurfacesErrorAndKeepsItems() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("a")), "c1"), ShortsPage(emptyList(), null)),
                    shortsFailAt = 1,
                )
            val viewModel = ShortsViewModel(repo, FakeAccounts(), FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()
            val before = (viewModel.state.value as UiState.Success).data

            viewModel.loadMore()
            advanceUntilIdle()

            val after = viewModel.state.value as UiState.Success
            assertEquals(before, after.data)
            assertFalse(after.isRefreshing)
            assertEquals("boom", viewModel.loadMoreError.value?.message)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun refresh_cancelsInFlightResolutions() =
        runTest(mainDispatcher.dispatcher) {
            val gate = CompletableDeferred<VideoDetails>()
            var cancellations = 0
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("a")), null)),
                    videoDetailsResult = { id ->
                        try {
                            Result.success(gate.await())
                        } catch (cancelled: CancellationException) {
                            cancellations += 1
                            throw cancelled
                        }
                    },
                )
            val viewModel = ShortsViewModel(repo, FakeAccounts(), FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()
            viewModel.resolve("a")
            advanceUntilIdle()
            assertEquals(1, repo.videoDetailsCalls)

            viewModel.refresh()
            advanceUntilIdle()
            gate.complete(details("a"))
            advanceUntilIdle()

            assertEquals(emptyMap<String, VideoDetails?>(), viewModel.streams.value)
            assertTrue(cancellations >= 1)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun refresh_generationGuardDropsLateResolution() =
        runTest(mainDispatcher.dispatcher) {
            val gate = CompletableDeferred<VideoDetails>()
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("a")), null)),
                    videoDetailsResult = { withContext(NonCancellable) { Result.success(gate.await()) } },
                )
            val viewModel = ShortsViewModel(repo, FakeAccounts(), FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()
            viewModel.resolve("a")
            advanceUntilIdle()

            viewModel.refresh()
            advanceUntilIdle()
            gate.complete(details("a"))
            advanceUntilIdle()
            assertEquals(emptyMap<String, VideoDetails?>(), viewModel.streams.value)

            // A fresh resolve after refresh is allowed and publishes normally.
            viewModel.resolve("a")
            advanceUntilIdle()
            assertEquals(details("a"), viewModel.streams.value["a"])
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun mediaUrlError_marksClipForRetryAndRetryStreamResolvesItAgain() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("a")), null)),
                )
            val viewModel = ShortsViewModel(repo, FakeAccounts(), FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()
            viewModel.resolve("a")
            advanceUntilIdle()
            assertEquals(details("a"), viewModel.streams.value["a"])

            // Media3 reports a failed URL; the screen clears that clip's resolved
            // stream so its own retry affordance can be shown.
            viewModel.onStreamError("a")
            advanceUntilIdle()
            assertTrue(viewModel.streams.value.containsKey("a"))
            assertEquals(null, viewModel.streams.value["a"])

            viewModel.retryStream("a")
            advanceUntilIdle()

            assertEquals(details("a"), viewModel.streams.value["a"])
            assertEquals(2, repo.videoDetailsCalls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun refresh_keepsTheFreshFeedOrderAndAppendsItsContinuation() =
        runTest(mainDispatcher.dispatcher) {
            val fresh = listOf(short("c"), short("b"), short("a"))
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("d")), null)),
                    refreshPages = mutableListOf(ShortsPage(fresh, "fresh-c"), ShortsPage(fresh, "fresh-c")),
                )
            val viewModel = ShortsViewModel(repo, FakeAccounts(), FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()
            viewModel.refresh()
            advanceUntilIdle()

            // No rotation: the order returned by the fresh feed is preserved.
            assertEquals(fresh, (viewModel.state.value as UiState.Success).data)

            // A continuation page after a refresh is appended, never reshuffled.
            viewModel.loadMore()
            advanceUntilIdle()
            assertEquals(
                listOf(short("c"), short("b"), short("a"), short("d")),
                (viewModel.state.value as UiState.Success).data,
            )
            assertEquals(listOf<String?>("fresh-c"), repo.shortsCalls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun settingsFlowUpdatesShortsCap() =
        runTest(mainDispatcher.dispatcher) {
            val settings = FakeSettingsRepository(AppSettings(shortsMaxHeight = 360))
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("a"), short("b")), null)),
                )
            val viewModel = ShortsViewModel(repo, FakeAccounts(), settings)
            viewModel.load()
            advanceUntilIdle()

            viewModel.resolve("a")
            advanceUntilIdle()
            assertEquals(360, repo.detailCaps.last())

            settings.emit(AppSettings(shortsMaxHeight = 720))
            viewModel.resolve("b")
            advanceUntilIdle()

            assertEquals(listOf(360, 720), repo.detailCaps)
            assertEquals(720, repo.settingsCalls.last().shortsMaxHeight)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun meteredShortsCapClampsToMobileLimit() =
        runTest(mainDispatcher.dispatcher) {
            val settings = FakeSettingsRepository(AppSettings(shortsMaxHeight = 1080, mobileDataLimit = "480"))
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("a")), null)),
                )
            val viewModel = ShortsViewModel(repo, FakeAccounts(), settings, isNetworkMetered = { true })
            viewModel.load()
            advanceUntilIdle()

            viewModel.resolve("a")
            advanceUntilIdle()

            assertEquals(listOf(480), repo.detailCaps)
            assertEquals(settings.latest, repo.settingsCalls.last())
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun ageRestrictedShortIsNotPublishedAsPlayable() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("a")), null)),
                    videoDetailsResult = { Result.success(details(it).copy(ageRestricted = true)) },
                )
            val viewModel = ShortsViewModel(repo, FakeAccounts(), FakeSettingsRepository())
            viewModel.load()
            advanceUntilIdle()

            viewModel.resolve("a")
            advanceUntilIdle()

            assertTrue("an age-restricted clip must not be played", viewModel.streams.value.containsKey("a"))
            assertEquals(null, viewModel.streams.value["a"])
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun onPageChanged_trimsOldItemsAndPublishesOffset() =
        runTest(mainDispatcher.dispatcher) {
            val items = (0 until 85).map { short("s$it") }
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(items, "c1")),
                )
            val viewModel = ShortsViewModel(repo, FakeAccounts(), FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()
            assertEquals(85, (viewModel.state.value as UiState.Success).data.size)
            assertEquals(0, viewModel.indexOffset.value)

            viewModel.onPageChanged(60)
            advanceUntilIdle()

            val state = viewModel.state.value as UiState.Success
            assertEquals(45, state.data.size)
            assertEquals(items.drop(40), state.data)
            assertEquals(40, viewModel.indexOffset.value)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun shortsResolution_skipsRelatedFetch() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideoRepository(shortsPages = mutableListOf(ShortsPage(listOf(short("a")), null)))
            val viewModel = ShortsViewModel(repo, FakeAccounts(), FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()
            viewModel.resolve("a")
            advanceUntilIdle()

            assertEquals(listOf(false), repo.includeRelatedFlags)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun trim_neverProducesNegativeOffset() =
        runTest(mainDispatcher.dispatcher) {
            val items = (0 until 85).map { short("s$it") }
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(items, "c1")),
                )
            val viewModel = ShortsViewModel(repo, FakeAccounts(), FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()

            viewModel.onPageChanged(2)
            advanceUntilIdle()

            val state = viewModel.state.value as UiState.Success
            assertEquals(85, state.data.size)
            assertEquals(items.first(), state.data.first())
            assertEquals(0, viewModel.indexOffset.value)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun trim_dropsStreamsForRemovedIds() =
        runTest(mainDispatcher.dispatcher) {
            val items = (0 until 85).map { short("s$it") }
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(items, null)),
                )
            val viewModel = ShortsViewModel(repo, FakeAccounts(), FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()
            listOf("s0", "s1", "s39", "s60").forEach { viewModel.resolve(it) }
            advanceUntilIdle()
            assertTrue(viewModel.streams.value.keys.containsAll(listOf("s0", "s1", "s39", "s60")))

            viewModel.onPageChanged(60)
            advanceUntilIdle()

            val streams = viewModel.streams.value
            assertFalse(streams.containsKey("s0"))
            assertFalse(streams.containsKey("s1"))
            assertFalse(streams.containsKey("s39"))
            assertTrue(streams.containsKey("s60"))
            assertEquals(40, viewModel.indexOffset.value)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun rapidPageChanges_areDebounced() =
        runTest(mainDispatcher.dispatcher) {
            val items = (0 until 85).map { short("s$it") }
            val repo =
                FakeVideoRepository(
                    shortsPages =
                        mutableListOf(
                            ShortsPage(items, "c1"),
                            ShortsPage(listOf(short("s85"), short("s86")), null),
                        ),
                )
            val viewModel = ShortsViewModel(repo, FakeAccounts(), FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()

            viewModel.onPageChanged(82)
            viewModel.onPageChanged(83)
            advanceUntilIdle()

            assertEquals(40, viewModel.indexOffset.value)
            assertEquals(47, (viewModel.state.value as UiState.Success).data.size)
            assertEquals(listOf<String?>("c1"), repo.shortsCalls)
            assertEquals(1, repo.videoDetailsCalls)
            assertTrue(viewModel.streams.value.containsKey("s82"))
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun prefetch_dedupesAndCapsRepeatedPageEvents() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideoRepository(
                    shortsPages =
                        mutableListOf(ShortsPage(listOf(short("a"), short("b"), short("c"), short("d")), null)),
                )
            val viewModel = ShortsViewModel(repo, FakeAccounts(), FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()
            viewModel.prefetch(listOf("a", "b", "c"))
            advanceUntilIdle()
            assertEquals(3, repo.videoDetailsCalls)
            viewModel.prefetch(listOf("a", "b", "c"))
            advanceUntilIdle()
            assertEquals(3, repo.videoDetailsCalls)
            assertTrue(viewModel.streams.value.keys.containsAll(listOf("a", "b", "c")))
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun loadMore_prefetchesThreeItemsEarly() =
        runTest(mainDispatcher.dispatcher) {
            val items = (0 until 10).map { short("s$it") }
            val repo =
                FakeVideoRepository(
                    shortsPages =
                        mutableListOf(
                            ShortsPage(items, "c1"),
                            ShortsPage(listOf(short("s10")), null),
                        ),
                )
            val viewModel = ShortsViewModel(repo, FakeAccounts(), FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()

            viewModel.onPageChanged(items.size - ShortsViewModel.PREFETCH_MARGIN)
            advanceUntilIdle()

            assertEquals(listOf<String?>("c1"), repo.shortsCalls)
            assertEquals(0, viewModel.indexOffset.value)

            // One step earlier must not spend a continuation request.
            val earlyRepo =
                FakeVideoRepository(
                    shortsPages =
                        mutableListOf(
                            ShortsPage(items, "c1"),
                            ShortsPage(listOf(short("s10")), null),
                        ),
                )
            val earlyViewModel = ShortsViewModel(earlyRepo, FakeAccounts(), FakeSettingsRepository())
            earlyViewModel.load()
            advanceUntilIdle()
            earlyViewModel.onPageChanged(items.size - ShortsViewModel.PREFETCH_MARGIN - 1)
            advanceUntilIdle()
            assertTrue(earlyRepo.shortsCalls.isEmpty())
            viewModel.viewModelScope.cancel()
            earlyViewModel.viewModelScope.cancel()
        }

    @Test
    fun signedIn_resolvesAuthenticatedEngagementForCurrentClipOnly() =
        runTest(mainDispatcher.dispatcher) {
            val accounts = FakeAccounts(AccountState.SignedIn(Account("Власник", null, null)))
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("a"), short("b"), short("c")), null)),
                    videoDetailsResult = { Result.success(details(it).copy(engagement = engagement(it))) },
                    engagementResult = { Result.success(engagement(it).copy(liked = true)) },
                )
            val viewModel = ShortsViewModel(repo, accounts, FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()
            viewModel.onPageChanged(1)
            advanceUntilIdle()

            // Only the settled clip is read with the account; its neighbours stay public.
            assertEquals(listOf("b"), repo.engagementCalls)
            assertEquals(listOf("test-token"), repo.engagementTokens)
            assertTrue(viewModel.engagement.value["b"]?.liked == true)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun prefetch_capsConcurrentResolutionsToTwo() =
        runTest(mainDispatcher.dispatcher) {
            val gates =
                mapOf(
                    "a" to CompletableDeferred<VideoDetails>(),
                    "b" to CompletableDeferred<VideoDetails>(),
                    "c" to CompletableDeferred<VideoDetails>(),
                )
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("a"), short("b"), short("c")), null)),
                    videoDetailsResult = { id -> Result.success(gates.getValue(id).await()) },
                )
            val viewModel = ShortsViewModel(repo, FakeAccounts(), FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()
            viewModel.prefetch(listOf("a", "b", "c"))
            advanceUntilIdle()
            assertEquals(2, repo.videoDetailsCalls)
            gates.getValue("a").complete(details("a"))
            gates.getValue("b").complete(details("b"))
            advanceUntilIdle()
            assertEquals(3, repo.videoDetailsCalls)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun signedOut_reactionDoesNotCallRepositoryAction() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("a")), null)),
                    videoDetailsResult = { Result.success(details(it).copy(engagement = engagement(it))) },
                )
            val viewModel = ShortsViewModel(repo, FakeAccounts(AccountState.SignedOut), FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()
            viewModel.resolve("a")
            advanceUntilIdle()
            val before = viewModel.engagement.value

            viewModel.react(ReactionKind.LIKE)
            advanceUntilIdle()

            assertEquals(emptyList<ReactionCall>(), repo.reactCalls)
            assertEquals(before, viewModel.engagement.value)
            assertEquals(ShortsActionError.SignInRequired, viewModel.actionError.value)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun failedReactionKeepsPreviousEngagement() =
        runTest(mainDispatcher.dispatcher) {
            val accounts = FakeAccounts(AccountState.SignedIn(Account("Власник", null, null)))
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("a")), null)),
                    videoDetailsResult = { Result.success(details(it).copy(engagement = engagement(it))) },
                    reactResult = { Result.failure(IOException("boom")) },
                )
            val viewModel = ShortsViewModel(repo, accounts, FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()
            viewModel.resolve("a")
            advanceUntilIdle()
            val before = viewModel.engagement.value

            viewModel.react(ReactionKind.LIKE)
            advanceUntilIdle()

            assertEquals(before, viewModel.engagement.value)
            assertEquals(1, repo.reactCalls.size)
            assertTrue(viewModel.actionError.value is ShortsActionError.Failed)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun successfulReactionFlipsLikedAndSwapsParams() =
        runTest(mainDispatcher.dispatcher) {
            val accounts = FakeAccounts(AccountState.SignedIn(Account("Власник", null, null)))
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("a")), null)),
                    videoDetailsResult = { Result.success(details(it).copy(engagement = engagement(it))) },
                )
            val viewModel = ShortsViewModel(repo, accounts, FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()
            viewModel.resolve("a")
            advanceUntilIdle()

            viewModel.react(ReactionKind.LIKE)
            advanceUntilIdle()

            assertTrue(viewModel.engagement.value["a"]?.liked == true)
            assertEquals(
                listOf(ReactionCall("a", ReactionKind.LIKE, "like-a")),
                repo.reactCalls,
            )

            // The inverse action now consumes the inverse params from the same map entry.
            viewModel.react(ReactionKind.REMOVE_LIKE)
            advanceUntilIdle()

            assertEquals(false, viewModel.engagement.value["a"]?.liked)
            assertEquals(
                listOf(
                    ReactionCall("a", ReactionKind.LIKE, "like-a"),
                    ReactionCall("a", ReactionKind.REMOVE_LIKE, "unlike-a"),
                ),
                repo.reactCalls,
            )
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun toggleSubscribe_usesParamsMatchingCurrentState() =
        runTest(mainDispatcher.dispatcher) {
            val accounts = FakeAccounts(AccountState.SignedIn(Account("Власник", null, null)))
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("a")), null)),
                    videoDetailsResult = { Result.success(details(it).copy(engagement = engagement(it))) },
                )
            val viewModel = ShortsViewModel(repo, accounts, FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()
            viewModel.resolve("a")
            advanceUntilIdle()

            viewModel.toggleSubscribe()
            advanceUntilIdle()

            assertEquals(listOf("ch-a" to "subscribe-a"), repo.subscribeCalls)
            assertTrue(viewModel.engagement.value["a"]?.subscribed == true)

            viewModel.toggleSubscribe()
            advanceUntilIdle()

            assertEquals(
                listOf("ch-a" to "subscribe-a", "ch-a" to "unsubscribe-a"),
                repo.subscribeCalls,
            )
            assertEquals(false, viewModel.engagement.value["a"]?.subscribed)
            viewModel.viewModelScope.cancel()
        }

    private fun engagement(videoId: String) =
        ShortEngagement(
            likeCountText = "10",
            commentCountText = "2",
            likeParams = "like-$videoId",
            removeLikeParams = "unlike-$videoId",
            dislikeParams = "dislike-$videoId",
            commentParams = "comment-$videoId",
            subscribeParams = "subscribe-$videoId",
            unsubscribeParams = "unsubscribe-$videoId",
            channelId = "ch-$videoId",
        )

    private data class ReactionCall(
        val videoId: String,
        val kind: ReactionKind,
        val params: String,
    )

    @Test
    fun prefetch_afterRefresh_dropsOldGeneration() =
        runTest(mainDispatcher.dispatcher) {
            val gate = CompletableDeferred<VideoDetails>()
            val repo =
                FakeVideoRepository(
                    shortsPages = mutableListOf(ShortsPage(listOf(short("a"), short("b")), null)),
                    videoDetailsResult = { withContext(NonCancellable) { Result.success(gate.await()) } },
                )
            val viewModel = ShortsViewModel(repo, FakeAccounts(), FakeSettingsRepository())

            viewModel.load()
            advanceUntilIdle()
            viewModel.prefetch(listOf("a", "b"))
            advanceUntilIdle()
            viewModel.refresh()
            advanceUntilIdle()
            gate.complete(details("a"))
            advanceUntilIdle()

            assertEquals(emptyMap<String, VideoDetails?>(), viewModel.streams.value)
            viewModel.viewModelScope.cancel()
        }

    private fun short(id: String) =
        Short(
            id = id,
            title = "Title-$id",
            channelName = "Channel-$id",
            thumbnailUrl = "https://example.test/$id.jpg",
            durationMillis = 15_000L,
        )

    private fun details(videoId: String) =
        VideoDetails(
            video =
                Video(
                    id = videoId,
                    title = "Title-$videoId",
                    channelId = "ch-$videoId",
                    channelName = "Channel-$videoId",
                    channelAvatarUrl = "",
                    durationMillis = 15_000L,
                    viewCountText = "",
                    publishedText = "",
                    isLive = false,
                    thumbnailUrl = "https://example.test/$videoId.jpg",
                ),
            description = "",
            streams = emptyList(),
            related = emptyList(),
        )

    private class FakeSettingsRepository(initial: AppSettings = AppSettings()) : SettingsRepository {
        private val flow = MutableStateFlow(initial)
        override val settings: Flow<AppSettings> = flow

        val latest: AppSettings
            get() = flow.value

        fun emit(value: AppSettings) {
            flow.value = value
        }

        override suspend fun update(transform: (AppSettings) -> AppSettings) {
            flow.value = transform(flow.value)
        }

        override suspend fun clearCachedMetadata() = Unit

        override suspend fun clearWatchHistory() = Unit

        override suspend fun clearPlaybackPositions() = Unit

        override suspend fun clearSearchHistory() = Unit
    }

    private class FakeVideoRepository(
        private val shortsPages: MutableList<ShortsPage>,
        private val shortsFailAt: Int? = null,
        private val videoDetailsResult: suspend (String) -> Result<VideoDetails> = {
            Result.success(fakeDetails(it))
        },
        private val repeatedFirstPage: ShortsPage? = null,
        private val refreshPage: ShortsPage? = null,
        private val refreshPages: MutableList<ShortsPage>? = null,
        private val engagementResult: (String) -> Result<ShortEngagement> = { Result.success(ShortEngagement()) },
        private val reactResult: () -> Result<Unit> = { Result.success(Unit) },
    ) : VideoRepository {
        val shortsCalls = mutableListOf<String?>()
        val refreshCalls = mutableListOf<Unit>()
        val videoDetailsCalls: Int
            get() = detailsCalls.size
        val detailCaps = mutableListOf<Int?>()
        val settingsCalls = mutableListOf<AppSettings>()
        val engagementCalls = mutableListOf<String>()
        val engagementTokens = mutableListOf<String>()
        val reactCalls = mutableListOf<ReactionCall>()
        val subscribeCalls = mutableListOf<Pair<String, String>>()
        val includeRelatedFlags = mutableListOf<Boolean>()
        private val detailsCalls = mutableListOf<String>()

        override suspend fun home(
            category: HomeCategory,
            continuation: String?,
        ): Result<FeedPage> = Result.success(FeedPage(emptyList(), null))

        override suspend fun shorts(continuation: String?): Result<ShortsPage> {
            shortsCalls += continuation
            if (shortsCalls.size == shortsFailAt) return Result.failure(IOException("boom"))
            if (continuation == null && repeatedFirstPage != null) return Result.success(repeatedFirstPage)
            val page = if (shortsPages.size == 1) shortsPages.first() else shortsPages.removeAt(0)
            return Result.success(page)
        }

        override suspend fun shortsRefresh(): Result<ShortsPage> {
            refreshCalls += Unit
            if (!refreshPages.isNullOrEmpty()) {
                val page = if (refreshPages.size == 1) refreshPages.first() else refreshPages.removeAt(0)
                return Result.success(page)
            }
            if (refreshPage != null) return Result.success(refreshPage)
            val page = if (shortsPages.size == 1) shortsPages.first() else shortsPages.removeAt(0)
            return Result.success(page)
        }

        override suspend fun videoDetails(
            videoId: String,
            maxHeight: Int?,
        ): Result<VideoDetails> {
            detailsCalls += videoId
            return videoDetailsResult(videoId)
        }

        override suspend fun videoDetails(
            videoId: String,
            maxHeight: Int?,
            settings: AppSettings,
        ): Result<VideoDetails> {
            detailCaps += maxHeight
            settingsCalls += settings
            return videoDetails(videoId, maxHeight)
        }

        override suspend fun videoDetails(
            videoId: String,
            maxHeight: Int?,
            settings: AppSettings,
            includeRelated: Boolean,
        ): Result<VideoDetails> {
            includeRelatedFlags += includeRelated
            return videoDetails(videoId, maxHeight, settings)
        }

        override suspend fun accountHistory(continuation: String?): Result<FeedPage> = Result.success(FeedPage(emptyList(), null))

        override suspend fun subscriptions(continuation: String?): Result<FeedPage> = Result.success(FeedPage(emptyList(), null))

        override suspend fun notifications(): Result<List<Video>> = Result.success(emptyList())

        override suspend fun engagement(
            videoId: String,
            accessToken: String,
        ): Result<ShortEngagement> {
            engagementCalls += videoId
            engagementTokens += accessToken
            return engagementResult(videoId)
        }

        override suspend fun react(
            videoId: String,
            kind: ReactionKind,
            params: String,
        ): Result<Unit> {
            reactCalls += ReactionCall(videoId, kind, params)
            return reactResult()
        }

        override suspend fun subscribe(
            channelId: String,
            params: String,
        ): Result<Unit> {
            subscribeCalls += channelId to params
            return Result.success(Unit)
        }

        companion object {
            private fun fakeDetails(videoId: String) =
                VideoDetails(
                    video =
                        Video(
                            id = videoId,
                            title = "Title-$videoId",
                            channelId = "ch-$videoId",
                            channelName = "Channel-$videoId",
                            channelAvatarUrl = "",
                            durationMillis = 15_000L,
                            viewCountText = "",
                            publishedText = "",
                            isLive = false,
                            thumbnailUrl = "https://example.test/$videoId.jpg",
                        ),
                    description = "",
                    streams = emptyList(),
                    related = emptyList(),
                )
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ShortsMainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}
