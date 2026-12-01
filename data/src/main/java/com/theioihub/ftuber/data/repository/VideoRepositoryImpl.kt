package com.theioihub.ftuber.data.repository

import com.theioihub.ftuber.data.network.AccountUnauthorizedException
import com.theioihub.ftuber.data.network.InnerTubeClient
import com.theioihub.ftuber.data.parser.RendererParser
import com.theioihub.ftuber.domain.model.AppSettings
import com.theioihub.ftuber.domain.model.ChannelDetails
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.domain.model.HomeCategory
import com.theioihub.ftuber.domain.model.ShortsPage
import com.theioihub.ftuber.domain.model.Video
import com.theioihub.ftuber.domain.model.VideoDetails
import com.theioihub.ftuber.domain.repository.AccountRepository
import com.theioihub.ftuber.domain.repository.VideoRepository
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.io.IOException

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
            page.copy(items = page.items.distinctBy { it.id })
        }

    /**
     * Manual refresh deliberately bypasses FEshorts (which returns the same
     * ranked feed every time) and fetches the next direct-search query instead.
     * That guarantees clips the current feed did not contain.
     */
    override suspend fun shortsRefresh(): Result<ShortsPage> =
        result {
            val index = shortsRefreshCursor % SHORTS_SEARCH_QUERIES.size
            shortsRefreshCursor += 1
            shortsUseSearch = true
            val page = shortsFromSearch("$SHORTS_SEARCH_PAGE_PREFIX$index")
            page.copy(items = page.items.distinctBy { it.id })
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
            if (includeRelated) {
                details.copy(related = (details.related + relatedFromNext(videoId)).distinctBy { it.id })
            } else {
                details
            }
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

    /** Resolve the Bearer token first; a failed token must never cause a network call. */
    private suspend fun accountToken(): String = accounts.accessToken().getOrElse { throw it }

    /**
     * An early 401 means the token was revoked before its local expiry. Force one
     * refresh and retry this read once with the new token. A failed refresh (e.g.
     * invalid_grant) propagates through the existing signed-out path; a second 401
     * is not retried.
     */
    private suspend fun browseAccountWithRefresh(
        browseId: String,
        continuation: String? = null,
    ): JSONObject {
        val token = accountToken()
        return try {
            client.browseAccount(browseId, token, continuation)
        } catch (unauthorized: AccountUnauthorizedException) {
            val fresh = accounts.invalidateAccessToken().getOrElse { throw it }
            client.browseAccount(browseId, fresh, continuation)
        }
    }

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
     * The related shelf is a best-effort companion to the player response: a
     * failed `next` read never fails playback details, and legacy related
     * renderers already parsed from the player are kept.
     */
    private suspend fun relatedFromNext(videoId: String): List<Video> =
        try {
            parser.parseRelated(client.next(videoId))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            emptyList()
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
        const val SHORTS_SEARCH_PAGE_PREFIX = "shorts-search-page:"
        val SHORTS_SEARCH_QUERIES =
            listOf("shorts", "funny shorts", "music shorts", "dance shorts", "shorts Ukraine")
    }
}
