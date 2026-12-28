package com.kraat.lostfilmnewtv.ui.home

import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult
import com.kraat.lostfilmnewtv.data.model.sameFavoriteCards
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Загрузка и перезапуск ленты избранного. Вынесено из HomeViewModel:
 * состояние и токен запросов остаются в VM, лоадер владеет только Job
 * и применяет результаты через переданные колбэки.
 */
internal class HomeFavoritesLoader(
    private val strings: AppStrings,
    private val favoritesRepository: FavoritesRepository,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val uiState: MutableStateFlow<HomeUiState>,
    private val resolveSelection: (HomeUiState) -> HomeUiState,
    private val focusTracker: HomeFocusTracker,
    private val loadSeriesCatalog: (Int, Boolean, HomeFeedMode) -> Unit,
    private val isFavoritesRailVisible: () -> Boolean,
) {
    private var loadJob: Job? = null

    @Volatile
    internal var requestToken: Long = 0

    internal fun cancel() {
        requestToken++
        loadJob?.cancel()
    }

    internal fun restartFavorites(
        sort: CatalogSort? = null,
        updateSelection: (HomeUiState) -> HomeUiState = { it },
    ) {
        focusTracker.update { focus ->
            focus.copy(
                rememberedItemKeyByMode = focus.rememberedItemKeyByMode - HomeFeedMode.Favorites,
                selectedItemKey = focus.selectedItemKey.takeUnless {
                    uiState.value.selectedMode ==
                        HomeFeedMode.Favorites
                },
            )
        }
        cancel()
        uiState.update {
            updateSelection(it).copy(
                rememberedItemKeyByMode = it.rememberedItemKeyByMode - HomeFeedMode.Favorites,
            ).updateMode(HomeFeedMode.Favorites) { data ->
                HomeModeData(
                    isVisible = data.isVisible,
                    catalogSort = sort ?: data.catalogSort,
                    contentState = if (data.isVisible) {
                        HomeModeContentState.Loading
                    } else {
                        HomeModeContentState.Empty
                    },
                )
            }.let(resolveSelection)
        }
    }

    internal fun loadFavorites(
        pageNumber: Int = 1,
        isPagingRequest: Boolean = false,
        retainVisibleItemsOnFailure: Boolean = false,
    ) {
        val initial = uiState.value
        if (!initial.isFavoritesRailVisible) return
        val demand = uiState.demandFor(HomeFeedMode.Favorites)
        if (initial.showFavoriteSeries) {
            loadSeriesCatalog(pageNumber, isPagingRequest, HomeFeedMode.Favorites)
            return
        }
        val revision = favoritesRepository.sessionRevision
        val filter = initial.favoriteReleaseFilter
        val latestOnly = initial.latestFavoriteEpisodesOnly
        val previousHasNextPage = initial.favoritesHasNextPage
        requestToken += 1
        val capturedToken = requestToken
        if (!isPagingRequest) {
            loadJob?.cancel()
        }
        uiState.update { state ->
            state.updateMode(HomeFeedMode.Favorites) { md ->
                md.copy(
                    isPaging = isPagingRequest,
                    pagingErrorMessage = null,
                    hasNextPage = isPagingRequest && md.hasNextPage,
                    contentState = if (isPagingRequest ||
                        md.items.isNotEmpty() ||
                        retainVisibleItemsOnFailure
                    ) {
                        md.contentState
                    } else {
                        HomeModeContentState.Loading
                    },
                )
            }
        }
        loadJob = scope.launch(ioDispatcher + demand) {
            val releases = favoritesRepository.observeFavoriteReleases(
                pageNumber = pageNumber,
                filter = filter,
                latestOnly = latestOnly,
            )
            var incompletePage = false
            releases.onEach { result ->
                incompletePage = result is FavoriteReleasesResult.Partial &&
                    (isPagingRequest || result.items.isEmpty())
            }.onCompletion { error ->
                if (error == null && incompletePage) emit(FavoriteReleasesResult.Unavailable())
            }.collect { result ->
                if (this@HomeFavoritesLoader.requestToken != capturedToken) {
                    return@collect
                }
                uiState.update { state ->
                    if (this@HomeFavoritesLoader.requestToken != capturedToken) return@update state
                    if (favoritesRepository.sessionRevision != revision) return@update state
                    if (
                        state.showFavoriteSeries ||
                        state.favoriteReleaseFilter != filter ||
                        state.latestFavoriteEpisodesOnly != latestOnly
                    ) {
                        return@update state
                    }
                    val md = state.modeData(HomeFeedMode.Favorites)
                    when (result) {
                        is FavoriteReleasesResult.Partial -> {
                            if (isPagingRequest) state else applyPartial(state, result)
                        }
                        is FavoriteReleasesResult.Success -> {
                            val updatedItems = if (isPagingRequest) {
                                val seen = md.items.mapTo(hashSetOf()) { it.detailsUrl }
                                val added = result.items.filter { seen.add(it.detailsUrl) }
                                if (added.isEmpty()) md.items else md.items + added
                            } else if (md.items.sameFavoriteCards(result.items)) {
                                md.items
                            } else {
                                result.items
                            }
                            val samePage = !md.isPaging &&
                                md.nextPage == result.pageNumber + 1 &&
                                md.hasNextPage == result.hasNextPage
                            val sameItems = updatedItems === md.items &&
                                state.favoriteSeriesCount == result.favoriteSeriesCount
                            if (sameItems &&
                                samePage &&
                                md.contentState is HomeModeContentState.Content
                            ) {
                                return@update state
                            }
                            val favoriteState = if (updatedItems.isEmpty()) {
                                HomeModeContentState.Empty
                            } else {
                                HomeModeContentState.Content(updatedItems)
                            }
                            state.copy(
                                favoriteSeriesCount = result.favoriteSeriesCount,
                            ).updateMode(HomeFeedMode.Favorites) {
                                it.copy(
                                    items = updatedItems,
                                    contentState = favoriteState,
                                    isPaging = false,
                                    pagingErrorMessage = null,
                                    nextPage = result.pageNumber + 1,
                                    hasNextPage = result.hasNextPage,
                                )
                            }.let { if (updatedItems === md.items) it else resolveSelection(it) }
                        }
                        is FavoriteReleasesResult.Unavailable -> {
                            val fallback = strings[R.string.home_favorites_load_failed]
                            val keepItems = retainVisibleItemsOnFailure ||
                                (!isPagingRequest && md.items.isNotEmpty())
                            if (!result.requiresLogin && keepItems) {
                                return@update state.updateMode(HomeFeedMode.Favorites) {
                                    it.copy(isPaging = false, hasNextPage = previousHasNextPage)
                                }
                            }
                            if (!result.requiresLogin && isPagingRequest && md.items.isNotEmpty()) {
                                return@update state.updateMode(HomeFeedMode.Favorites) {
                                    it.copy(
                                        isPaging = false,
                                        pagingErrorMessage = result.message ?: fallback,
                                    )
                                }
                            }
                            val favoriteState = when {
                                result.message.isNullOrBlank() ->
                                    HomeModeContentState.Error(fallback)
                                result.requiresLogin ->
                                    HomeModeContentState.LoginRequired(result.message)
                                else -> HomeModeContentState.Error(result.message)
                            }
                            state.copy(
                                favoriteSeriesCount = null,
                            ).updateMode(HomeFeedMode.Favorites) {
                                it.copy(
                                    items = emptyList(),
                                    contentState = favoriteState,
                                    isPaging = false,
                                    pagingErrorMessage = null,
                                )
                            }.let(resolveSelection)
                        }
                    }
                }
            }
        }
    }

    private fun applyPartial(
        state: HomeUiState,
        result: FavoriteReleasesResult.Partial,
    ): HomeUiState {
        if (result.items.isEmpty()) return state
        val md = state.modeData(HomeFeedMode.Favorites)
        val counted = if (state.favoriteSeriesCount == result.favoriteSeriesCount) {
            state
        } else {
            state.copy(favoriteSeriesCount = result.favoriteSeriesCount)
        }
        val keepCurrent = if (md.contentState is HomeModeContentState.Content) {
            val selected = focusTracker.state.value.selectedItemKey ?: state.selectedItemKey
            val losesFocus = selected != null &&
                result.items.none { it.detailsUrl == selected } &&
                md.items.any { it.detailsUrl == selected }
            md.items.sameFavoriteCards(result.items) ||
                (state.selectedMode == HomeFeedMode.Favorites && losesFocus)
        } else {
            false
        }
        return if (keepCurrent) {
            counted
        } else {
            counted.updateMode(HomeFeedMode.Favorites) {
                it.copy(
                    items = result.items,
                    contentState = HomeModeContentState.Content(result.items),
                    isPaging = false,
                )
            }.let(resolveSelection)
        }
    }
}
