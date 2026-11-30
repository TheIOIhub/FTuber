package com.theioihub.ftuber.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.theioihub.ftuber.domain.repository.SearchHistoryStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Search queries persisted in the single "settings" DataStore.
 *
 * The `search_history_queries` set keeps the bounded, unique values; ordering is
 * kept separately as a delimiter-joined insertion sequence because set iteration
 * order is not stable.
 */
class SearchHistoryStoreImpl internal constructor(
    private val store: DataStore<Preferences>,
) : SearchHistoryStore {
    override val history: Flow<List<String>> =
        store.data.map { preferences -> readHistory(preferences) }

    override suspend fun add(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        store.edit { preferences ->
            val retained = readHistory(preferences).filterNot { it == trimmed }
            val updated = (listOf(trimmed) + retained).take(MAX_ENTRIES)
            preferences[SettingsDataStore.SEARCH_HISTORY_ORDER_KEY] =
                updated.joinToString(ORDER_DELIMITER)
            preferences[SettingsDataStore.SEARCH_HISTORY_QUERIES_KEY] = updated.toSet()
        }
    }

    override suspend fun clear() {
        store.edit { preferences ->
            preferences.remove(SettingsDataStore.SEARCH_HISTORY_QUERIES_KEY)
            preferences.remove(SettingsDataStore.SEARCH_HISTORY_ORDER_KEY)
        }
    }

    private companion object {
        const val MAX_ENTRIES = 20
        const val ORDER_DELIMITER = "\u001F"

        fun readHistory(preferences: Preferences): List<String> =
            preferences[SettingsDataStore.SEARCH_HISTORY_ORDER_KEY]
                ?.split(ORDER_DELIMITER)
                ?.filter { it.isNotBlank() }
                ?: emptyList()
    }
}
