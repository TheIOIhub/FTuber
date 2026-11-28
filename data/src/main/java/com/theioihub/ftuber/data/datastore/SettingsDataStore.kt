package com.theioihub.ftuber.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

private val Context.settingsDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "settings")

class SettingsDataStore
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val store: DataStore<Preferences> = context.settingsDataStore

        val maxHeight: Flow<Int?> = store.data.map { it[MAX_HEIGHT_KEY] }

        suspend fun setMaxHeight(value: Int?) {
            store.edit { preferences ->
                if (value == null) {
                    preferences.remove(MAX_HEIGHT_KEY)
                } else {
                    preferences[MAX_HEIGHT_KEY] = value
                }
            }
        }

        private companion object {
            val MAX_HEIGHT_KEY = intPreferencesKey("max_height")
        }
    }
