package com.theioihub.ftuber.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theioihub.ftuber.data.db.dao.FeedCacheDao
import com.theioihub.ftuber.data.db.dao.VideoDao
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.domain.model.HomeCategory
import com.theioihub.ftuber.domain.model.Short
import com.theioihub.ftuber.domain.repository.PlaybackPositionRepository
import com.theioihub.ftuber.domain.repository.SettingsRepository
import com.theioihub.ftuber.domain.repository.VideoRepository
import com.theioihub.ftuber.domain.util.ShortsMerger
import com.theioihub.ftuber.ui.common.Feedback
import com.theioihub.ftuber.ui.common.UiState
import com.theioihub.ftuber.ui.common.reshuffleForRefresh
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel
    @Inject
    constructor(
        private val repo: VideoRepository,
        private val videoDao: VideoDao,
        private val feedCacheDao: FeedCacheDao,
        private val positionsRepo: PlaybackPositionRepository,
        private val settingsRepository: SettingsRepository,
    ) : ViewModel() {
        private val _state = MutableStateFlow<UiState<FeedPage>>(UiState.Loading)
        val state: StateFlow<UiState<FeedPage>> = _state.asStateFlow()

        /** Saved positions for list indicators; empty while «Позиції в списках» is OFF. */
        private val _positions = MutableStateFlow<Map<String, Long>>(emptyMap())
        val positions: StateFlow<Map<String, Long>> = _positions.asStateFlow()

        private val _feedback = MutableSharedFlow<Feedback>(extraBufferCapacity = 1)
        val feedback: Flow<Feedback> = _feedback.asSharedFlow()

        /** Real Shorts feed for the 9:16 shelf; never the ordinary Home videos. */
        private val _shorts = MutableStateFlow<List<Short>>(emptyList())
        val shorts: StateFlow<List<Short>> = _shorts.asStateFlow()

        private val _quickSearchBar = MutableStateFlow(true)
        val quickSearchBar: StateFlow<Boolean> = _quickSearchBar.asStateFlow()
        private val _notificationsEnabled = MutableStateFlow(true)
        val notificationsEnabled: StateFlow<Boolean> = _notificationsEnabled.asStateFlow()

        private val selectedCategory = MutableStateFlow(HomeCategory.FOR_YOU)
        val category: StateFlow<HomeCategory> = selectedCategory.asStateFlow()
        private var continuation: String? = null
        private var loadJob: Job? = null
        private var shortsJob: Job? = null

        /** Bumped by [refresh] so only a freshly fetched first page is reshuffled. */
        private var refreshGeneration = 0

        init {
            viewModelScope.launch {
                // all() is a suspend repository read, so it must be opened in a coroutine.
                combine(
                    positionsRepo.all(),
                    settingsRepository.settings.map { it.positionsInLists },
                ) { saved, enabled -> if (enabled) saved else emptyMap() }
                    .collect { _positions.value = it }
            }
            viewModelScope.launch {
                settingsRepository.settings.collect { s ->
                    _quickSearchBar.value = s.quickSearchBar
                    _notificationsEnabled.value = s.newNotifications
                }
            }
            viewModelScope.launch {
                selectedCategory
                    .flatMapLatest { category -> videoDao.observeByKey(cacheKey(category)) }
                    .distinctUntilChanged()
                    .collect { cached ->
                        if (cached.isEmpty()) return@collect
                        when (val current = _state.value) {
                            is UiState.Loading ->
                                _state.value = UiState.Success(FeedPage(cached, null), isRefreshing = true)

                            is UiState.Success ->
                                if (current.data.items.isEmpty()) {
                                    _state.value = current.copy(data = FeedPage(cached, null), isRefreshing = true)
                                }

                            is UiState.Error -> Unit
                        }
                    }
            }
            load(selectedCategory.value, continuation = null, append = false)
            loadShorts()
        }

        /** The shelf uses the dedicated Shorts endpoint, including its live/clip filtering. */
        private fun loadShorts() {
            shortsJob?.cancel()
            val generation = refreshGeneration
            shortsJob =
                viewModelScope.launch {
                    val showShorts = settingsRepository.settings.first().popularVideos
                    if (!showShorts) {
                        _shorts.value = emptyList()
                        return@launch
                    }
                    repo.shortsRefresh().fold(
                        onSuccess = { page ->
                            val firstPage = page.copy(items = reshuffleForRefresh(page.items, generation))
                            _shorts.value = ShortsMerger.merge(emptyList(), firstPage)
                        },
                        onFailure = { _shorts.value = emptyList() },
                    )
                }
        }

        fun select(category: HomeCategory) {
            if (category == selectedCategory.value) return
            refreshGeneration = 0
            selectedCategory.value = category
            loadJob?.cancel()
            loadJob =
                viewModelScope.launch {
                    val cached = videoDao.observeByKey(cacheKey(category)).first()
                    _state.value =
                        if (cached.isNotEmpty()) {
                            UiState.Success(FeedPage(cached, null), isRefreshing = true)
                        } else {
                            UiState.Loading
                        }
                    fetch(category, continuation = null, append = false)
                }
        }

        fun refresh() {
            refreshGeneration += 1
            load(selectedCategory.value, continuation = null, append = false)
            loadShorts()
        }

        fun loadMore() {
            val current = _state.value as? UiState.Success ?: return
            val next = current.data.continuation ?: return
            if (current.isRefreshing) return
            load(selectedCategory.value, continuation = next, append = true)
        }

        private fun load(
            category: HomeCategory,
            continuation: String?,
            append: Boolean,
        ) {
            loadJob?.cancel()
            loadJob =
                viewModelScope.launch {
                    val current = _state.value
                    if (append && current is UiState.Success) {
                        _state.value = current.copy(isRefreshing = true)
                    } else if (!append && current is UiState.Success) {
                        // Refresh keeps the old content visible while the new page is fetched.
                        _state.value = current.copy(isRefreshing = true)
                    }
                    fetch(category, continuation, append)
                }
        }

        private suspend fun fetch(
            category: HomeCategory,
            continuation: String?,
            append: Boolean,
        ) {
            repo.home(category, continuation).fold(
                onSuccess = { page -> applySuccess(category, page, append) },
                onFailure = { error -> applyFailure(error, append) },
            )
        }

        private suspend fun applySuccess(
            category: HomeCategory,
            page: FeedPage,
            append: Boolean,
        ) {
            val existing = if (append) (_state.value as? UiState.Success)?.data?.items.orEmpty() else emptyList()
            // Only the first page is reshuffled; continuation pages keep their order.
            val source =
                if (append) page else page.copy(items = reshuffleForRefresh(page.items, refreshGeneration))
            val items = if (append) (existing + source.items).distinctBy { it.id } else source.items
            val merged = source.copy(items = items)

            if (source.items.isNotEmpty()) videoDao.upsertAll(source.items)
            feedCacheDao.put(cacheKey(category), items.map { it.id }, System.currentTimeMillis())

            this@HomeViewModel.continuation = merged.continuation
            _state.value = UiState.Success(merged, isRefreshing = false)
        }

        private fun applyFailure(
            error: Throwable,
            append: Boolean,
        ) {
            val current = _state.value
            if (current is UiState.Success && current.data.items.isNotEmpty()) {
                _state.value = current.copy(isRefreshing = false)
                _feedback.tryEmit(if (append) Feedback.LoadMoreFailed else Feedback.LoadFailed)
            } else {
                _state.value = UiState.Error(error)
            }
        }

        private fun cacheKey(category: HomeCategory): String = "home:${category.name}"
    }
