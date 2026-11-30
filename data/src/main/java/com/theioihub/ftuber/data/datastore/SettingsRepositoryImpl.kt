package com.theioihub.ftuber.data.datastore

import com.theioihub.ftuber.data.db.dao.FeedCacheDao
import com.theioihub.ftuber.data.db.dao.VideoDao
import com.theioihub.ftuber.domain.model.AppSettings
import com.theioihub.ftuber.domain.repository.PlaybackPositionRepository
import com.theioihub.ftuber.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow

/**
 * Persists preferences in the single "settings" DataStore. Clear actions only
 * delete local cache rows and playback positions; account tokens live in a
 * separate encrypted store and are never referenced here.
 */
class SettingsRepositoryImpl(
    private val settingsDataStore: SettingsDataStore,
    private val videoDao: VideoDao,
    private val feedCacheDao: FeedCacheDao,
    private val positions: PlaybackPositionRepository,
) : SettingsRepository {
    override val settings: Flow<AppSettings> = settingsDataStore.settings

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        settingsDataStore.update(transform)
    }

    override suspend fun clearCachedMetadata() {
        feedCacheDao.clearAll()
        videoDao.clearAll()
    }

    override suspend fun clearWatchHistory() {
        videoDao.clearAll()
    }

    override suspend fun clearPlaybackPositions() {
        positions.clearAll()
    }

    override suspend fun clearSearchHistory() {
        settingsDataStore.clearSearchHistory()
    }

    /**
     * The remote-history switch is deliberately NOT an `AppSettings` field:
     * `SettingsDataStore` remains its only source of truth. These members just
     * delegate to that existing [HistorySourceStore] implementation.
     */
    val useRemoteHistory: Flow<Boolean>
        get() = settingsDataStore.useRemoteHistory

    suspend fun setUseRemoteHistory(value: Boolean) {
        settingsDataStore.setUseRemoteHistory(value)
    }
}
