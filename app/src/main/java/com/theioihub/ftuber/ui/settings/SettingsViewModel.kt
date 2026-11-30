package com.theioihub.ftuber.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.repository.SettingsRepository
import com.theioihub.ftuber.ui.common.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Owns the selected section; all values live in [SettingsRepository], never here. */
@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        private val repo: SettingsRepository,
    ) : ViewModel() {
        private val selectedSection = MutableStateFlow(SettingsRows.VIDEO_AUDIO)

        private val _state = MutableStateFlow<UiState<List<SettingRow>>>(UiState.Loading)
        val state: StateFlow<UiState<List<SettingRow>>> = _state.asStateFlow()

        /** One-shot handoff to a system settings screen; never a persisted preference. */
        private val _pendingIntent = MutableStateFlow<String?>(null)
        val pendingIntent: StateFlow<String?> = _pendingIntent.asStateFlow()

        init {
            viewModelScope.launch {
                combine(repo.settings, selectedSection) { settings, section ->
                    SettingsRows.rows(section, settings)
                }.collect { rows ->
                    _state.value = UiState.Success(rows)
                }
            }
        }

        fun section(key: String) {
            if (key in SettingsRows.SECTION_KEYS) {
                selectedSection.value = key
            }
        }

        fun onToggle(
            key: String,
            value: Boolean,
        ) {
            if (!SettingsRows.isToggleable(key)) return
            viewModelScope.launch {
                repo.update { settings -> SettingsRows.applyToggle(settings, key, value) }
                // The settings screen is where the toggle is actually flipped, so the
                // live WatchViewModel cannot be relied on to observe the transition.
                if (key == "record_watch_history" && !value) {
                    repo.clearWatchHistory()
                    repo.clearPlaybackPositions()
                }
            }
        }

        fun onChoice(
            key: String,
            value: String,
        ) {
            viewModelScope.launch {
                repo.update { settings -> SettingsRows.applyChoice(settings, key, value) }
            }
        }

        /** Clear actions go only to the scoped repository methods: no account-store access. */
        fun onAction(key: String) {
            viewModelScope.launch {
                when (key) {
                    "clear_cached_metadata" -> repo.clearCachedMetadata()
                    "clear_watch_history" -> repo.clearWatchHistory()
                    "clear_playback_positions" -> repo.clearPlaybackPositions()
                    "clear_search_history" -> repo.clearSearchHistory()
                }
            }
        }

        /** System intent rows emit the action string only: [SettingsRows.applyToggle] is never involved. */
        fun onIntent(key: String) {
            val action = SettingsRows.intentFor(key) ?: return
            _pendingIntent.value = action
        }

        /** One-shot handoff: the action is returned to exactly one caller, then cleared atomically. */
        fun consumePendingIntent(): String? = _pendingIntent.getAndUpdate { null }
    }
