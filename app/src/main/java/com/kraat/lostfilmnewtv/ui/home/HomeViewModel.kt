package com.kraat.lostfilmnewtv.ui.home

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.parser.LOSTFILM_OVERVIEW_SOURCE
import com.kraat.lostfilmnewtv.data.repository.DetailsResult
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.data.repository.SeriesOverviewResult
import com.kraat.lostfilmnewtv.di.IoDispatcher
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelSyncManager
import com.kraat.lostfilmnewtv.updates.AppUpdateCoordinator
import com.kraat.lostfilmnewtv.updates.SavedAppUpdate
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val HOME_RESUME_REFRESH_INTERVAL_MS = 30 * 60 * 1000L
private const val NEW_FAVORITES_MIN_ITEMS = 7
private const val NEW_FAVORITES_PREFETCH_ITEMS = 3

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: LostFilmRepository,
    private val favoritesRepository: FavoritesRepository,
    private val savedStateHandle: SavedStateHandle,
    private val preferencesStore: PlaybackPreferencesStore,
    private val homeChannelSyncManager: HomeChannelSyncManager,
    private val appUpdateCoordinator: AppUpdateCoordinator,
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
    ).copy(
        newReleaseFilter = preferencesStore.readReleaseFilter(HomeFeedMode.AllNew),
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

    private val focusTracker =
        HomeFocusTracker(initialUiState, savedStateHandle, viewModelScope, ioDispatcher)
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
    private enum class FeedLoad { AllNew, NewFavorites, Favorites, Movies, Series }

    private val feedLoads = ConcurrentHashMap<FeedLoad, Job>()
    private val feedLoader = HomeFeedLoader(
        repository = repository,
        scope = viewModelScope,
        ioDispatcher = ioDispatcher,
        uiState = _uiState,
        resolveSelection = { it.resolveSelection() },
        homeChannelSyncManager = homeChannelSyncManager,
        onFreshAllNewContent = { lastAllNewRefreshAt = clock() },
        continueFilteredFeed = { visibleCount -> continueFilteredNewFeed(visibleCount) },
    )

    private val catalogLoader: HomeCatalogLoader

    private val favoritesLoader = HomeFavoritesLoader(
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
                favoritesLoader.requestToken++
                ++favoriteRequestToken
            },
        )
    }

    private var lastAllNewRefreshAt = 0L
    private var favoriteSessionRevision = favoritesRepository.sessionRevision

    fun onStart() {
        if (started) {
            if (favoriteSessionRevision != favoritesRepository.sessionRevision) {
                onFavoriteContentInvalidated()
            }
            onResume()
            return
        }
        started = true
        if (initialSelectedMode !in _uiState.value.availableModes) {
            viewModelScope.launch(ioDispatcher) {
                preferencesStore.writeHomeSelectedFeedMode(HomeFeedMode.AllNew)
            }
        }
        loadPage(pageNumber = 1, isPagingRequest = false)
        if (_uiState.value.newReleaseFilter == ReleaseWatchFilter.Favorites) {
            loadNewFavorites(firstPageLoad = feedLoads[FeedLoad.AllNew])
        }
        if (_uiState.value.isMoviesModeVisible) {
            catalogLoader.loadMovies(pageNumber = 1, isPagingRequest = false)
        }
        if (_uiState.value.isSeriesModeVisible) {
            catalogLoader.loadSeriesCatalog(
                pageNumber = 1,
                isPagingRequest = false,
            )
        }
        if (_uiState.value.isFavoritesRailVisible) loadFavorites()
    }

    fun onResume() {
        if (!started) return
        val showFavoriteSeries = preferencesStore.readHomeFavoriteSeriesEnabled()
        if (_uiState.value.showFavoriteSeries != showFavoriteSeries) {
            restartFavorites { it.copy(showFavoriteSeries = showFavoriteSeries) }
        }
        val now = clock()
        val state = _uiState.value
        if (state.newReleaseFilter == ReleaseWatchFilter.Favorites) {
            val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
            if (today != state.newFavoritesToday) {
                _uiState.update { it.copy(newFavoritesToday = today).resolveSelection() }
            }
        }
        if (feedLoads[FeedLoad.AllNew]?.isActive == true) return

        if (now - lastAllNewRefreshAt < HOME_RESUME_REFRESH_INTERVAL_MS) return

        loadPage(pageNumber = 1, isPagingRequest = false)
    }

    fun onRetry() {
        when (_uiState.value.selectedMode) {
            HomeFeedMode.Favorites -> {
                if (_uiState.value.showFavoriteSeries) {
                    loadFavorites()
                    return
                }
                val md = _uiState.value.modeData(HomeFeedMode.Favorites)
                if (md.pagingErrorMessage == null ||
                    md.isPaging ||
                    !md.hasNextPage ||
                    md.contentState !is HomeModeContentState.Content
                ) {
                    return
                }
                loadFavorites(pageNumber = md.nextPage, isPagingRequest = true)
            }
            HomeFeedMode.Movies -> {
                catalogLoader.loadMovies(pageNumber = 1, isPagingRequest = false)
                return
            }
            HomeFeedMode.Series -> {
                catalogLoader.loadSeriesCatalog(pageNumber = 1, isPagingRequest = false)
                return
            }
            HomeFeedMode.AllNew -> {
                if (_uiState.value.newFavoritesStatus is HomeModeContentState.Error) {
                    loadNewFavorites()
                    return
                }
            }
        }
        loadPage(pageNumber = 1, isPagingRequest = false)
        catalogLoader.loadMovies(pageNumber = 1, isPagingRequest = false)
        catalogLoader.loadSeriesCatalog(pageNumber = 1, isPagingRequest = false)
        loadFavorites()
    }

    fun onPagingRetry() {
        val state = _uiState.value
        val mode = state.selectedMode
        val md = state.modeData(mode)
        when (mode) {
            HomeFeedMode.AllNew -> {
                if (md.pagingErrorMessage == null ||
                    md.isPaging ||
                    state.isInitialLoading ||
                    !md.hasNextPage
                ) {
                    return
                }
                loadPage(pageNumber = md.nextPage, isPagingRequest = true)
            }
            HomeFeedMode.Movies -> {
                if (md.pagingErrorMessage == null || md.isPaging || !md.hasNextPage) return
                catalogLoader.loadMovies(pageNumber = md.nextPage, isPagingRequest = true)
            }
            HomeFeedMode.Favorites -> {
                if (md.pagingErrorMessage == null ||
                    md.isPaging ||
                    !md.hasNextPage ||
                    md.contentState !is HomeModeContentState.Content
                ) {
                    return
                }
                loadFavorites(pageNumber = md.nextPage, isPagingRequest = true)
            }
            HomeFeedMode.Series -> {
                if (md.pagingErrorMessage == null || md.isPaging || !md.hasNextPage) return
                catalogLoader.loadSeriesCatalog(pageNumber = md.nextPage, isPagingRequest = true)
            }
        }
    }

    fun onEndReached() {
        val state = _uiState.value
        val mode = state.selectedMode
        val md = state.modeData(mode)
        when (mode) {
            HomeFeedMode.AllNew -> {
                if (state.isInitialLoading ||
                    md.isPaging ||
                    !state.canPageNewFeed ||
                    state.fullScreenErrorMessage != null
                ) {
                    return
                }
                loadPage(pageNumber = md.nextPage, isPagingRequest = true)
            }
            HomeFeedMode.Movies -> {
                if (md.isPaging ||
                    !md.hasNextPage ||
                    md.contentState !is HomeModeContentState.Content
                ) {
                    return
                }
                catalogLoader.loadMovies(pageNumber = md.nextPage, isPagingRequest = true)
            }
            HomeFeedMode.Favorites -> {
                if (md.isPaging ||
                    !md.hasNextPage ||
                    md.pagingErrorMessage != null ||
                    md.contentState !is HomeModeContentState.Content
                ) {
                    return
                }
                loadFavorites(pageNumber = md.nextPage, isPagingRequest = true)
            }
            HomeFeedMode.Series -> {
                if (md.isPaging ||
                    !md.hasNextPage ||
                    md.contentState !is HomeModeContentState.Content
                ) {
                    return
                }
                catalogLoader.loadSeriesCatalog(pageNumber = md.nextPage, isPagingRequest = true)
            }
        }
    }

    suspend fun loadReleasePreview(detailsUrl: String): HomeReleasePreview =
        withContext(ioDispatcher) {
            val isSeriesOverview =
                detailsUrl.contains("/series/") && !detailsUrl.contains("/episode_")
            val result = when {
                isSeriesOverview -> null
                detailsUrl.contains("/movies/") -> repository.loadMovieDetailsPreview(detailsUrl)
                else -> repository.loadDetailsPreview(detailsUrl)
            }
            val details = (result as? DetailsResult.Success)?.details
            if (details?.kind == ReleaseKind.MOVIE) {
                // Movie pages store their synopsis in the shared details description field.
                return@withContext HomeReleasePreview(
                    description = details.episodeOverviewRu?.takeIf { it.isNotBlank() },
                    backdropUrl =
                    details.backdropUrl ?: details.posterUrl.takeIf { it.isNotBlank() },
                    movieMetadata = details.movieMetadata,
                    movieYear = details.originalReleaseYear,
                )
            }
            val episodeOverview = details
                ?.takeIf { it.episodeOverviewSource == LOSTFILM_OVERVIEW_SOURCE }
                ?.episodeOverviewRu
                ?.takeIf { it.isNotBlank() }
            if (episodeOverview !=
                null
            ) {
                return@withContext HomeReleasePreview(episodeOverview, details?.backdropUrl)
            }

            val seriesOverview = (
                repository.loadSeriesOverview(
                    detailsUrl,
                ) as? SeriesOverviewResult.Success
                )?.overview
            val description = seriesOverview?.descriptionRu?.takeIf { it.isNotBlank() }
                ?: seriesOverview?.plotRu?.takeIf { it.isNotBlank() }
            HomeReleasePreview(
                description = if (isSeriesOverview) {
                    description
                } else {
                    description?.let {
                        "О сериале · $it"
                    }
                },
                backdropUrl =
                details?.backdropUrl ?: seriesOverview?.backdropUrl ?: seriesOverview?.posterUrl,
                seriesOverview = seriesOverview.takeIf { isSeriesOverview },
            )
        }

    fun onItemFocused(itemKey: String) {
        val state = _uiState.value
        val mode = itemMode(state, itemKey)
        focusTracker.onItemFocused(mode, state.selectedMode, itemKey)

        if (mode == HomeFeedMode.AllNew && state.newReleaseFilter == ReleaseWatchFilter.Favorites) {
            continueFilteredNewFeed()
        }
    }

    fun onNavItemSelected(item: NavItem) {
        _selectedNavItem.update { item }
    }

    fun onItemWatchedStateChanged(detailsUrl: String, isWatched: Boolean) {
        _uiState.update { state ->
            state.updateModes(
                *HomeFeedMode.entries.map { mode ->
                    mode to { md: HomeModeData ->
                        val items = md.items.updateWatched(detailsUrl, isWatched)
                        val updatedItems = if (mode == HomeFeedMode.Favorites &&
                            !state.showFavoriteSeries
                        ) {
                            state.favoriteReleaseFilter.apply(items)
                        } else {
                            items
                        }
                        md.copy(
                            items = updatedItems,
                            contentState = md.contentState.updateItems(updatedItems),
                        )
                    }
                }.toTypedArray(),
            ).resolveSelection()
        }
        continueFilteredNewFeed()
        val state = _uiState.value
        if (started &&
            state.isFavoritesRailVisible &&
            !state.showFavoriteSeries &&
            state.favoriteReleaseFilter != ReleaseWatchFilter.All
        ) {
            loadFavorites(retainVisibleItemsOnFailure = state.favoriteItems.isNotEmpty())
        }
    }

    fun onFavoritesRailVisibilityChanged(isVisible: Boolean) {
        onHomeModeVisibilityChanged(HomeFeedMode.Favorites, isVisible)
    }

    fun onHomeModeVisibilityChanged(mode: HomeFeedMode, isVisible: Boolean) {
        if (mode == HomeFeedMode.AllNew) return
        if (_uiState.value.modeData(mode).isVisible == isVisible) return

        when (mode) {
            HomeFeedMode.Favorites -> viewModelScope.launch(ioDispatcher) {
                preferencesStore.writeHomeFavoritesRailEnabled(isVisible)
            }
            HomeFeedMode.Movies -> viewModelScope.launch(ioDispatcher) {
                preferencesStore.writeHomeMoviesEnabled(isVisible)
            }
            HomeFeedMode.Series -> viewModelScope.launch(ioDispatcher) {
                preferencesStore.writeHomeSeriesEnabled(isVisible)
            }
            HomeFeedMode.AllNew -> Unit
        }

        catalogLoader.cancel(mode)
        val shouldPersistFallback = _uiState.value.selectedMode == mode && !isVisible
        _uiState.update { state ->
            val selectedMode = if (state.selectedMode == mode &&
                !isVisible
            ) {
                HomeFeedMode.AllNew
            } else {
                state.selectedMode
            }
            state.copy(selectedMode = selectedMode).updateMode(mode) { md ->
                if (isVisible) {
                    md.copy(isVisible = true)
                } else {
                    md.copy(
                        items = emptyList(),
                        contentState = HomeModeContentState.Empty,
                        isVisible = false,
                    )
                }
            }.resolveSelection()
        }
        if (shouldPersistFallback) {
            viewModelScope.launch(ioDispatcher) {
                preferencesStore.writeHomeSelectedFeedMode(HomeFeedMode.AllNew)
            }
        }
        if (started && isVisible) {
            when (mode) {
                HomeFeedMode.Favorites -> loadFavorites()
                HomeFeedMode.Movies -> catalogLoader.loadMovies(
                    pageNumber = 1,
                    isPagingRequest = false,
                )
                HomeFeedMode.Series -> catalogLoader.loadSeriesCatalog(
                    pageNumber = 1,
                    isPagingRequest = false,
                )
                HomeFeedMode.AllNew -> Unit
            }
        }
    }

    fun onHomeMenuLabelsVisibilityChanged(isVisible: Boolean) {
        viewModelScope.launch(ioDispatcher) {
            preferencesStore.writeHomeMenuLabelsEnabled(isVisible)
        }
        _uiState.update { it.copy(isHomeMenuLabelsEnabled = isVisible) }
    }

    fun onFavoriteContentInvalidated() {
        if (!started) return
        favoriteSessionRevision = favoritesRepository.sessionRevision
        if (_uiState.value.newReleaseFilter == ReleaseWatchFilter.Favorites) loadNewFavorites()
        favoriteRequestToken++
        favoritesLoader.requestToken++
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
        if (series.isVisible && series.seriesStatus == SeriesStatus.Favorites) {
            catalogLoader.loadSeriesCatalog(pageNumber = 1, isPagingRequest = false)
        }
    }

    fun onFavoriteStateChanged(detailsUrl: String, isFavorite: Boolean) {
        if (!started) return
        if (_uiState.value.newReleaseFilter == ReleaseWatchFilter.Favorites) loadNewFavorites()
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
        if (series.isVisible && series.seriesStatus == SeriesStatus.Favorites) {
            catalogLoader.loadSeriesCatalog(pageNumber = 1, isPagingRequest = false)
        }
    }

    fun onModeSelected(mode: HomeFeedMode) {
        viewModelScope.launch(ioDispatcher) {
            preferencesStore.writeHomeSelectedFeedMode(mode)
        }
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
        if (mode == HomeFeedMode.AllNew) continueFilteredNewFeed()
    }

    private fun loadPage(pageNumber: Int, isPagingRequest: Boolean) {
        feedLoader.loadPage(pageNumber, isPagingRequest)
    }

    fun onReleaseFilterSelected(filter: ReleaseWatchFilter) {
        val state = _uiState.value
        when (state.selectedMode) {
            HomeFeedMode.Favorites -> if (filter !=
                ReleaseWatchFilter.Favorites
            ) {
                onFavoriteFilterSelected(filter)
            }
            HomeFeedMode.AllNew -> {
                if (state.newReleaseFilter == filter) return
                viewModelScope.launch(ioDispatcher) {
                    preferencesStore.writeReleaseFilter(HomeFeedMode.AllNew, filter)
                }
                focusTracker.update {
                    it.copy(
                        rememberedItemKeyByMode = it.rememberedItemKeyByMode - HomeFeedMode.AllNew,
                        selectedItemKey = null,
                    )
                }
                feedLoads[FeedLoad.NewFavorites]?.cancel()
                if (filter == ReleaseWatchFilter.Favorites) {
                    loadNewFavorites()
                } else {
                    _uiState.update {
                        it.copy(
                            newReleaseFilter = filter,
                            favoriteSeriesPaths = emptySet(),
                            newFavoritesStatus = null,
                            newFavoritesToday = null,
                        ).resolveSelection()
                    }
                    continueFilteredNewFeed()
                }
            }
            else -> Unit
        }
    }

    private fun loadNewFavorites(firstPageLoad: Job? = null) {
        feedLoads[FeedLoad.NewFavorites]?.cancel()
        val today = Instant.ofEpochMilli(clock()).atZone(ZoneId.systemDefault()).toLocalDate()
        _uiState.update {
            it.copy(
                newReleaseFilter = ReleaseWatchFilter.Favorites,
                favoriteSeriesPaths = emptySet(),
                newFavoritesStatus = HomeModeContentState.Loading,
                newFavoritesToday = today,
            ).resolveSelection()
        }
        feedLoads[FeedLoad.NewFavorites] = viewModelScope.launch {
            val (paths, status) = try {
                val paths =
                    withContext(ioDispatcher) { favoritesRepository.loadFavoriteSeriesPaths() }
                paths.orEmpty() to if (paths == null) HomeModeContentState.LoginRequired() else null
            } catch (_: IOException) {
                emptySet<String>() to HomeModeContentState.Error("Не удалось загрузить избранное")
            }
            // Подгрузка избранного не должна отменять обновление первой страницы при запуске.
            firstPageLoad?.join()
            _uiState.update {
                it.copy(favoriteSeriesPaths = paths, newFavoritesStatus = status).resolveSelection()
            }
            continueFilteredNewFeed()
        }
    }

    private fun continueFilteredNewFeed(previousVisibleCount: Int = 0) {
        val state = _uiState.value
        val data = state.modeData(HomeFeedMode.AllNew)
        if (state.selectedMode != HomeFeedMode.AllNew ||
            state.newReleaseFilter == ReleaseWatchFilter.All ||
            !state.canPageNewFeed ||
            data.isPaging ||
            data.contentState !is HomeModeContentState.Content ||
            data.pagingErrorMessage != null
        ) {
            return
        }

        val visibleItems = state.visibleNewItems
        var targetCount = 0
        if (state.newReleaseFilter == ReleaseWatchFilter.Favorites) {
            val focusedKey = focusState.value.selectedItemKey
            val focusedIndex = visibleItems.indexOfFirst { it.detailsUrl == focusedKey }
            targetCount =
                maxOf(NEW_FAVORITES_MIN_ITEMS, focusedIndex + 1 + NEW_FAVORITES_PREFETCH_ITEMS)
        }
        if (visibleItems.size < targetCount || visibleItems.size <= previousVisibleCount) {
            onEndReached()
        }
    }

    private fun onFavoriteFilterSelected(filter: ReleaseWatchFilter) {
        val state = _uiState.value
        if (state.selectedMode != HomeFeedMode.Favorites ||
            state.showFavoriteSeries ||
            state.favoriteReleaseFilter == filter
        ) {
            return
        }
        viewModelScope.launch(ioDispatcher) {
            preferencesStore.writeReleaseFilter(HomeFeedMode.Favorites, filter)
        }
        restartFavorites { it.copy(favoriteReleaseFilter = filter) }
    }

    fun onFavoriteSeriesSelected(showSeries: Boolean) {
        val state = _uiState.value
        if (state.selectedMode != HomeFeedMode.Favorites ||
            state.showFavoriteSeries == showSeries
        ) {
            return
        }
        viewModelScope.launch(ioDispatcher) {
            preferencesStore.writeHomeFavoriteSeriesEnabled(showSeries)
        }
        restartFavorites { it.copy(showFavoriteSeries = showSeries) }
    }

    private fun restartFavorites(
        sort: CatalogSort? = null,
        updateSelection: (HomeUiState) -> HomeUiState = { it },
    ) {
        favoritesLoader.restartFavorites(sort, updateSelection)
    }

    private fun loadFavorites(
        pageNumber: Int = 1,
        isPagingRequest: Boolean = false,
        retainVisibleItemsOnFailure: Boolean = false,
    ) {
        favoritesLoader.loadFavorites(pageNumber, isPagingRequest, retainVisibleItemsOnFailure)
    }

    fun onCatalogSortSelected(sort: CatalogSort) {
        val state = _uiState.value
        val mode = state.selectedMode
        val data = state.modeData(mode)
        if (data.catalogSort == sort) return
        if (mode == HomeFeedMode.Favorites && state.showFavoriteSeries) {
            viewModelScope.launch(ioDispatcher) {
                preferencesStore.writeCatalogSelection(mode, sort, data.seriesStatus)
            }
            restartFavorites(sort = sort)
        } else {
            catalogLoader.restartCatalog(mode, sort, data.seriesStatus)
        }
    }

    fun onSeriesStatusSelected(status: SeriesStatus) {
        val state = _uiState.value
        val data = state.modeData(HomeFeedMode.Series)
        if (state.selectedMode != HomeFeedMode.Series || data.seriesStatus == status) return

        val sort = when {
            status == SeriesStatus.Completed -> CatalogSort.CompletionDate
            data.catalogSort == CatalogSort.CompletionDate -> CatalogSort.Newest
            else -> data.catalogSort
        }
        catalogLoader.restartCatalog(HomeFeedMode.Series, sort, status)
    }
}
