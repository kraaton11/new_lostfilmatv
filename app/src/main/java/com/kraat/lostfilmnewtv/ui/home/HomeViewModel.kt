package com.kraat.lostfilmnewtv.ui.home

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.network.lostFilmAdmission
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.di.IoDispatcher
import com.kraat.lostfilmnewtv.di.MainDispatcher
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelSyncManager
import com.kraat.lostfilmnewtv.updates.AppUpdateCoordinator
import com.kraat.lostfilmnewtv.updates.SavedAppUpdate
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val RAIL_LOAD_DELAY_MS = 300L

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val strings: AppStrings,
    private val repository: LostFilmRepository,
    private val favoritesRepository: FavoritesRepository,
    private val savedStateHandle: SavedStateHandle,
    private val preferencesStore: PlaybackPreferencesStore,
    private val homeChannelSyncManager: HomeChannelSyncManager,
    private val appUpdateCoordinator: AppUpdateCoordinator,
    @MainDispatcher private val mainDispatcher: CoroutineDispatcher,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    internal var clock: () -> Long = { System.currentTimeMillis() }

    private val initialSelectedMode: HomeFeedMode
        get() = preferencesStore.readHomeSelectedFeedMode()

    private val initialFavoritesRailVisible: Boolean
        get() = preferencesStore.readHomeFavoritesRailEnabled()

    private val initialMoviesModeVisible: Boolean
        get() = preferencesStore.readHomeMoviesEnabled()

    private val initialSeriesModeVisible: Boolean
        get() = preferencesStore.readHomeSeriesEnabled()

    private val initialHomeMenuLabelsEnabled: Boolean
        get() = preferencesStore.readHomeMenuLabelsEnabled()

    private val initialUiState = HomeUiState(
        selectedItemKey = savedStateHandle[FOCUS_KEY],
        isInitialLoading = true,
        selectedMode = resolvedInitialMode(
            initialSelectedMode = initialSelectedMode,
            isFavoritesVisible = initialFavoritesRailVisible,
            isMoviesVisible = initialMoviesModeVisible,
            isSeriesVisible = initialSeriesModeVisible,
        ),
        availableModes = availableModes(
            isFavoritesVisible = initialFavoritesRailVisible,
            isMoviesVisible = initialMoviesModeVisible,
            isSeriesVisible = initialSeriesModeVisible,
        ),
        allNewModeState = HomeModeContentState.Loading,
        favoritesModeState = if (initialFavoritesRailVisible) {
            HomeModeContentState.Loading
        } else {
            HomeModeContentState.Empty
        },
        seriesModeState = HomeModeContentState.Loading,
        isFavoritesRailVisible = initialFavoritesRailVisible,
        isMoviesModeVisible = initialMoviesModeVisible,
        isSeriesModeVisible = initialSeriesModeVisible,
        isHomeMenuLabelsEnabled = initialHomeMenuLabelsEnabled,
        isHomeMenuAutoHideEnabled = preferencesStore.readHomeMenuAutoHideEnabled(),
        isHomeScheduleEnabled = preferencesStore.readHomeScheduleEnabled(),
        isHomeHistoryEnabled = preferencesStore.readHomeHistoryEnabled(),
        isHomeFiltersEnabled = preferencesStore.readHomeFiltersEnabled(),
    ).copy(
        newReleaseFilter = preferencesStore.readReleaseFilter(HomeFeedMode.AllNew)
            .takeUnless { it == ReleaseWatchFilter.Favorites } ?: ReleaseWatchFilter.All,
        latestFavoriteEpisodesOnly = preferencesStore.readLatestFavoriteEpisodesOnly(),
        showFavoriteSeries = preferencesStore.readHomeFavoriteSeriesEnabled(),
        favoriteReleaseFilter = preferencesStore.readReleaseFilter(HomeFeedMode.Favorites),
    ).updateModes(
        HomeFeedMode.Favorites to
            { it.copy(catalogSort = preferencesStore.readCatalogSort(HomeFeedMode.Favorites)) },
        HomeFeedMode.Movies to
            { it.copy(catalogSort = preferencesStore.readCatalogSort(HomeFeedMode.Movies)) },
        HomeFeedMode.Series to {
            it.copy(
                catalogSort = preferencesStore.readCatalogSort(HomeFeedMode.Series),
                seriesStatus = preferencesStore.readSeriesStatus(),
            )
        },
    ).withResolvedHomeSelection()

    private val _uiState = MutableStateFlow(initialUiState)
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val focusTracker = HomeFocusTracker(initialUiState, savedStateHandle)
    val focusState: StateFlow<HomeFocusState> = focusTracker.state

    private val _selectedNavItem = MutableStateFlow(NavItem.HOME)
    val selectedNavItem: StateFlow<NavItem> = _selectedNavItem.asStateFlow()

    val savedAppUpdate: StateFlow<SavedAppUpdate?> = appUpdateCoordinator.savedUpdateState

    private fun HomeUiState.resolveSelection(): HomeUiState =
        withResolvedHomeSelection(focusState.value)

    private fun updateFocusFromResolvedState(state: HomeUiState) {
        focusTracker.restore(state)
    }

    private var started = false
    private var favoriteRequestToken = 0L
    private val interactionCoordinator: HomeInteractionCoordinator

    private val feedLoader = HomeFeedLoader(
        repository = repository,
        scope = viewModelScope,
        ioDispatcher = ioDispatcher,
        uiState = _uiState,
        resolveSelection = { it.resolveSelection() },
        homeChannelSyncManager = homeChannelSyncManager,
        onFreshAllNewContent = { lastAllNewRefreshAt = it ?: clock() },
        focusedKey = { focusState.value.selectedItemKey },
        continueFilteredFeed = { visibleCount ->
            interactionCoordinator.continueFilteredNewFeed(visibleCount)
        },
    )

    private val previewLoader = HomeReleasePreviewLoader(
        strings = strings,
        repository = repository,
        ioDispatcher = ioDispatcher,
    )

    private val catalogLoader: HomeCatalogLoader

    private val favoritesLoader = HomeFavoritesLoader(
        strings = strings,
        favoritesRepository = favoritesRepository,
        scope = viewModelScope,
        ioDispatcher = ioDispatcher,
        uiState = _uiState,
        resolveSelection = { it.resolveSelection() },
        focusTracker = focusTracker,
        loadSeriesCatalog = { pageNumber, isPaging, mode ->
            catalogLoader.loadSeriesCatalog(pageNumber, isPaging, mode)
        },
        isFavoritesRailVisible = { _uiState.value.isFavoritesRailVisible },
    )

    init {
        catalogLoader = HomeCatalogLoader(
            repository = repository,
            preferencesStore = preferencesStore,
            scope = viewModelScope,
            ioDispatcher = ioDispatcher,
            uiState = _uiState,
            resolveSelection = { it.resolveSelection() },
            currentFavoritesRequestToken = { favoriteRequestToken },
            nextFavoritesRequestToken = {
                favoritesLoader.cancel()
                ++favoriteRequestToken
            },
        )
        interactionCoordinator = HomeInteractionCoordinator(
            preferencesStore = preferencesStore,
            scope = viewModelScope,
            ioDispatcher = ioDispatcher,
            uiState = _uiState,
            resolveSelection = { it.resolveSelection() },
            focusTracker = focusTracker,
            isStarted = { started },
            loadFavorites = { retain -> loadFavorites(retainVisibleItemsOnFailure = retain) },
            restartFavorites = { updateSelection ->
                restartFavorites(updateSelection = updateSelection)
            },
            onEndReached = ::onEndReached,
        )
    }

    private var lastAllNewRefreshAt = 0L
    private var favoriteSessionRevision = favoritesRepository.sessionRevision

    private val lifecycleCoordinator = HomeLifecycleCoordinator(
        mainDispatcher = mainDispatcher,
        preferencesStore = preferencesStore,
        scope = viewModelScope,
        ioDispatcher = ioDispatcher,
        uiState = _uiState,
        resolveSelection = { it.resolveSelection() },
        clock = { clock() },
        isStarted = { started },
        markStarted = { started = true },
        lastAllNewRefreshAt = { lastAllNewRefreshAt },
        isAllNewLoading = { feedLoader.isActive() },
        refreshFavoritesIfSessionChanged = {
            if (favoriteSessionRevision != favoritesRepository.sessionRevision) {
                onFavoriteContentInvalidated()
            }
        },
        restartFavorites = { updateSelection ->
            restartFavorites(updateSelection = updateSelection)
        },
        awaitRailSelection = {
            // После отмены таймера следующее нажатие могло запустить новый.
            while (railJob?.isActive == true) railJob?.join()
        },
        loadFirstPage = { loadPage(pageNumber = 1, isPagingRequest = false) },
        loadCatalogForMode = { mode ->
            when (mode) {
                HomeFeedMode.Movies -> catalogLoader.loadMovies(
                    pageNumber = 1,
                    isPagingRequest = false,
                )
                HomeFeedMode.Series -> catalogLoader.loadSeriesCatalog(
                    pageNumber = 1,
                    isPagingRequest = false,
                )
                else -> Unit
            }
        },
        loadFavorites = { loadFavorites() },
        cancelCatalog = { mode ->
            if (mode == HomeFeedMode.Favorites) favoritesLoader.cancel()
            catalogLoader.cancel(mode)
        },
    )

    private val pagingCoordinator = HomePagingCoordinator(
        uiState = _uiState,
        loadPage = { pageNumber, isPagingRequest -> loadPage(pageNumber, isPagingRequest) },
        loadMovies = { pageNumber, isPagingRequest ->
            catalogLoader.loadMovies(pageNumber, isPagingRequest)
        },
        loadSeriesCatalog = { pageNumber, isPagingRequest ->
            catalogLoader.loadSeriesCatalog(pageNumber, isPagingRequest)
        },
        loadFavorites = { pageNumber, isPagingRequest ->
            loadFavorites(pageNumber, isPagingRequest)
        },
    )

    private var watchedChangesJob: Job? = null
    private var continueWriteJob: Job? = null

    fun onStart() {
        lifecycleCoordinator.onStart(initialSelectedMode)
        if (watchedChangesJob != null) return
        watchedChangesJob = viewModelScope.launch {
            repository.observeEpisodeWatchedChanges().collect { change ->
                onItemWatchedStateChanged(change.detailsUrl, change.isWatched)
            }
        }
    }

    fun onResume() = lifecycleCoordinator.onResume()

    fun onRetry() = pagingCoordinator.onRetry()

    fun onPagingRetry() = pagingCoordinator.onPagingRetry()

    fun onEndReached() {
        if (railOrigin == null) pagingCoordinator.onEndReached() else pendingPaging = true
    }

    suspend fun loadReleasePreview(detailsUrl: String): HomeReleasePreview =
        previewLoader.loadReleasePreview(detailsUrl)

    private val seriesPrefetch = SeriesEntryPrefetch(viewModelScope) { url ->
        withContext(ioDispatcher) { repository.resolveSeriesEntryUrl(url) }
    }

    fun onSeriesFocus(url: String?) = seriesPrefetch.focus(url)

    fun onSeriesOpening(url: String) = seriesPrefetch.opening(url)

    fun onCardFocused(url: String, index: Int) = interactionCoordinator.onItemFocused(url, index)

    fun onItemFocused(itemKey: String) = interactionCoordinator.onItemFocused(itemKey)

    fun onNavItemSelected(item: NavItem) {
        _selectedNavItem.update { item }
    }

    fun onItemWatchedStateChanged(detailsUrl: String, isWatched: Boolean) =
        interactionCoordinator.onItemWatchedStateChanged(detailsUrl, isWatched)

    fun onFavoritesRailVisibilityChanged(isVisible: Boolean) =
        onHomeModeVisibilityChanged(HomeFeedMode.Favorites, isVisible)

    fun onHomeModeVisibilityChanged(mode: HomeFeedMode, isVisible: Boolean) =
        lifecycleCoordinator.onHomeModeVisibilityChanged(mode, isVisible)

    fun onHomeMenuLabelsVisibilityChanged(isVisible: Boolean) =
        lifecycleCoordinator.onHomeMenuLabelsVisibilityChanged(isVisible)

    fun onFavoriteContentInvalidated() {
        if (!started) return
        favoriteSessionRevision = favoritesRepository.sessionRevision
        favoriteRequestToken++
        favoritesLoader.cancel()
        catalogLoader.cancel(HomeFeedMode.Favorites)
        _uiState.update { state ->
            state.copy(favoriteSeriesCount = null)
                .updateMode(HomeFeedMode.Favorites) {
                    it.copy(
                        items = emptyList(),
                        contentState = HomeModeContentState.Loading,
                        hasNextPage = false,
                    )
                }
                .resolveSelection()
        }
        if (_uiState.value.isFavoritesRailVisible) loadFavorites()
        val series = _uiState.value.modeData(HomeFeedMode.Series)
        if (series.isVisible &&
            series.seriesStatus == SeriesStatus.Favorites &&
            !lifecycleCoordinator.isDeferred(HomeFeedMode.Series)
        ) {
            lifecycleCoordinator.markRequested(HomeFeedMode.Series)
            catalogLoader.loadSeriesCatalog(pageNumber = 1, isPagingRequest = false)
        }
    }

    fun onFavoriteStateChanged(detailsUrl: String, isFavorite: Boolean) {
        if (!started) return
        _uiState.update { state ->
            if (state.showFavoriteSeries) return@update state
            val updatedFavoriteItems = applyOptimisticFavoriteChange(
                currentFavoriteItems = state.favoriteItems,
                allNewItems = state.items,
                detailsUrl = detailsUrl,
                isFavorite = isFavorite,
            ).let { items ->
                state.favoriteReleaseFilter.apply(items)
            }
            state.updateMode(HomeFeedMode.Favorites) { md ->
                md.copy(
                    items = updatedFavoriteItems,
                    contentState = md.contentState.optimisticallyUpdateFavoriteItems(
                        updatedFavoriteItems,
                    ),
                )
            }.resolveSelection()
        }
        if (_uiState.value.isFavoritesRailVisible) loadFavorites(retainVisibleItemsOnFailure = true)
        val series = _uiState.value.modeData(HomeFeedMode.Series)
        if (series.isVisible &&
            series.seriesStatus == SeriesStatus.Favorites &&
            !lifecycleCoordinator.isDeferred(HomeFeedMode.Series)
        ) {
            lifecycleCoordinator.markRequested(HomeFeedMode.Series)
            catalogLoader.loadSeriesCatalog(pageNumber = 1, isPagingRequest = false)
        }
    }

    fun readContinueFilter() = preferencesStore.readContinueFilter()

    fun readContinueAllEpisodes() = preferencesStore.readContinueAllEpisodes()

    fun onContinueOptionsSelected(filter: ContinueFilter, allEpisodes: Boolean) {
        continueWriteJob?.cancel()
        continueWriteJob = viewModelScope.launch(ioDispatcher) {
            preferencesStore.writeContinueOptions(filter, allEpisodes)
        }
    }

    fun onContinuingChanged(continuing: Boolean) {
        if (_uiState.value.isContinuing == continuing) return
        _uiState.update { it.copy(isContinuing = continuing) }
        if (!continuing && started && railOrigin == null) {
            lifecycleCoordinator.loadPendingMode(_uiState.value.selectedMode)
            interactionCoordinator.continueFilteredNewFeed()
        }
    }

    // До остановки ввода меняется только видимая лента. Очередь загрузок остаётся целой.
    private var railOrigin: HomeFeedMode? = null
    private var railJob: Job? = null
    private var pendingPaging = false

    fun onRailModeSelected(mode: HomeFeedMode) {
        if (mode !in _uiState.value.availableModes) return
        railJob?.cancel()
        pendingPaging = false
        if (railOrigin == null) railOrigin = _uiState.value.selectedMode
        showMode(mode)
        railJob = viewModelScope.launch(mainDispatcher) {
            delay(RAIL_LOAD_DELAY_MS)
            if (_uiState.value.selectedMode == mode) {
                commitMode(mode, persist = mode != railOrigin)
            }
            railOrigin = null
            if (pendingPaging && _uiState.value.activeMode == mode) onEndReached()
            pendingPaging = false
        }
    }

    fun cancelRailSelection() {
        val origin = railOrigin ?: return
        railJob?.cancel()
        railOrigin = null
        pendingPaging = false
        showMode(origin)
    }

    fun onModeSelected(mode: HomeFeedMode) {
        railJob?.cancel()
        railOrigin = null
        pendingPaging = false
        showMode(mode)
        commitMode(mode, persist = true)
    }

    private fun showMode(mode: HomeFeedMode) {
        _uiState.update { state ->
            if (mode == state.selectedMode || mode !in state.availableModes) {
                state
            } else {
                // Сбрасываем запомненную позицию фокуса для целевого режима,
                // чтобы при переключении фокус всегда вставал на первую карточку.
                focusTracker.update { focus ->
                    focus.copy(
                        rememberedItemKeyByMode = focus.rememberedItemKeyByMode - mode,
                        selectedItemKey = null,
                    )
                }
                val resolved = state.copy(selectedMode = mode).resolveSelection()
                updateFocusFromResolvedState(resolved)
                resolved
            }
        }
        lostFilmAdmission.reconsider()
    }

    private fun commitMode(mode: HomeFeedMode, persist: Boolean) {
        if (persist) {
            viewModelScope.launch(ioDispatcher) {
                preferencesStore.writeHomeSelectedFeedMode(mode)
            }
        }
        if (_uiState.value.selectedMode == mode) lifecycleCoordinator.loadPendingMode(mode)
        if (mode == HomeFeedMode.AllNew) interactionCoordinator.continueFilteredNewFeed()
    }

    private fun loadPage(pageNumber: Int, isPagingRequest: Boolean) {
        feedLoader.loadPage(pageNumber, isPagingRequest)
    }

    fun onReleaseFilterSelected(filter: ReleaseWatchFilter) =
        onReleaseFilterSelected(_uiState.value.selectedMode, filter)

    fun onReleaseFilterSelected(mode: HomeFeedMode, filter: ReleaseWatchFilter) {
        val previous = _uiState.value
        interactionCoordinator.onReleaseFilterSelected(filter, mode)
        if (previous.activeMode != HomeFeedMode.AllNew &&
            previous.newReleaseFilter != _uiState.value.newReleaseFilter
        ) {
            lifecycleCoordinator.deferPendingNewFeed()
        }
    }

    fun onLatestFavoriteEpisodesSelected(latestOnly: Boolean) =
        interactionCoordinator.onLatestFavoriteEpisodesSelected(latestOnly)

    fun onToggleFavoriteEpisodes() = interactionCoordinator.onToggleFavoriteEpisodes()

    fun onFavoriteSeriesSelected(showSeries: Boolean) =
        interactionCoordinator.onFavoriteSeriesSelected(showSeries)

    private fun restartFavorites(
        sort: CatalogSort? = null,
        updateSelection: (HomeUiState) -> HomeUiState = { it },
    ) {
        favoriteRequestToken++
        catalogLoader.cancel(HomeFeedMode.Favorites)
        favoritesLoader.restartFavorites(sort, updateSelection)
        if (shouldLoadSelection(HomeFeedMode.Favorites)) loadFavorites()
    }

    private fun shouldLoadSelection(mode: HomeFeedMode): Boolean {
        if (!started || railOrigin != null || _uiState.value.activeMode != mode) {
            lifecycleCoordinator.deferUntilOpen(mode)
            return false
        }
        lifecycleCoordinator.markRequested(mode)
        return true
    }

    private fun loadFavorites(
        pageNumber: Int = 1,
        isPagingRequest: Boolean = false,
        retainVisibleItemsOnFailure: Boolean = false,
    ) {
        if (lifecycleCoordinator.isDeferred(HomeFeedMode.Favorites)) return
        lifecycleCoordinator.markRequested(HomeFeedMode.Favorites)
        favoritesLoader.loadFavorites(pageNumber, isPagingRequest, retainVisibleItemsOnFailure)
    }

    fun onCatalogSortSelected(sort: CatalogSort) =
        onCatalogSortSelected(_uiState.value.selectedMode, sort)

    fun onCatalogSortSelected(mode: HomeFeedMode, sort: CatalogSort) {
        val state = _uiState.value
        val data = state.modeData(mode)
        if (data.catalogSort == sort || !state.acceptsSort(mode, sort)) return
        if (mode == HomeFeedMode.Favorites) {
            catalogLoader.persistSelection(mode, sort, data.seriesStatus)
            restartFavorites(sort = sort)
        } else {
            catalogLoader.restartCatalog(mode, sort, data.seriesStatus, shouldLoadSelection(mode))
        }
    }

    fun onSeriesStatusSelected(status: SeriesStatus) {
        val state = _uiState.value
        val data = state.modeData(HomeFeedMode.Series)
        if (data.seriesStatus == status) return

        val sort = when {
            status == SeriesStatus.Completed -> CatalogSort.CompletionDate
            data.catalogSort == CatalogSort.CompletionDate -> CatalogSort.Newest
            else -> data.catalogSort
        }
        val mode = HomeFeedMode.Series
        catalogLoader.restartCatalog(mode, sort, status, shouldLoadSelection(mode))
    }
}
