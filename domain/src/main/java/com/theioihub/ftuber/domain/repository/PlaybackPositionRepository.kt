package com.theioihub.ftuber.domain.repository

interface PlaybackPositionRepository {
    suspend fun get(videoId: String): Long

    suspend fun save(
        videoId: String,
        positionMs: Long,
    )

    suspend fun clearAll()
}
