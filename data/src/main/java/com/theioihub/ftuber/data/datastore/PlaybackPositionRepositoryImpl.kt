package com.theioihub.ftuber.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.theioihub.ftuber.domain.repository.PlaybackPositionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.playbackPositionsDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "playback_positions")

class PlaybackPositionRepositoryImpl(
    private val dataStore: DataStore<Preferences>,
) : PlaybackPositionRepository {
    constructor(context: Context) : this(context.playbackPositionsDataStore)

    override suspend fun get(videoId: String): Long =
        dataStore.data.map { preferences -> preferences[longPreferencesKey(videoId)] ?: 0L }.first()

    override suspend fun save(
        videoId: String,
        positionMs: Long,
    ) {
        dataStore.edit { preferences -> preferences[longPreferencesKey(videoId)] = positionMs }
    }

    override suspend fun clearAll() {
        dataStore.edit { it.clear() }
    }

    override suspend fun all(): Flow<Map<String, Long>> =
        dataStore.data.map { preferences ->
            preferences.asMap().mapNotNull { (key, value) ->
                if (value is Long) key.name to value else null
            }.toMap()
        }
}
