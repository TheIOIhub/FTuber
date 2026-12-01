package com.theioihub.ftuber.data.repository

import com.theioihub.ftuber.data.network.AccountUnauthorizedException
import com.theioihub.ftuber.data.network.InnerTubeClient
import com.theioihub.ftuber.data.parser.RendererParser
import com.theioihub.ftuber.domain.model.AppSettings
import com.theioihub.ftuber.domain.model.ChannelDetails
import com.theioihub.ftuber.domain.model.CommentsPage
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.domain.model.HomeCategory
import com.theioihub.ftuber.domain.model.ReactionKind
import com.theioihub.ftuber.domain.model.ShortEngagement
import com.theioihub.ftuber.domain.model.ShortsPage
import com.theioihub.ftuber.domain.model.Video
import com.theioihub.ftuber.domain.model.VideoDetails
import com.theioihub.ftuber.domain.repository.AccountRepository
import com.theioihub.ftuber.domain.repository.VideoRepository
import kotlinx.coroutines.CancellationException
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
) : VideoRepository {
    /** Sticky for the session: a rejected FEshorts browse stays rejected. */
    private var shortsUseSearch = false

    /**
     * A fresh feed request must not replay the query that produced the feed on
     * screen. The first page uses query 0, so the first refresh starts at 1.
     */
    private var shortsRefreshCursor = 1

    /** Ids already shown in this session; refresh never replays them. */
    private val seenShortIds = mutableSetOf<String>()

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
            val page =
                if (shortsUseSearch) {
                    shortsFromSearch(continuation)
                } else {
                    try {
                        parser.parseShorts(client.browse(SHORTS_BROWSE_ID, continuation))
                    } catch (failure: IOException) {
                        // Some installs reject FEshorts outright; the same direct
                        // youtubei search endpoint still returns short clips.
                        shortsUseSearch = true
                        shortsFromSearch(null)
                    }
                }
            val items = page.items.distinctBy { it.id }
            seenShortIds.addAll(items.map { it.id })
            page.copy(items = items)
        }

    /**
     * Manual refresh deliberately bypasses FEshorts (which returns the same
     * ranked feed every time) and walks the direct-search queries. A page whose
     * clips were all already shown is skipped, so repeated refreshes keep
     * bringing new clips instead of cycling through the same five feeds.
     */
    override suspend fun shortsRefresh(): Result<ShortsPage> =
        result {
            shortsUseSearch = true
            var freshPage = ShortsPage(emptyList(), null)
            for (attempt in SHORTS_SEARCH_QUERIES.indices) {
                val index = shortsRefreshCursor % SHORTS_SEARCH_QUERIES.size
                shortsRefreshCursor += 1
                val page = shortsFromSearch("$SHORTS_SEARCH_PAGE_PREFIX$index")
                val fresh = page.items.distinctBy { it.id }.filter { seenShortIds.add(it.id) }
                if (fresh.isNotEmpty()) {
                    freshPage = page.copy(items = fresh)
                    break
                }
            }
            freshPage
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

    /**
     * Search results carry no continuation token, so the fallback pages through
     * a fixed list of direct `youtubei/v1/search` queries. The synthetic tokens
     * only index that list; they are never sent to the endpoint.
     */
    private suspend fun shortsFromSearch(continuation: String?): ShortsPage {
        val pageIndex =
            continuation
                ?.removePrefix(SHORTS_SEARCH_PAGE_PREFIX)
                ?.toIntOrNull()
                ?.takeIf { it in SHORTS_SEARCH_QUERIES.indices }
                ?: 0
        val searchContinuation = continuation?.takeUnless { it.startsWith(SHORTS_SEARCH_PAGE_PREFIX) }
        val page =
            parser.parseShorts(client.search(SHORTS_SEARCH_QUERIES[pageIndex], searchContinuation))
        val next =
            page.continuation
                ?: if (pageIndex < SHORTS_SEARCH_QUERIES.lastIndex) {
                    "$SHORTS_SEARCH_PAGE_PREFIX${pageIndex + 1}"
                } else {
                    null
                }
        return page.copy(continuation = next)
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

    private companion object {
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
        val SHORTS_SEARCH_QUERIES =
            listOf("shorts", "funny shorts", "music shorts", "dance shorts", "shorts Ukraine")
    }
}
