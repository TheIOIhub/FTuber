package com.theioihub.ftuber.ui.watch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.domain.model.AppSettings
import com.theioihub.ftuber.domain.model.VideoDetails
import com.theioihub.ftuber.domain.repository.PlaybackPositionRepository
import com.theioihub.ftuber.domain.repository.SettingsRepository
import com.theioihub.ftuber.domain.repository.VideoRepository
import com.theioihub.ftuber.player.PlayerSettingsRows
import com.theioihub.ftuber.ui.common.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Loads one video's details and owns its resumable playback position. */
@HiltViewModel
class WatchViewModel
    @Inject
    constructor(
        private val repo: VideoRepository,
        private val positions: PlaybackPositionRepository,
        private val settingsRepository: SettingsRepository,
    ) : ViewModel() {
        private val _state = MutableStateFlow<UiState<VideoDetails>>(UiState.Loading)
        val state: StateFlow<UiState<VideoDetails>> = _state.asStateFlow()

        private val _playerSettings = MutableStateFlow(AppSettings())
        val playerSettings: StateFlow<AppSettings> = _playerSettings.asStateFlow()

        /** The cap actually applied to the current source; seeded once from persisted settings. */
        private val _effectiveMaxHeight = MutableStateFlow<Int?>(null)
        val effectiveMaxHeight: StateFlow<Int?> = _effectiveMaxHeight.asStateFlow()

        private val _settingsReady = MutableStateFlow(false)
        val settingsReady: StateFlow<Boolean> = _settingsReady.asStateFlow()

        private var capSeeded = false

        init {
            viewModelScope.launch {
                settingsRepository.settings.collect { settings ->
                    _playerSettings.value = settings
                    if (!capSeeded) {
                        capSeeded = true
                        _effectiveMaxHeight.value = settings.maxHeight
                        _settingsReady.value = true
                    }
                }
            }
        }

        /** `null` until the stored position has been read for the current video. */
        private val _startPositionMs = MutableStateFlow<Long?>(null)
        val startPositionMs: StateFlow<Long?> = _startPositionMs.asStateFlow()

        private var videoId: String? = null
        private var maxHeight: Int? = null
        private var loadJob: Job? = null

        /** A stream failure is retried once at «Авто» with a fresh URL, not forever. */
        private var autoFallbackTried = false

        fun load(
            videoId: String,
            maxHeight: Int? = null,
        ) {
            this.videoId = videoId
            this.maxHeight = maxHeight
            _effectiveMaxHeight.value = maxHeight
            autoFallbackTried = false
            loadJob?.cancel()
            _state.value = UiState.Loading
            _startPositionMs.value = null
            loadJob =
                viewModelScope.launch {
                    _startPositionMs.value = storedPosition(videoId, 0L)
                    repo.videoDetails(videoId, maxHeight).fold(
                        onSuccess = { details -> _state.value = UiState.Success(details) },
                        onFailure = { error -> _state.value = UiState.Error(error) },
                    )
                }
        }

        /** Reading a saved position is opt-in: «Відновити відтворення» OFF always starts at zero. */
        private suspend fun storedPosition(
            videoId: String,
            fallback: Long,
        ): Long {
            if (!settingsRepository.settings.first().resumePlayback) return 0L
            return try {
                positions.get(videoId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                fallback
            }
        }

        /**
         * A failed media URL (HTTP 403, expired signature) is retried once at
         * «Авто», which makes the parser choose the progressive rung instead of
         * the adaptive one that this device's CDN rejections affect. A fresh
         * details read also yields a fresh signed URL. Publishing Loading here
         * would unmount the player, so the swap happens in place; only a second
         * failure becomes the retryable error state.
         */
        fun onPlaybackError(error: Throwable) {
            val id = videoId
            if (!autoFallbackTried && id != null && _effectiveMaxHeight.value != null) {
                autoFallbackTried = true
                maxHeight = null
                _effectiveMaxHeight.value = null
                refetchPreservingPlayer(id, null) { failure -> _state.value = UiState.Error(failure) }
                return
            }
            _state.value = UiState.Error(error)
        }

        /** Re-reads details without publishing Loading, so the player stays mounted. */
        private fun refetchPreservingPlayer(
            id: String,
            cap: Int?,
            onFailure: (Throwable) -> Unit,
        ) {
            loadJob?.cancel()
            loadJob =
                viewModelScope.launch {
                    repo.videoDetails(id, cap).fold(
                        onSuccess = { details -> _state.value = UiState.Success(details) },
                        onFailure = onFailure,
                    )
                }
        }

        /**
         * Player sheet callback. Only the catalog's global ids reach the repository.
         * Repeat and the two gesture switches are consumed locally by the player host
         * (`exoPlayer.repeatMode` and the effective overlay sides); screen mode is
         * also local. None of them is persisted or silently ignored.
         */
        fun onPlayerSetting(
            id: String,
            value: Any?,
        ) {
            if (id !in PlayerSettingsRows.globalIds) return
            viewModelScope.launch {
                settingsRepository.update { current -> PlayerSettingsRows.applyGlobalSetting(current, id, value) }
            }
        }

        /**
         * Re-fetches the current video with a new max-height cap (null = «Авто»)
         * without clearing the successful state. The player keeps its instance
         * and its live position across the source swap; the stored position is
         * only used on a cold load.
         */
        fun setQuality(maxHeight: Int?) {
            val id = videoId ?: return
            val previousCap = _effectiveMaxHeight.value
            this.maxHeight = maxHeight
            autoFallbackTried = false
            // Optimistic highlight for a responsive sheet; the cap is committed
            // only when the refetch succeeds and rolled back with the source.
            _effectiveMaxHeight.value = maxHeight
            // Deliberately does NOT publish Loading: that would unmount the
            // composable and release the ExoPlayer, restarting playback. The
            // player swaps the new source in place and keeps its position.
            loadJob?.cancel()
            loadJob =
                viewModelScope.launch {
                    repo.videoDetails(id, maxHeight).fold(
                        onSuccess = { details -> _state.value = UiState.Success(details) },
                        onFailure = {
                            // Keep the still-playing source and its cap in sync;
                            // otherwise a failed upgrade filters out its only
                            // video rung and renders black with audio. The source
                            // never changed, so there is nothing to roll back.
                            this@WatchViewModel.maxHeight = previousCap
                            _effectiveMaxHeight.value = previousCap
                        },
                    )
                }
        }

        /**
         * Media3 reported a failure for the resolved URL. Re-fetch the details
         * at the current cap so a fresh signed URL replaces the expired one.
         */
        fun retryStream() {
            val id = videoId ?: return
            autoFallbackTried = false
            reloadPreservingPosition(id)
        }

        private fun reloadPreservingPosition(id: String) {
            loadJob?.cancel()
            _state.value = UiState.Loading
            loadJob =
                viewModelScope.launch {
                    _startPositionMs.value = storedPosition(id, _startPositionMs.value ?: 0L)
                    repo.videoDetails(id, maxHeight).fold(
                        onSuccess = { details -> _state.value = UiState.Success(details) },
                        onFailure = { error -> _state.value = UiState.Error(error) },
                    )
                }
        }

        fun retry() {
            retryStream()
        }

        fun savePosition(positionMs: Long) {
            val id = videoId ?: return
            // The player already throttles to 1 s; the final save on disposal must
            // survive the ViewModel being cleared during back navigation.
            viewModelScope.launch {
                withContext(NonCancellable) { positions.save(id, positionMs) }
            }
        }
    }
