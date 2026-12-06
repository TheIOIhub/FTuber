package com.theioihub.ftuber.data.repository

import android.util.Log
import com.theioihub.ftuber.data.network.AccountUnauthorizedException
import com.theioihub.ftuber.data.network.InnerTubeClient
import com.theioihub.ftuber.data.parser.RendererParser
import com.theioihub.ftuber.domain.model.AppSettings
import com.theioihub.ftuber.domain.model.ChannelDetails
import com.theioihub.ftuber.domain.model.CommentsPage
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.domain.model.HomeCategory
import com.theioihub.ftuber.domain.model.ReactionKind
import com.theioihub.ftuber.domain.model.Short
import com.theioihub.ftuber.domain.model.ShortEngagement
import com.theioihub.ftuber.domain.model.ShortsPage
import com.theioihub.ftuber.domain.model.Video
import com.theioihub.ftuber.domain.model.VideoDetails
import com.theioihub.ftuber.domain.repository.AccountRepository
import com.theioihub.ftuber.domain.repository.VideoRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/** Typed local failure: no Bearer token was resolved, so no action request was sent. */
class SignInRequiredException : IllegalStateException("Sign-in is required for this action")

/**
 * Reads YouTube data through the direct InnerTube transport only.
 *
 * Stream URLs are short-lived and are never cached or persisted here: every
 * [videoDetails] call asks the client for a fresh player response, retrying
 * once when the first response is rejected (HTTP 403 / [IOException]). There is
 * no player state to invalidate — the retry itself fetches a signed URL anew.
 */
