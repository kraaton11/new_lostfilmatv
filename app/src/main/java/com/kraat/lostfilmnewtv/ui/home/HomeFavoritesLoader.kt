package com.kraat.lostfilmnewtv.ui.home

import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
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

    internal var requestToken: Long = 0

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
        requestToken++
        loadJob?.cancel()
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
        if (uiState.value.isFavoritesRailVisible) loadFavorites()
    }

    internal fun loadFavorites(
        pageNumber: Int = 1,
        isPagingRequest: Boolean = false,
        retainVisibleItemsOnFailure: Boolean = false,
    ) {
        if (uiState.value.showFavoriteSeries) {
            loadSeriesCatalog(pageNumber, isPagingRequest, HomeFeedMode.Favorites)
            return
        }
        val filter = uiState.value.favoriteReleaseFilter
        val previousHasNextPage = uiState.value.favoritesHasNextPage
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
                    contentState = if (isPagingRequest || retainVisibleItemsOnFailure) {
                        md.contentState
                    } else {
                        HomeModeContentState.Loading
                    },
                )
            }
        }
        loadJob = scope.launch(ioDispatcher) {
            favoritesRepository.observeFavoriteReleases(pageNumber, filter).collect { result ->
                if (this@HomeFavoritesLoader.requestToken != capturedToken) {
                    return@collect
                }
                uiState.update { state ->
                    if (state.showFavoriteSeries ||
                        state.favoriteReleaseFilter != filter ||
                        this@HomeFavoritesLoader.requestToken != capturedToken
                    ) {
                        return@update state
                    }
                    val md = state.modeData(HomeFeedMode.Favorites)
                    when (result) {
                        is FavoriteReleasesResult.Partial -> {
                            if (isPagingRequest) return@update state
                            val updatedItems = result.items
                            val favoriteState = if (updatedItems.isEmpty()) {
                                md.contentState // keep Loading while streaming
                            } else {
                                HomeModeContentState.Content(updatedItems)
                            }
                            state.updateMode(HomeFeedMode.Favorites) {
                                it.copy(
                                    items = updatedItems,
                                    contentState = favoriteState,
                                    isPaging = false,
                                )
                            }.let(resolveSelection)
                        }
                        is FavoriteReleasesResult.Success -> {
                            val updatedItems = if (isPagingRequest) {
                                (md.items + result.items).distinctBy { it.detailsUrl }
                            } else {
                                result.items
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
                            }.let(resolveSelection)
                        }
                        is FavoriteReleasesResult.Unavailable -> {
                            val fallback = strings[R.string.home_favorites_load_failed]
                            if (retainVisibleItemsOnFailure) {
                                return@update state.updateMode(HomeFeedMode.Favorites) {
                                    it.copy(isPaging = false, hasNextPage = previousHasNextPage)
                                }.let(resolveSelection)
                            }
                            if (isPagingRequest && md.items.isNotEmpty()) {
                                return@update state.updateMode(HomeFeedMode.Favorites) {
                                    it.copy(
                                        isPaging = false,
                                        pagingErrorMessage = result.message ?: fallback,
                                    )
                                }.let(resolveSelection)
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
}
