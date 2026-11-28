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
            val json = client.browse(SHORTS_BROWSE_ID, continuation)
            val page = parser.parseShorts(json)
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
    }
}
