package com.theioihub.ftuber.domain.model

/**
 * Persisted user preferences. The defaults declared here are the single source
 * of truth for a fresh install; persistence mirrors these field names.
 */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val maxHeight: Int? = null,
    /** Persisted side names (LEFT / RIGHT / OFF); parsed by :player, never by :domain. */
    val brightnessGestureSide: String = "LEFT",
    val volumeGestureSide: String = "RIGHT",
    val videoFormat: MediaFormat = MediaFormat.WEBM,
    val audioFormat: MediaFormat = MediaFormat.WEBM,
    val holdHint: Boolean = true,
    val recordWatchHistory: Boolean = true,
    val resumePlayback: Boolean = true,
    val positionsInLists: Boolean = true,
    val searchHistory: Boolean = true,
    val preferredOriginalAudio: Boolean = false,
    val contentLanguage: String = "uk",
    val contentCountry: String = "UA",
    val ageRestrictedContent: Boolean = false,
    val safeMode: Boolean = false,
    val newNotifications: Boolean = true,
    val popularVideos: Boolean = true,
    val quickSearchBar: Boolean = true,
    val appLanguage: String = "SYSTEM",
    val shortsMaxHeight: Int? = null,
    val mobileDataLimit: String = "none",
    val showHigherResolutions: Boolean = false,
    val tabletMode: String = "AUTO",
    val searchSuggestions: Boolean = true,
    val showSearchThumbnails: Boolean = true,
)
