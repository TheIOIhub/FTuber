package com.theioihub.ftuber.domain.repository

import kotlinx.coroutines.flow.Flow

interface PlaybackPositionRepository {
    suspend fun get(videoId: String): Long

    suspend fun save(
        videoId: String,
        positionMs: Long,
    )

    suspend fun clearAll()

    suspend fun all(): Flow<Map<String, Long>>
}
