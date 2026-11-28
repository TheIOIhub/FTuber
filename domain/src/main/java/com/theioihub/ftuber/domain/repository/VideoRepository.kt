package com.theioihub.ftuber.domain.repository

import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.domain.model.HomeCategory
import com.theioihub.ftuber.domain.model.ShortsPage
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
}
