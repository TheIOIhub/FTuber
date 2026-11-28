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
            val json = client.browse(browseId(category), continuation)
            val page = parser.parseHome(json)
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

    private fun browseId(category: HomeCategory): String =
        when (category) {
            HomeCategory.FOR_YOU -> "FEtrending"
            HomeCategory.MUSIC -> "FEmusic_home"
            else -> category.name
        }

    private companion object {
        const val SHORTS_BROWSE_ID = "FEshorts"
    }
}
