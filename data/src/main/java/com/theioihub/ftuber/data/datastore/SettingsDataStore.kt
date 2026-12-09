package com.theioihub.ftuber.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.theioihub.ftuber.domain.model.AppSettings
import com.theioihub.ftuber.domain.model.MediaFormat
import com.theioihub.ftuber.domain.model.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "settings")

/**
 * Persisted choice of which History feed is displayed. It is a display-source
 * setting only: remote rows are never copied into the local Room cache.
 */
interface HistorySourceStore {
    val useRemoteHistory: Flow<Boolean>

    suspend fun setUseRemoteHistory(value: Boolean)
}

/** Single DataStore ("settings") backing every persisted preference. */
@Singleton
class SettingsDataStore internal constructor(
    internal val store: DataStore<Preferences>,
) : HistorySourceStore {
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(context.settingsDataStore)

    val maxHeight: Flow<Int?> = store.data.map { it[MAX_HEIGHT_KEY] }

    override val useRemoteHistory: Flow<Boolean> =
        store.data.map { it[USE_REMOTE_HISTORY_KEY] ?: false }

    /** All persisted fields, with `AppSettings` defaults filling absent keys. */
    val settings: Flow<AppSettings> = store.data.map { toSettings(it) }

    /**
     * Keeps the display-source flag separate: it belongs to [HistorySourceStore],
     * not to `AppSettings`, and is never overwritten by a settings update.
     */
    suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { preferences ->
            val updated = transform(toSettings(preferences))
            preferences[THEME_MODE_KEY] = updated.themeMode.name
            writeInt(preferences, MAX_HEIGHT_KEY, updated.maxHeight)
            preferences[BRIGHTNESS_GESTURE_SIDE_KEY] = updated.brightnessGestureSide
            preferences[VOLUME_GESTURE_SIDE_KEY] = updated.volumeGestureSide
            preferences[VIDEO_FORMAT_KEY] = updated.videoFormat.name
            preferences[AUDIO_FORMAT_KEY] = updated.audioFormat.name
            preferences[HOLD_HINT_KEY] = updated.holdHint
            preferences[RECORD_WATCH_HISTORY_KEY] = updated.recordWatchHistory
            preferences[RESUME_PLAYBACK_KEY] = updated.resumePlayback
            preferences[POSITIONS_IN_LISTS_KEY] = updated.positionsInLists
            preferences[SEARCH_HISTORY_KEY] = updated.searchHistory
            preferences[PREFERRED_ORIGINAL_AUDIO_KEY] = updated.preferredOriginalAudio
            preferences[CONTENT_LANGUAGE_KEY] = updated.contentLanguage
            preferences[CONTENT_COUNTRY_KEY] = updated.contentCountry
            preferences[AGE_RESTRICTED_CONTENT_KEY] = updated.ageRestrictedContent
            preferences[SAFE_MODE_KEY] = updated.safeMode
            preferences[NEW_NOTIFICATIONS_KEY] = updated.newNotifications
            preferences[POPULAR_VIDEOS_KEY] = updated.popularVideos
            preferences[QUICK_SEARCH_BAR_KEY] = updated.quickSearchBar
            preferences[APP_LANGUAGE_KEY] = updated.appLanguage
            writeInt(preferences, SHORTS_MAX_HEIGHT_KEY, updated.shortsMaxHeight)
            preferences[MOBILE_DATA_LIMIT_KEY] = updated.mobileDataLimit
            preferences[SHOW_HIGHER_RESOLUTIONS_KEY] = updated.showHigherResolutions
            preferences[TABLET_MODE_KEY] = updated.tabletMode
            preferences[SEARCH_SUGGESTIONS_KEY] = updated.searchSuggestions
            preferences[SHOW_SEARCH_THUMBNAILS_KEY] = updated.showSearchThumbnails
        }
    }

    /** Removes the persisted search queries; unrelated preferences are untouched. */
    suspend fun clearSearchHistory() {
        store.edit { preferences ->
            preferences.remove(SEARCH_HISTORY_QUERIES_KEY)
            preferences.remove(SEARCH_HISTORY_ORDER_KEY)
        }
    }

    suspend fun setMaxHeight(value: Int?) {
        store.edit { preferences -> writeInt(preferences, MAX_HEIGHT_KEY, value) }
    }

    override suspend fun setUseRemoteHistory(value: Boolean) {
        store.edit { preferences -> preferences[USE_REMOTE_HISTORY_KEY] = value }
    }

    internal companion object {
        val THEME_MODE_KEY = stringPreferencesKey("theme_mode")
        val MAX_HEIGHT_KEY = intPreferencesKey("max_height")
        val BRIGHTNESS_GESTURE_SIDE_KEY = stringPreferencesKey("brightness_gesture_side")
        val VOLUME_GESTURE_SIDE_KEY = stringPreferencesKey("volume_gesture_side")
        val VIDEO_FORMAT_KEY = stringPreferencesKey("video_format")
        val AUDIO_FORMAT_KEY = stringPreferencesKey("audio_format")
        val HOLD_HINT_KEY = booleanPreferencesKey("hold_hint")
        val RECORD_WATCH_HISTORY_KEY = booleanPreferencesKey("record_watch_history")
        val RESUME_PLAYBACK_KEY = booleanPreferencesKey("resume_playback")
        val POSITIONS_IN_LISTS_KEY = booleanPreferencesKey("positions_in_lists")
        val SEARCH_HISTORY_KEY = booleanPreferencesKey("search_history")
        val PREFERRED_ORIGINAL_AUDIO_KEY = booleanPreferencesKey("preferred_original_audio")
        val CONTENT_LANGUAGE_KEY = stringPreferencesKey("content_language")
        val CONTENT_COUNTRY_KEY = stringPreferencesKey("content_country")
        val AGE_RESTRICTED_CONTENT_KEY = booleanPreferencesKey("age_restricted_content")
        val SAFE_MODE_KEY = booleanPreferencesKey("safe_mode")
        val NEW_NOTIFICATIONS_KEY = booleanPreferencesKey("new_notifications")
        val POPULAR_VIDEOS_KEY = booleanPreferencesKey("popular_videos")
        val QUICK_SEARCH_BAR_KEY = booleanPreferencesKey("quick_search_bar")
        val USE_REMOTE_HISTORY_KEY = booleanPreferencesKey("use_remote_history")
        val APP_LANGUAGE_KEY = stringPreferencesKey("app_language")
        val SHORTS_MAX_HEIGHT_KEY = intPreferencesKey("shorts_max_height")
        val MOBILE_DATA_LIMIT_KEY = stringPreferencesKey("mobile_data_limit")
        val SHOW_HIGHER_RESOLUTIONS_KEY = booleanPreferencesKey("show_higher_resolutions")
        val TABLET_MODE_KEY = stringPreferencesKey("tablet_mode")
        val SEARCH_SUGGESTIONS_KEY = booleanPreferencesKey("search_suggestions")
        val SHOW_SEARCH_THUMBNAILS_KEY = booleanPreferencesKey("show_search_thumbnails")
        val SEARCH_HISTORY_QUERIES_KEY = stringSetPreferencesKey("search_history_queries")
        val SEARCH_HISTORY_ORDER_KEY = stringPreferencesKey("search_history_order")

        fun toSettings(preferences: Preferences): AppSettings {
            val defaults = AppSettings()
            return AppSettings(
                themeMode =
                    preferences[THEME_MODE_KEY]?.let(::themeModeOrNull) ?: defaults.themeMode,
                maxHeight = preferences[MAX_HEIGHT_KEY] ?: defaults.maxHeight,
                brightnessGestureSide =
                    preferences[BRIGHTNESS_GESTURE_SIDE_KEY] ?: defaults.brightnessGestureSide,
                volumeGestureSide =
                    preferences[VOLUME_GESTURE_SIDE_KEY] ?: defaults.volumeGestureSide,
                videoFormat =
                    preferences[VIDEO_FORMAT_KEY]?.let(::mediaFormatOrNull) ?: defaults.videoFormat,
                audioFormat =
                    preferences[AUDIO_FORMAT_KEY]?.let(::mediaFormatOrNull) ?: defaults.audioFormat,
                holdHint = preferences[HOLD_HINT_KEY] ?: defaults.holdHint,
                recordWatchHistory =
                    preferences[RECORD_WATCH_HISTORY_KEY] ?: defaults.recordWatchHistory,
                resumePlayback = preferences[RESUME_PLAYBACK_KEY] ?: defaults.resumePlayback,
                positionsInLists =
                    preferences[POSITIONS_IN_LISTS_KEY] ?: defaults.positionsInLists,
                searchHistory = preferences[SEARCH_HISTORY_KEY] ?: defaults.searchHistory,
                preferredOriginalAudio =
                    preferences[PREFERRED_ORIGINAL_AUDIO_KEY] ?: defaults.preferredOriginalAudio,
                contentLanguage = preferences[CONTENT_LANGUAGE_KEY] ?: defaults.contentLanguage,
                contentCountry = preferences[CONTENT_COUNTRY_KEY] ?: defaults.contentCountry,
                ageRestrictedContent =
                    preferences[AGE_RESTRICTED_CONTENT_KEY] ?: defaults.ageRestrictedContent,
                safeMode = preferences[SAFE_MODE_KEY] ?: defaults.safeMode,
                newNotifications = preferences[NEW_NOTIFICATIONS_KEY] ?: defaults.newNotifications,
                popularVideos = preferences[POPULAR_VIDEOS_KEY] ?: defaults.popularVideos,
                quickSearchBar = preferences[QUICK_SEARCH_BAR_KEY] ?: defaults.quickSearchBar,
                appLanguage = preferences[APP_LANGUAGE_KEY] ?: defaults.appLanguage,
                shortsMaxHeight = preferences[SHORTS_MAX_HEIGHT_KEY] ?: defaults.shortsMaxHeight,
                mobileDataLimit = preferences[MOBILE_DATA_LIMIT_KEY] ?: defaults.mobileDataLimit,
                showHigherResolutions =
                    preferences[SHOW_HIGHER_RESOLUTIONS_KEY] ?: defaults.showHigherResolutions,
                tabletMode = preferences[TABLET_MODE_KEY] ?: defaults.tabletMode,
                searchSuggestions =
                    preferences[SEARCH_SUGGESTIONS_KEY] ?: defaults.searchSuggestions,
                showSearchThumbnails =
                    preferences[SHOW_SEARCH_THUMBNAILS_KEY] ?: defaults.showSearchThumbnails,
            )
        }

        fun writeInt(
            preferences: MutablePreferences,
            key: Preferences.Key<Int>,
            value: Int?,
        ) {
            if (value == null) {
                preferences.remove(key)
            } else {
                preferences[key] = value
            }
        }

        fun themeModeOrNull(value: String): ThemeMode? {
            return runCatching { ThemeMode.valueOf(value) }.getOrNull()
        }

        fun mediaFormatOrNull(value: String): MediaFormat? {
            return runCatching { MediaFormat.valueOf(value) }.getOrNull()
        }
    }
}
