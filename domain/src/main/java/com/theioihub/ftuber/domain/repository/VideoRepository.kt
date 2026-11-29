package com.theioihub.ftuber.domain.repository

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

    suspend fun videoDetails(
        videoId: String,
        maxHeight: Int?,
    ): Result<VideoDetails>

    suspend fun accountHistory(continuation: String? = null): Result<FeedPage>

    suspend fun subscriptions(continuation: String? = null): Result<FeedPage>

    suspend fun notifications(): Result<List<Video>>
}
