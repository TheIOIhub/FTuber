package com.theioihub.ftuber.data.repository

import com.theioihub.ftuber.data.network.InnerTubeClient
import com.theioihub.ftuber.data.parser.RendererParser
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.domain.model.HomeCategory
import com.theioihub.ftuber.domain.model.ShortsPage
import com.theioihub.ftuber.domain.model.VideoDetails
import com.theioihub.ftuber.domain.repository.VideoRepository
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.io.IOException

/**
 * Reads YouTube data through the direct InnerTube transport only.
 *
 * Stream URLs are short-lived and are never cached or persisted here: every
 * [videoDetails] call asks the client for a fresh player response, retrying
 * once when the first response is rejected (HTTP 403 / [IOException]).
 */
class VideoRepositoryImpl(
    private val client: InnerTubeClient,
    private val parser: RendererParser = RendererParser,
    val invalidatePlayer: suspend (String) -> Unit = {},
) : VideoRepository {
    /** Sticky for the session: a rejected FEshorts browse stays rejected. */
    private var shortsUseSearch = false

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

    override suspend fun videoDetails(
        videoId: String,
        maxHeight: Int?,
    ): Result<VideoDetails> =
        result {
            val json = freshPlayer(videoId)
            // The parser owns audio-track selection; keep its list verbatim.
            parser.parseVideoDetails(json, maxHeight)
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
            invalidatePlayer(videoId)
            client.player(videoId)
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
        const val SHORTS_SEARCH_PAGE_PREFIX = "shorts-search-page:"
        val SHORTS_SEARCH_QUERIES =
            listOf("shorts", "funny shorts", "music shorts", "dance shorts", "shorts Ukraine")
    }
}
