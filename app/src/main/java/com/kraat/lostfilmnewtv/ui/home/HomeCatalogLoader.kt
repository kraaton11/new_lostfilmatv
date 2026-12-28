package com.kraat.lostfilmnewtv.ui.home

import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Загрузка каталогов (фильмы/сериалы/избранные серии) и перезапуск по сортировке/статусу.
 * Вынесено из HomeViewModel без изменения поведения: состояние и токен избранного
 * остаются в VM, лоадер владеет Job-ами каталогов и применяет результаты.
 */
@Suppress("LongParameterList")
internal class HomeCatalogLoader(
    private val repository: LostFilmRepository,
    private val preferencesStore: PlaybackPreferencesStore,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val uiState: MutableStateFlow<HomeUiState>,
    private val resolveSelection: (HomeUiState) -> HomeUiState,
    private val currentFavoritesRequestToken: () -> Long,
    private val nextFavoritesRequestToken: () -> Long,
) {
    internal enum class FeedLoad { Movies, Series, Favorites }

    private val feedLoads = mutableMapOf<FeedLoad, Job>()
    private val catalogSelectionWriteJobs = mutableMapOf<HomeFeedMode, Job>()

    internal fun cancel(mode: HomeFeedMode) {
        val feed = when (mode) {
            HomeFeedMode.Movies -> FeedLoad.Movies
            HomeFeedMode.Series -> FeedLoad.Series
            HomeFeedMode.Favorites -> FeedLoad.Favorites
            HomeFeedMode.AllNew -> return
        }
        feedLoads[feed]?.cancel()
    }

    internal fun loadMovies(pageNumber: Int, isPagingRequest: Boolean) {
        loadCatalogPage(HomeFeedMode.Movies, pageNumber, isPagingRequest)
    }

    internal fun loadSeriesCatalog(
        pageNumber: Int,
        isPagingRequest: Boolean,
        mode: HomeFeedMode = HomeFeedMode.Series,
    ) {
        loadCatalogPage(mode, pageNumber, isPagingRequest)
    }

    internal fun persistSelection(mode: HomeFeedMode, sort: CatalogSort, status: SeriesStatus) {
        catalogSelectionWriteJobs.remove(mode)?.cancel()
        catalogSelectionWriteJobs[mode] = scope.launch(ioDispatcher) {
            preferencesStore.writeCatalogSelection(mode, sort, status)
        }
    }

    internal fun restartCatalog(
        mode: HomeFeedMode,
        sort: CatalogSort,
        status: SeriesStatus,
        loadNow: Boolean = true,
    ) {
        when (mode) {
            HomeFeedMode.Movies -> feedLoads[FeedLoad.Movies]?.cancel()
            HomeFeedMode.Series -> feedLoads[FeedLoad.Series]?.cancel()
            else -> return
        }
        persistSelection(mode, sort, status)
        uiState.update {
            it.copy(rememberedItemKeyByMode = it.rememberedItemKeyByMode - mode)
                .updateMode(mode) { data ->
                    HomeModeData(
                        isVisible = data.isVisible,
                        catalogSort = sort,
                        seriesStatus = status,
                    )
                }
                .let(resolveSelection)
        }
        if (!loadNow) return
        when (mode) {
            HomeFeedMode.Movies -> loadMovies(pageNumber = 1, isPagingRequest = false)
            HomeFeedMode.Series -> loadSeriesCatalog(pageNumber = 1, isPagingRequest = false)
            else -> Unit
        }
    }

    @Suppress("CyclomaticComplexMethod", "ComplexCondition", "LongMethod")
    private fun loadCatalogPage(mode: HomeFeedMode, pageNumber: Int, isPagingRequest: Boolean) {
        val feed = when (mode) {
            HomeFeedMode.Movies -> FeedLoad.Movies
            HomeFeedMode.Series -> FeedLoad.Series
            HomeFeedMode.Favorites -> FeedLoad.Favorites
            HomeFeedMode.AllNew -> return
        }
        val selection = uiState.value.modeData(mode)
        if (!selection.isVisible) return
        val demand = uiState.demandFor(mode)
        val isMovies = mode == HomeFeedMode.Movies
        val isFavorites = mode == HomeFeedMode.Favorites
        val requestToken = if (isFavorites) {
            nextFavoritesRequestToken()
        } else {
            null
        }
        val status = if (isFavorites) SeriesStatus.Favorites else selection.seriesStatus
        if (!isPagingRequest) {
            feedLoads[feed]?.cancel()
        }
        uiState.update { state ->
            state.updateMode(mode) { data ->
                data.copy(
                    isPaging = isPagingRequest,
                    pagingErrorMessage = null,
                    contentState = if (isPagingRequest) {
                        data.contentState
                    } else {
                        HomeModeContentState.Loading
                    },
                )
            }
        }
        feedLoads[feed] = scope.launch(ioDispatcher + demand) {
            val result = if (isMovies) {
                repository.loadMovies(pageNumber, selection.catalogSort)
            } else {
                repository.loadSeriesCatalog(pageNumber, selection.catalogSort, status)
            }
            ensureActive()
            uiState.update { state ->
                val current = state.modeData(mode)
                if (isFavorites &&
                    (
                        !state.showFavoriteSeries ||
                            !current.isVisible ||
                            currentFavoritesRequestToken() != requestToken
                        )
                ) {
                    return@update state
                }
                if (current.catalogSort != selection.catalogSort ||
                    (!isMovies && current.seriesStatus != selection.seriesStatus)
                ) {
                    return@update state
                }
                state.updateMode(mode) {
                    it.applyCatalogPage(result, isPagingRequest, allowLoginRequired = !isMovies)
                }.let(resolveSelection)
            }
        }
    }
}