class VideoRepositoryImpl(
    private val client: InnerTubeClient,
    private val accounts: AccountRepository,
    private val parser: RendererParser = RendererParser,
    shortsQueries: List<String> = DEFAULT_SHORTS_SEARCH_QUERIES,
) : VideoRepository {
    /** Sticky for the session: a rejected FEshorts browse stays rejected. */
    private var shortsUseSearch = false

    /** Session query order; shuffled by default so different sessions get different mixes. */
    private val shortsQueries = shortsQueries.ifEmpty { DEFAULT_SHORTS_SEARCH_QUERIES }.toMutableList()

    /** Cursor over [shortsQueries] for mixed search batches. */
    private var shortsQueryCursor = 0

    /** Ids already shown in this session; used to avoid repeats. */
    private val seenShortIds = LinkedHashSet<String>()
    private var shortsSeenFilteredCount = 0
    private var shortsEmptyBatchCount = 0
    private var shortsRefreshCount = 0

    override suspend fun home(
        category: HomeCategory,
        continuation: String?,
    ): Result<FeedPage> =
        result {
            val page =
                if (category == HomeCategory.FOR_YOU) {
                    parser.parseHome(client.browse(FOR_YOU_BROWSE_ID, continuation))
                } else {
                    parser.parseSearch(client.search(searchQuery(category), continuation))
                }
            page.copy(items = page.items.distinctBy { it.id })
        }

    override suspend fun shorts(continuation: String?): Result<ShortsPage> =
        result {
            if (continuation.isNullOrBlank()) shortsUseSearch = false
            var currentContinuation = continuation
            var attempts = 0
            var lastPage = ShortsPage(emptyList(), null)
            while (attempts < MAX_SHORTS_SKIP_ATTEMPTS) {
                attempts += 1
                val page = fetchShortsPage(currentContinuation)
                val fresh = page.items.filterFreshShorts()
                lastPage = page.copy(items = fresh)
                if (fresh.isNotEmpty() || page.continuation.isNullOrBlank()) break
                if (page.continuation == currentContinuation) break
                currentContinuation = page.continuation
            }
            lastPage
        }

    /**
     * Manual refresh bypasses FEshorts and returns a mixed batch from multiple
     * search queries. Already-seen ids are filtered out; if a batch is empty the
     * next queries are tried so refresh keeps bringing new clips.
     */
    override suspend fun shortsRefresh(): Result<ShortsPage> =
        result {
            shortsRefreshCount += 1
            shortsUseSearch = true
            var batch = ShortsPage(emptyList(), null)
            for (attempt in 0 until shortsQueries.size.coerceAtLeast(1)) {
                val candidate = fetchMixedSearchBatch(shortsQueryCursor)
                shortsQueryCursor = nextBatchCursor(shortsQueryCursor)
                val fresh = candidate.items.filterFreshShorts()
                if (fresh.isNotEmpty()) {
                    batch = candidate.copy(items = fresh)
                    break
                }
                shortsEmptyBatchCount += 1
            }
            if (batch.items.isEmpty()) {
                // Exhausted current cycle: reshuffle queries and allow seen ids to be rediscovered.
                shortsQueries.shuffle()
                shortsQueryCursor = 0
                seenShortIds.clear()
                val candidate = fetchMixedSearchBatch(shortsQueryCursor)
                shortsQueryCursor = nextBatchCursor(shortsQueryCursor)
                batch = candidate.copy(items = candidate.items.distinctBy { it.id })
                seenShortIds.addAll(batch.items.map { it.id })
                trimSeenShortIds()
            }
            runCatching {
                Log.d(
                    "FTuberShorts",
                    "refresh#$shortsRefreshCount items=${batch.items.size} seenFiltered=$shortsSeenFilteredCount emptyBatches=$shortsEmptyBatchCount seenIds=${seenShortIds.size}",
                )
            }
            batch
        }

    /** Legacy callers keep their signature and get the default format preferences. */
    override suspend fun videoDetails(
        videoId: String,
        maxHeight: Int?,
    ): Result<VideoDetails> = videoDetails(videoId, maxHeight, AppSettings())

    override suspend fun videoDetails(
        videoId: String,
        maxHeight: Int?,
        settings: AppSettings,
    ): Result<VideoDetails> = videoDetails(videoId, maxHeight, settings, includeRelated = true)

    override suspend fun videoDetails(
        videoId: String,
        maxHeight: Int?,
        settings: AppSettings,
        includeRelated: Boolean,
    ): Result<VideoDetails> =
        result {
            val json = freshPlayer(videoId)
            // The parser owns stream ranking and keeps every audio track available.
            val details =
                parser.playback(
                    json,
                    maxHeight,
                    settings.videoFormat,
                    settings.audioFormat,
                    settings.preferredOriginalAudio,
                )
            // One next response feeds both the related shelf and the engagement fallback
            // when the caller requests related items.
            val next = if (includeRelated) nextForDetails(videoId) else null
            val engagement = parser.parseEngagement(json, next ?: JSONObject())
            details.copy(
                related =
                    if (includeRelated) {
                        (details.related + next?.let(parser::parseRelated).orEmpty()).distinctBy { it.id }
                    } else {
                        details.related
                    },
                engagement = engagement.takeUnless { it == ShortEngagement() },
            )
        }

    override suspend fun search(
        query: String,
        continuation: String?,
    ): Result<FeedPage> =
        result {
            val page = parser.search(client.search(query, continuation))
            page.copy(items = page.items.distinctBy { it.id })
        }

    override suspend fun suggestions(query: String): Result<List<String>> =
        result {
            parser.suggestions(client.search(query))
        }

    override suspend fun accountHistory(continuation: String?): Result<FeedPage> =
        result {
            val page =
                parser.parseAccountFeed(browseAccountWithRefresh(HISTORY_BROWSE_ID, continuation))
            page.copy(items = page.items.distinctBy { it.id })
        }

    override suspend fun subscriptions(continuation: String?): Result<FeedPage> =
        result {
            val page =
                parser.parseAccountFeed(browseAccountWithRefresh(SUBSCRIPTIONS_BROWSE_ID, continuation))
            page.copy(items = page.items.distinctBy { it.id })
        }

    override suspend fun notifications(): Result<List<Video>> =
        result {
            parser.parseNotifications(browseAccountWithRefresh(NOTIFICATIONS_BROWSE_ID))
        }

    /** Public channel reads use the same unauthenticated browse transport as feeds. */
    override suspend fun channel(
        channelId: String,
        continuation: String?,
    ): Result<ChannelDetails> =
        result {
            val details = parser.parseChannel(client.browse(channelId, continuation))
            details.copy(
                info = details.info.copy(id = channelId.ifBlank { details.info.id }),
                videos = details.videos.distinctBy { it.id },
            )
        }

    /** Signed-in read: both responses carry the Bearer token; public reads are never used. */
    override suspend fun engagement(
        videoId: String,
        accessToken: String,
    ): Result<ShortEngagement> =
        result {
            if (accessToken.isBlank()) throw SignInRequiredException()
            val (player, next) =
                withTokenRefresh(accessToken) { token ->
                    client.playerAuthenticated(videoId, token) to client.nextAuthenticated(videoId, token)
                }
            parser.parseEngagement(player, next)
        }

    override suspend fun react(
        videoId: String,
        kind: ReactionKind,
        params: String,
    ): Result<Unit> =
        result {
            val endpoint =
                when (kind) {
                    ReactionKind.LIKE -> LIKE_ENDPOINT
                    ReactionKind.REMOVE_LIKE -> REMOVE_LIKE_ENDPOINT
                    ReactionKind.DISLIKE -> DISLIKE_ENDPOINT
                }
            val body =
                JSONObject()
                    .put("target", JSONObject().put("videoId", videoId))
                    .put("params", params)
            actionWithRefresh(endpoint, body)
        }

    override suspend fun subscribe(
        channelId: String,
        params: String,
    ): Result<Unit> =
        result {
            actionWithRefresh(
                SUBSCRIBE_ENDPOINT,
                JSONObject()
                    .put("channelIds", JSONArray().put(channelId))
                    .put("params", params),
            )
        }

    /**
     * The clip's `commentParams` is the InnerTube continuation token that opens
     * its comment thread. Reads stay public; only the create params are used by
     * the write methods.
     */
    override suspend fun comments(
        videoId: String,
        continuation: String?,
        params: String,
    ): Result<CommentsPage> =
        result {
            val token = continuation?.takeIf { it.isNotBlank() } ?: params.takeIf { it.isNotBlank() }
            if (token != null) return@result parser.parseComments(client.next(videoId, token))
            val first = client.next(videoId, null)
            val discovered = parser.parseCommentsContinuation(first)
            val parsed = parser.parseComments(first)
            if (parsed.items.isNotEmpty() || discovered.isNullOrBlank()) {
                parsed
            } else {
                parser.parseComments(client.next(videoId, discovered))
            }
        }

    override suspend fun postComment(
        text: String,
        params: String,
    ): Result<Unit> =
        result {
            actionWithRefresh(
                CREATE_COMMENT_ENDPOINT,
                JSONObject().put("commentText", text).put("createCommentParams", params),
            )
        }

    override suspend fun postReply(
        text: String,
        params: String,
    ): Result<Unit> =
        result {
            actionWithRefresh(
                CREATE_REPLY_ENDPOINT,
                JSONObject().put("commentText", text).put("createReplyParams", params),
            )
        }

    /** Resolve the Bearer token first; a missing token must never cause a network call. */
    private suspend fun accountToken(): String =
        accounts.accessToken()
            .getOrElse { throw it }
            .takeIf { it.isNotBlank() }
            ?: throw SignInRequiredException()

    /** An early 401 forces one invalidate and one retry; a second 401 propagates. */
    private suspend fun <T> withTokenRefresh(
        accessToken: String,
        call: suspend (String) -> T,
    ): T =
        try {
            call(accessToken)
        } catch (unauthorized: AccountUnauthorizedException) {
            val fresh = accounts.invalidateAccessToken().getOrElse { throw it }
            call(fresh)
        }

    private suspend fun actionWithRefresh(
        endpoint: String,
        body: JSONObject,
    ) {
        withTokenRefresh(accountToken()) { token -> client.action(endpoint, body, token) }
    }

    /**
     * An early 401 means the token was revoked before its local expiry. Force one
     * refresh and retry this read once with the new token. A failed refresh (e.g.
     * invalid_grant) propagates through the existing signed-out path; a second 401
     * is not retried.
     */
    private suspend fun browseAccountWithRefresh(
        browseId: String,
        continuation: String? = null,
    ): JSONObject = withTokenRefresh(accountToken()) { token -> client.browseAccount(browseId, token, continuation) }

    private suspend fun <T> result(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        }

    private suspend fun fetchShortsPage(continuation: String?): ShortsPage {
        if (!continuation.isNullOrBlank() && continuation.startsWith(SHORTS_SEARCH_PAGE_PREFIX)) {
            val batchIndex =
                continuation.removePrefix(SHORTS_SEARCH_PAGE_PREFIX).toIntOrNull()?.coerceAtLeast(0) ?: 0
            return fetchMixedSearchBatch(batchIndex)
        }

        if (shortsUseSearch) {
            val page = fetchMixedSearchBatch(shortsQueryCursor)
            shortsQueryCursor = nextBatchCursor(shortsQueryCursor)
            return page
        }

        return try {
            val token = accounts.accessToken().getOrNull()?.takeIf { it.isNotBlank() }
            val json =
                if (token != null && continuation.isNullOrBlank()) {
                    runCatching { client.browseAccount(SHORTS_BROWSE_ID, token) }
                        .getOrElse { client.browse(SHORTS_BROWSE_ID, continuation) }
                } else {
                    client.browse(SHORTS_BROWSE_ID, continuation)
                }
            parser.parseShorts(json)
        } catch (failure: IOException) {
            // Some installs reject FEshorts outright; the same direct
            // youtubei search endpoint still returns short clips.
            shortsUseSearch = true
            val page = fetchMixedSearchBatch(shortsQueryCursor)
            shortsQueryCursor = nextBatchCursor(shortsQueryCursor)
            page
        }
    }

    private fun nextBatchCursor(current: Int): Int =
        (current + SHORTS_REFRESH_BATCH_QUERIES).mod(shortsQueries.size.coerceAtLeast(1))

    /**
     * Builds one mixed batch from several search queries. This gives breadth and
     * diversity instead of walking a single query deeply. Continuation advances to
     * the next batch cursor.
     */
    private suspend fun fetchMixedSearchBatch(batchIndex: Int): ShortsPage {
        val queries = shortsQueries
        if (queries.isEmpty()) return ShortsPage(emptyList(), null)

        val start = batchIndex.mod(queries.size)
        val batchSize = SHORTS_REFRESH_BATCH_QUERIES.coerceAtMost(queries.size)
        val picked = (0 until batchSize).map { offset -> queries[(start + offset).mod(queries.size)] }

        val items =
            coroutineScope {
                picked
                    .map { query -> async { parser.parseShorts(client.search(query, null)).items } }
                    .awaitAll()
                    .flatten()
                    .distinctBy { it.id }
            }

        val nextCursor = (start + batchSize).mod(queries.size)
        // Stop after one full cycle through the query pool unless a future refresh
        // resets/reshuffles; continuation still allows another pass through pool.
        val continuation = "$SHORTS_SEARCH_PAGE_PREFIX$nextCursor"
        return ShortsPage(items = items, continuation = continuation)
    }

    private fun List<Short>.filterFreshShorts(): List<Short> {
        val fresh = ArrayList<Short>(size)
        for (item in this) {
            if (rememberSeenShort(item.id)) fresh += item else shortsSeenFilteredCount++
        }
        return fresh
    }

    private fun rememberSeenShort(id: String): Boolean {
        if (!seenShortIds.add(id)) return false
        trimSeenShortIds()
        return true
    }

    private fun trimSeenShortIds() {
        while (seenShortIds.size > MAX_SEEN_SHORT_IDS) {
            val oldest = seenShortIds.iterator().next()
            seenShortIds.remove(oldest)
        }
    }

    private suspend fun freshPlayer(videoId: String): JSONObject =
        try {
            client.player(videoId)
        } catch (failure: IOException) {
            client.player(videoId)
        }

    /**
     * The related shelf and the engagement fallback share one best-effort `next`
     * read: a failed response never fails playback details, and legacy related
     * renderers already parsed from the player are kept.
     */
    private suspend fun nextForDetails(videoId: String): JSONObject? =
        try {
            client.next(videoId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }

    private fun searchQuery(category: HomeCategory): String =
        when (category) {
            HomeCategory.MUSIC -> "музика"
            HomeCategory.GAMING -> "ігри"
            HomeCategory.MOVIES -> "фільми"
            HomeCategory.SPORTS -> "спорт"
            HomeCategory.NEWS -> "новини"
            HomeCategory.TECHNOLOGY -> "технології"
            HomeCategory.FOR_YOU -> error("FOR_YOU uses browse, not search")
        }

    internal companion object {
        const val FOR_YOU_BROWSE_ID = "FEwhat_to_watch"
        const val SHORTS_BROWSE_ID = "FEshorts"
        const val HISTORY_BROWSE_ID = "FEhistory"
        const val SUBSCRIPTIONS_BROWSE_ID = "FEsubscriptions"
        const val NOTIFICATIONS_BROWSE_ID = "FEnotifications_inbox"
        const val LIKE_ENDPOINT = "like/like"
        const val REMOVE_LIKE_ENDPOINT = "like/removelike"
        const val DISLIKE_ENDPOINT = "like/dislike"
        const val SUBSCRIBE_ENDPOINT = "subscription/subscribe"
        const val CREATE_COMMENT_ENDPOINT = "comment/create_comment"
        const val CREATE_REPLY_ENDPOINT = "comment/create_comment_reply"
        const val SHORTS_SEARCH_PAGE_PREFIX = "shorts-search-page:"
        const val MAX_SHORTS_SKIP_ATTEMPTS = 4
        const val SHORTS_REFRESH_BATCH_QUERIES = 3
        const val MAX_SEEN_SHORT_IDS = 3000
        val DEFAULT_SHORTS_SEARCH_QUERIES =
            listOf(
                "shorts",
                "funny shorts",
                "music shorts",
                "dance shorts",
                "gaming shorts",
                "tech shorts",
                "science shorts",
                "sports shorts",
                "news shorts",
                "movie shorts",
                "cooking shorts",
                "travel shorts",
                "animals shorts",
                "comedy shorts",
                "art shorts",
                "shorts Ukraine",
                "смішні шорти",
                "музика шорти",
                "ігри шорти",
                "технології шорти",
            )
    }
}
