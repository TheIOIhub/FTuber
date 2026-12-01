package com.theioihub.ftuber.ui.shorts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.di.NetworkMetered
import com.theioihub.ftuber.domain.model.Short
import com.theioihub.ftuber.domain.model.ShortsPage
import com.theioihub.ftuber.domain.model.VideoDetails
import com.theioihub.ftuber.domain.repository.SettingsRepository
import com.theioihub.ftuber.domain.repository.VideoRepository
import com.theioihub.ftuber.domain.util.ShortsMerger
import com.theioihub.ftuber.ui.common.UiState
import com.theioihub.ftuber.ui.common.effectiveQualityCap
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import javax.inject.Inject

/** Owns the deduped Shorts feed and resolves each clip's stream only when asked. */
@HiltViewModel
class ShortsViewModel
    @Inject
    constructor(
        private val repo: VideoRepository,
        private val settingsRepository: SettingsRepository,
        @NetworkMetered private val isNetworkMetered: () -> Boolean = { false },
    ) : ViewModel() {
        private val _state = MutableStateFlow<UiState<List<Short>>>(UiState.Loading)
        val state: StateFlow<UiState<List<Short>>> = _state.asStateFlow()

        /** Absent = not resolved yet; `null` = resolved but no playable stream. */
        private val _streams = MutableStateFlow<Map<String, VideoDetails?>>(emptyMap())
        val streams: StateFlow<Map<String, VideoDetails?>> = _streams.asStateFlow()

        /** Transient continuation failure; the loaded clips stay in [state]. */
        private val _loadMoreError = MutableStateFlow<Throwable?>(null)
        val loadMoreError: StateFlow<Throwable?> = _loadMoreError.asStateFlow()

        private var continuation: String? = null
        private var loadJob: Job? = null

        /** Bumped on refresh so a late resolution from the old feed cannot write. */
        private var resolutionGeneration = 0

        private val resolvingJobs = mutableMapOf<String, Job>()
        private val prefetchSemaphore = Semaphore(2)
        private val requestedSources = mutableSetOf<String>()

        fun load() {
            loadJob?.cancel()
            continuation = null
            _loadMoreError.value = null
            _state.value = UiState.Loading
            loadJob =
                viewModelScope.launch {
                    repo.shorts(null).fold(
                        onSuccess = { page -> applyPage(page, append = false) },
                        onFailure = { error -> _state.value = UiState.Error(error) },
                    )
                }
        }

        fun loadMore() {
            val current = _state.value as? UiState.Success ?: return
            val next = continuation ?: return
            if (current.isRefreshing) return
            _state.value = current.copy(isRefreshing = true)
            loadJob =
                viewModelScope.launch {
                    repo.shorts(next).fold(
                        onSuccess = { page ->
                            _loadMoreError.value = null
                            applyPage(page, append = true)
                        },
                        onFailure = { error ->
                            _loadMoreError.value = error
                            val latest = _state.value as? UiState.Success ?: current
                            _state.value = latest.copy(isRefreshing = false)
                        },
                    )
                }
        }

        fun refresh() {
            resolutionGeneration += 1
            resolvingJobs.values.forEach { it.cancel() }
            resolvingJobs.clear()
            requestedSources.clear()
            _streams.value = emptyMap()
            _loadMoreError.value = null
            val previous = _state.value as? UiState.Success
            loadJob?.cancel()
            _state.value = if (previous != null) previous.copy(isRefreshing = true) else UiState.Loading
            loadJob =
                viewModelScope.launch {
                    repo.shortsRefresh().fold(
                        onSuccess = { page -> applyPage(page, append = false) },
                        onFailure = { error ->
                            _state.value =
                                if (previous != null) {
                                    previous.copy(isRefreshing = false)
                                } else {
                                    UiState.Error(error)
                                }
                        },
                    )
                }
        }

        /** Lazy, in-memory only: signed stream URLs are never cached on disk. */
        fun resolve(videoId: String) {
            if (_streams.value.containsKey(videoId) || resolvingJobs.containsKey(videoId)) return
            requestedSources += videoId
            launchResolve(videoId, resolutionGeneration)
        }

        /** Prefetches a bounded window of clips around the active pager page. */
        fun prefetch(ids: List<String>) {
            val generation = resolutionGeneration
            for (id in ids) {
                if (generation != resolutionGeneration) return
                if (id in requestedSources || _streams.value.containsKey(id) || resolvingJobs.containsKey(id)) continue
                requestedSources += id
                launchResolve(id, generation)
            }
        }

        private fun launchResolve(
            videoId: String,
            generation: Int,
        ) {
            val job =
                viewModelScope.launch(start = CoroutineStart.LAZY) {
                    try {
                        prefetchSemaphore.withPermit {
                            if (generation != resolutionGeneration) return@withPermit
                            val settings = settingsRepository.settings.first()
                            val cap =
                                effectiveQualityCap(
                                    settings.shortsMaxHeight,
                                    settings.mobileDataLimit,
                                    isNetworkMetered(),
                                )
                            repo.videoDetails(videoId, cap, settings, includeRelated = false).fold(
                                onSuccess = { details ->
                                    // Resolved but unplayable: the screen shows its retry
                                    // affordance instead of handing the clip to Media3.
                                    publishStream(videoId, details.takeIf { !it.ageRestricted }, generation)
                                },
                                onFailure = {
                                    if (generation == resolutionGeneration) requestedSources.remove(videoId)
                                    publishStream(videoId, null, generation)
                                },
                            )
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } finally {
                        if (generation == resolutionGeneration) resolvingJobs.remove(videoId)
                    }
                }
            resolvingJobs[videoId] = job
            job.start()
        }

        /**
         * Media3 reported a failed media URL. Mark the clip as resolved-but-unplayable
         * (rather than leaving it absent) so the screen can show its retry button.
         */
        fun onStreamError(videoId: String) {
            requestedSources.remove(videoId)
            resolvingJobs.remove(videoId)?.cancel()
            publishStream(videoId, null, resolutionGeneration)
        }

        /** Drop the stale details and resolve the clip again with a fresh signed URL. */
        fun retryStream(videoId: String) {
            requestedSources.remove(videoId)
            resolvingJobs.remove(videoId)?.cancel()
            _streams.value = _streams.value - videoId
            resolve(videoId)
        }

        private fun publishStream(
            videoId: String,
            details: VideoDetails?,
            generation: Int,
        ) {
            if (generation != resolutionGeneration) return
            _streams.value = _streams.value + (videoId to details)
        }

        private fun applyPage(
            page: ShortsPage,
            append: Boolean,
        ) {
            val current = _state.value as? UiState.Success
            val items =
                if (append && current != null) {
                    ShortsMerger.merge(current.data, page)
                } else {
                    // A fresh feed keeps the endpoint order: it already contains new clips.
                    ShortsMerger.merge(emptyList(), page)
                }
            continuation = page.continuation
            _state.value = UiState.Success(items)
        }
    }
