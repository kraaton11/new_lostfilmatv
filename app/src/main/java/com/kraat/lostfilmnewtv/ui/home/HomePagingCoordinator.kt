package com.kraat.lostfilmnewtv.ui.home

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Пагинация и повторные загрузки главной: полноэкранный retry, повтор страницы
 * после мягкой ошибки и догрузка по достижению конца ленты.
 * Вынесено из HomeViewModel без изменения поведения: состояние остаётся в VM,
 * координатор только читает uiState и запускает загрузки существующих лоадеров
 * через колбэки.
 */
@Suppress("LongParameterList")
internal class HomePagingCoordinator(
    private val uiState: MutableStateFlow<HomeUiState>,
    private val loadPage: (pageNumber: Int, isPagingRequest: Boolean) -> Unit,
    private val loadMovies: (pageNumber: Int, isPagingRequest: Boolean) -> Unit,
    private val loadSeriesCatalog: (pageNumber: Int, isPagingRequest: Boolean) -> Unit,
    private val loadFavorites: (
        pageNumber: Int,
        isPagingRequest: Boolean,
    ) -> Unit,
    private val loadNewFavorites: () -> Unit,
) {
    @Suppress("ReturnCount")
    internal fun onRetry() {
        when (uiState.value.selectedMode) {
            HomeFeedMode.Favorites -> {
                if (uiState.value.showFavoriteSeries) {
                    loadFavorites(1, false)
                    return
                }
                val md = uiState.value.modeData(HomeFeedMode.Favorites)
                if (md.pagingErrorMessage == null ||
                    md.isPaging ||
                    !md.hasNextPage ||
                    md.contentState !is HomeModeContentState.Content
                ) {
                    return
                }
                loadFavorites(md.nextPage, true)
            }
            HomeFeedMode.Movies -> {
                loadMovies(1, false)
                return
            }
            HomeFeedMode.Series -> {
                loadSeriesCatalog(1, false)
                return
            }
            HomeFeedMode.AllNew -> {
                if (uiState.value.newFavoritesStatus is HomeModeContentState.Error) {
                    loadNewFavorites()
                    return
                }
            }
        }
        loadPage(1, false)
        loadMovies(1, false)
        loadSeriesCatalog(1, false)
        loadFavorites(1, false)
    }

    @Suppress("ReturnCount", "CyclomaticComplexMethod")
    internal fun onPagingRetry() {
        val state = uiState.value
        val mode = state.selectedMode
        val md = state.modeData(mode)
        when (mode) {
            HomeFeedMode.AllNew -> {
                if (md.pagingErrorMessage == null ||
                    md.isPaging ||
                    state.isInitialLoading
                ) {
                    return
                }
                loadPage(md.nextPage, true)
            }
            HomeFeedMode.Movies -> {
                if (md.pagingErrorMessage == null || md.isPaging || !md.hasNextPage) return
                loadMovies(md.nextPage, true)
            }
            HomeFeedMode.Favorites -> {
                if (md.pagingErrorMessage == null ||
                    md.isPaging ||
                    !md.hasNextPage ||
                    md.contentState !is HomeModeContentState.Content
                ) {
                    return
                }
                loadFavorites(md.nextPage, true)
            }
            HomeFeedMode.Series -> {
                if (md.pagingErrorMessage == null || md.isPaging || !md.hasNextPage) return
                loadSeriesCatalog(md.nextPage, true)
            }
        }
    }

    @Suppress("ReturnCount", "CyclomaticComplexMethod")
    internal fun onEndReached() {
        val state = uiState.value
        val mode = state.selectedMode
        val md = state.modeData(mode)
        when (mode) {
            HomeFeedMode.AllNew -> {
                if (md.pagingErrorMessage != null) return
                if (state.isInitialLoading ||
                    md.isPaging ||
                    !state.canPageNewFeed ||
                    state.fullScreenErrorMessage != null
                ) {
                    return
                }
                loadPage(md.nextPage, true)
            }
            HomeFeedMode.Movies -> {
                if (md.isPaging ||
                    !md.hasNextPage ||
                    md.contentState !is HomeModeContentState.Content
                ) {
                    return
                }
                loadMovies(md.nextPage, true)
            }
            HomeFeedMode.Favorites -> {
                if (md.isPaging ||
                    !md.hasNextPage ||
                    md.pagingErrorMessage != null ||
                    md.contentState !is HomeModeContentState.Content
                ) {
                    return
                }
                loadFavorites(md.nextPage, true)
            }
            HomeFeedMode.Series -> {
                if (md.isPaging ||
                    !md.hasNextPage ||
                    md.contentState !is HomeModeContentState.Content
                ) {
                    return
                }
                loadSeriesCatalog(md.nextPage, true)
            }
        }
    }
}
