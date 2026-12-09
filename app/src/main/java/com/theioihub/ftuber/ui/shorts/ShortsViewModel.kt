package com.theioihub.ftuber.ui.shorts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.di.NetworkMetered
import com.theioihub.ftuber.domain.model.AccountState
import com.theioihub.ftuber.domain.model.ReactionKind
import com.theioihub.ftuber.domain.model.Short
import com.theioihub.ftuber.domain.model.ShortEngagement
import com.theioihub.ftuber.domain.model.ShortsPage
import com.theioihub.ftuber.domain.model.VideoDetails
import com.theioihub.ftuber.domain.repository.AccountRepository
import com.theioihub.ftuber.domain.repository.SettingsRepository
import com.theioihub.ftuber.domain.repository.VideoRepository
import com.theioihub.ftuber.domain.util.ShortsMerger
import com.theioihub.ftuber.ui.common.UiState
import com.theioihub.ftuber.ui.common.effectiveQualityCap
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import javax.inject.Inject

/** Why the last engagement action could not be applied; dismissed by [ShortsViewModel.onActionErrorShown]. */
sealed interface ShortsActionError {
    data object SignInRequired : ShortsActionError

    data class Failed(
        val cause: Throwable,
    ) : ShortsActionError
}

/** Owns the deduped Shorts feed and resolves each clip's stream only when asked. */
@HiltViewModel
class ShortsViewModel
    @Inject
    constructor(
        private val repo: VideoRepository,
        private val accounts: AccountRepository,
        private val settingsRepository: SettingsRepository,
        @NetworkMetered private val isNetworkMetered: () -> Boolean = { false },
    ) : ViewModel() {
        companion object {
            const val MAX_FEED_ITEMS = 80
            const val KEEP_BEFORE = 40
            const val PAGE_DEBOUNCE_MS = 700L
            const val PREFETCH_MARGIN = 3
        }

        private val _state = MutableStateFlow<UiState<List<Short>>>(UiState.Loading)
        val state: StateFlow<UiState<List<Short>>> = _state.asStateFlow()

        /** Number of head items dropped so far; the screen subtracts it from the pager index. */
        private val _indexOffset = MutableStateFlow(0)
        val indexOffset: StateFlow<Int> = _indexOffset.asStateFlow()

        /** Absent = not resolved yet; `null` = resolved but no playable stream. */
        private val _streams = MutableStateFlow<Map<String, VideoDetails?>>(emptyMap())
        val streams: StateFlow<Map<String, VideoDetails?>> = _streams.asStateFlow()

        /** Transient continuation failure; the loaded clips stay in [state]. */
        private val _loadMoreError = MutableStateFlow<Throwable?>(null)
        val loadMoreError: StateFlow<Throwable?> = _loadMoreError.asStateFlow()

        private val _hasMore = MutableStateFlow(true)
        val hasMore: StateFlow<Boolean> = _hasMore.asStateFlow()

        /** Public baseline per clip, upgraded by an authenticated read for the settled clip. */
        private val _engagement = MutableStateFlow<Map<String, ShortEngagement>>(emptyMap())
        val engagement: StateFlow<Map<String, ShortEngagement>> = _engagement.asStateFlow()

        /** Default audio language for Shorts (from content-language setting). */
        private val _preferredAudioLanguage = MutableStateFlow("uk")
        val preferredAudioLanguage: StateFlow<String> = _preferredAudioLanguage.asStateFlow()

        /** Clips already read with the account, plus their in-flight reads. */
        private val authenticatedEngagementIds = mutableSetOf<String>()
        private val pendingEngagementIds = mutableSetOf<String>()

        /** One-off action failure; the engagement map is left untouched. */
        private val _actionError = MutableStateFlow<ShortsActionError?>(null)
        val actionError: StateFlow<ShortsActionError?> = _actionError.asStateFlow()

        init {
            viewModelScope.launch {
                settingsRepository.settings.collect { settings ->
                    _preferredAudioLanguage.value = settings.contentLanguage
                }
            }
        }

        private var continuation: String? = null
        private var loadJob: Job? = null
        private var emptyAppendRetries = 0

        private var currentIndex = 0
        private var pageChangeDebouncing = false
        private var pageChangeJob: Job? = null

        /** Bumped on refresh so a late resolution from the old feed cannot write. */
        private var resolutionGeneration = 0

        private val resolvingJobs = mutableMapOf<String, Job>()
        private val prefetchSemaphore = Semaphore(2)
        private val requestedSources = mutableSetOf<String>()

        fun load() {
            loadJob?.cancel()
            continuation = null
            emptyAppendRetries = 0
            _loadMoreError.value = null
            _hasMore.value = true
            _state.value = UiState.Loading
            loadJob =
                viewModelScope.launch {
                    repo.shortsRefresh().fold(
                        onSuccess = { page -> applyPage(page, append = false) },
                        onFailure = { error -> _state.value = UiState.Error(error) },
                    )
                }
        }

        /**
         * The settled pager index. Side effects are accepted at most once per
         * [PAGE_DEBOUNCE_MS] so a fast swipe cannot trim, prefetch or resolve twice.
         */
        fun onPageChanged(index: Int) {
            if (index < 0 || pageChangeDebouncing) return
            currentIndex = index
            pageChangeDebouncing = true
            pageChangeJob?.cancel()
            pageChangeJob =
                viewModelScope.launch {
                    delay(PAGE_DEBOUNCE_MS)
                    pageChangeDebouncing = false
                }
            trimFeed()
            prefetchIfNeeded()
            resolveCurrentClip()
            resolveAuthenticatedEngagement()
        }

        fun loadMore() {
            val current = _state.value as? UiState.Success ?: return
            val next = continuation ?: return
            if (current.isRefreshing || loadJob?.isActive == true) return
            _state.value = current.copy(isRefreshing = true)
            loadJob =
                viewModelScope.launch {
                    var token: String? = next
                    var retries = 0
                    while (token != null) {
                        var shouldContinue = false
                        repo.shorts(token).fold(
                            onSuccess = { page ->
                                _loadMoreError.value = null
                                val beforeSize = (_state.value as? UiState.Success)?.data?.size ?: 0
                                applyPage(page, append = true)
                                val afterSize = (_state.value as? UiState.Success)?.data?.size ?: 0
                                val added = afterSize > beforeSize
                                if (added) {
                                    emptyAppendRetries = 0
                                } else if (continuation != null && retries < 3) {
                                    retries += 1
                                    emptyAppendRetries = retries
                                    token = continuation
                                    shouldContinue = true
                                }
                            },
                            onFailure = { error ->
                                _loadMoreError.value = error
                                val latest = _state.value as? UiState.Success ?: current
                                _state.value = latest.copy(isRefreshing = false)
                                token = null
                            },
                        )
                        if (!shouldContinue) break
                    }
                }
        }

        fun refresh() {
            resolutionGeneration += 1
            resolvingJobs.values.forEach { it.cancel() }
            resolvingJobs.clear()
            requestedSources.clear()
            _streams.value = emptyMap()
            _engagement.value = emptyMap()
            authenticatedEngagementIds.clear()
            pendingEngagementIds.clear()
            _loadMoreError.value = null
            emptyAppendRetries = 0
            continuation = null
            _hasMore.value = true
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
                                    publishBaseline(videoId, details.engagement, generation)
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

        /** Apply a reaction to the settled clip using the params from its engagement entry. */
        fun react(kind: ReactionKind) {
            viewModelScope.launch {
                if (accounts.state.first() !is AccountState.SignedIn) {
                    _actionError.value = ShortsActionError.SignInRequired
                    return@launch
                }
                val videoId = currentVideoId() ?: return@launch
                val current = _engagement.value[videoId] ?: return@launch
                val params =
                    when (kind) {
                        ReactionKind.LIKE -> current.likeParams
                        ReactionKind.REMOVE_LIKE -> current.removeLikeParams
                        ReactionKind.DISLIKE -> current.dislikeParams
                    }
                repo.react(videoId, kind, params).fold(
                    onSuccess = {
                        _actionError.value = null
                        updateEngagement(videoId) { engagement ->
                            when (kind) {
                                ReactionKind.LIKE -> engagement.copy(liked = true, disliked = false)
                                ReactionKind.REMOVE_LIKE -> engagement.copy(liked = false)
                                ReactionKind.DISLIKE -> engagement.copy(disliked = true, liked = false)
                            }
                        }
                    },
                    onFailure = { error -> _actionError.value = ShortsActionError.Failed(error) },
                )
            }
        }

        /** Subscribe/unsubscribe uses the channel id and the params for the current state. */
        fun toggleSubscribe() {
            viewModelScope.launch {
                if (accounts.state.first() !is AccountState.SignedIn) {
                    _actionError.value = ShortsActionError.SignInRequired
                    return@launch
                }
                val videoId = currentVideoId() ?: return@launch
                val current = _engagement.value[videoId] ?: return@launch
                val channelId = current.channelId.takeIf { it.isNotBlank() } ?: return@launch
                val params = if (current.subscribed) current.unsubscribeParams else current.subscribeParams
                repo.subscribe(channelId, params).fold(
                    onSuccess = {
                        _actionError.value = null
                        updateEngagement(videoId) { it.copy(subscribed = !it.subscribed) }
                    },
                    onFailure = { error -> _actionError.value = ShortsActionError.Failed(error) },
                )
            }
        }

        fun onActionErrorShown() {
            _actionError.value = null
        }

        private fun publishStream(
            videoId: String,
            details: VideoDetails?,
            generation: Int,
        ) {
            if (generation != resolutionGeneration) return
            _streams.value = _streams.value + (videoId to details)
        }

        /** Public counts and params come from the normal details read; flags start false. */
        private fun publishBaseline(
            videoId: String,
            baseline: ShortEngagement?,
            generation: Int,
        ) {
            if (generation != resolutionGeneration || baseline == null) return
            if (videoId in authenticatedEngagementIds || _engagement.value.containsKey(videoId)) return
            _engagement.value = _engagement.value + (videoId to baseline)
        }

        /**
         * Signed-in accuracy is read only for the settled clip. No request at all
         * while signed out, and a failed read leaves the public baseline in place.
         */
        private fun resolveAuthenticatedEngagement() {
            val videoId = currentVideoId() ?: return
            if (videoId in authenticatedEngagementIds || !pendingEngagementIds.add(videoId)) return
            val generation = resolutionGeneration
            viewModelScope.launch {
                try {
                    if (accounts.state.first() !is AccountState.SignedIn) return@launch
                    val token =
                        accounts.accessToken().getOrNull()?.takeIf { it.isNotBlank() } ?: return@launch
                    repo.engagement(videoId, token).fold(
                        onSuccess = { signedIn ->
                            if (generation == resolutionGeneration) {
                                authenticatedEngagementIds += videoId
                                _engagement.value = _engagement.value + (videoId to signedIn)
                            }
                        },
                        onFailure = { /* Keep the public baseline; a later settle may retry. */ },
                    )
                } finally {
                    pendingEngagementIds.remove(videoId)
                }
            }
        }

        private fun currentVideoId(): String? = (_state.value as? UiState.Success)?.data?.getOrNull(currentIndex)?.id

        private fun updateEngagement(
            videoId: String,
            transform: (ShortEngagement) -> ShortEngagement,
        ) {
            val current = _engagement.value[videoId] ?: return
            _engagement.value = _engagement.value + (videoId to transform(current))
        }

        /** Drop the oldest head once the feed grows past the cap and the pager is deep enough. */
        private fun trimFeed() {
            val current = _state.value as? UiState.Success ?: return
            val items = current.data
            if (items.size <= MAX_FEED_ITEMS || currentIndex < KEEP_BEFORE) return
            val removed = KEEP_BEFORE.coerceAtMost(items.size - 1)
            if (removed <= 0) return

            val removedIds = items.take(removed).map { it.id }.toSet()
            removedIds.forEach { resolvingJobs.remove(it)?.cancel() }
            _streams.value = _streams.value.filterKeys { it !in removedIds }
            _engagement.value = _engagement.value.filterKeys { it !in removedIds }
            authenticatedEngagementIds.removeAll(removedIds)
            pendingEngagementIds.removeAll(removedIds)
            _state.value = UiState.Success(items.drop(removed))
            _indexOffset.value += removed
            currentIndex -= removed
        }

        private fun prefetchIfNeeded() {
            val items = (_state.value as? UiState.Success)?.data ?: return
            if (currentIndex >= items.size - PREFETCH_MARGIN) loadMore()
        }

        private fun resolveCurrentClip() {
            val items = (_state.value as? UiState.Success)?.data ?: return
            if (items.isEmpty()) return
            resolve(items[currentIndex.coerceIn(items.indices)].id)
        }

        private fun applyPage(
            page: ShortsPage,
            append: Boolean,
        ) {
            val current = _state.value as? UiState.Success<List<Short>>
            val items: List<Short> =
                if (append && current != null) {
                    ShortsMerger.merge(current.data, page)
                } else {
                    // A fresh feed keeps the endpoint order: it already contains new clips.
                    ShortsMerger.merge(emptyList<Short>(), page)
                }
            if (!append) {
                _indexOffset.value = 0
                currentIndex = 0
                pageChangeJob?.cancel()
                pageChangeDebouncing = false
                emptyAppendRetries = 0
            }
            continuation = page.continuation
            _hasMore.value = page.continuation != null
            _state.value = UiState.Success(items)
            if (append) trimFeed()
        }
    }
