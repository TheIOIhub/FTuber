package com.theioihub.ftuber.domain.repository

import com.theioihub.ftuber.domain.model.AppSettings
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val settings: Flow<AppSettings>

    suspend fun update(transform: (AppSettings) -> AppSettings)

    suspend fun clearCachedMetadata()

    suspend fun clearWatchHistory()

    suspend fun clearPlaybackPositions()

    suspend fun clearSearchHistory()
}
