package com.theioihub.ftuber.domain.repository

import com.theioihub.ftuber.domain.model.AppSettings
import com.theioihub.ftuber.domain.model.ChannelDetails
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.domain.model.HomeCategory
import com.theioihub.ftuber.domain.model.ShortsPage
import com.theioihub.ftuber.domain.model.Video
import com.theioihub.ftuber.domain.model.VideoDetails

interface VideoRepository {
    suspend fun home(
        category: HomeCategory,
        continuation: String?,
    ): Result<FeedPage>

    suspend fun shorts(continuation: String?): Result<ShortsPage>

    /**
     * A manual refresh must fetch clips that were not in the feed being
     * replaced. The default keeps read-only fakes source-compatible; the real
     * repository rotates through fresh search queries instead of re-reading
     * the same first page.
     */
    suspend fun shortsRefresh(): Result<ShortsPage> = shorts(null)

    suspend fun videoDetails(
        videoId: String,
        maxHeight: Int?,
    ): Result<VideoDetails>

    /**
     * Settings-aware read. The default keeps existing implementations source-
     * compatible: only the real repository applies format preferences.
     */
    suspend fun videoDetails(
        videoId: String,
        maxHeight: Int?,
        settings: AppSettings,
    ): Result<VideoDetails> = videoDetails(videoId, maxHeight)

    /**
     * Variant that can skip the secondary `next` read when the caller (such as Shorts)
     * never renders a related shelf. Defaults to the three-argument overload so fakes
     * remain source-compatible.
     */
    suspend fun videoDetails(
        videoId: String,
        maxHeight: Int?,
        settings: AppSettings,
        includeRelated: Boolean = true,
    ): Result<VideoDetails> = videoDetails(videoId, maxHeight, settings)

    /** Search reuses the existing read-only `search` endpoint. */
    suspend fun search(
        query: String,
        continuation: String? = null,
    ): Result<FeedPage> = Result.success(FeedPage(emptyList(), null))

    /** Suggestions are parsed from the same search response; no extra endpoint. */
    suspend fun suggestions(query: String): Result<List<String>> = Result.success(emptyList())

    suspend fun accountHistory(continuation: String? = null): Result<FeedPage>

    suspend fun subscriptions(continuation: String? = null): Result<FeedPage>

    suspend fun notifications(): Result<List<Video>>

    /**
     * Public channel header and uploads via the unauthenticated browse read.
     * The default keeps existing read-only fakes source-compatible; the real
     * implementation always overrides it.
     */
    suspend fun channel(
        channelId: String,
        continuation: String? = null,
    ): Result<ChannelDetails> = Result.failure(UnsupportedOperationException("Channel reads are not available"))
}
