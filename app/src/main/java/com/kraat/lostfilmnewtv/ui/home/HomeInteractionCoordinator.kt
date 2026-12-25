package com.kraat.lostfilmnewtv.ui.home

import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val NEW_FAVORITES_MIN_ITEMS = 7
private const val NEW_FAVORITES_PREFETCH_ITEMS = 3

/**
 * Взаимодействия главной: фокус карточек, отметки просмотра, фильтры избранного
 * и догрузка отфильтрованной ленты «новые». Вынесено из HomeViewModel без
 * изменения поведения: состояние остаётся в VM, координатор только применяет
 * трансформации состояния и запускает загрузки через колбэки.
 */
@Suppress("LongParameterList")
internal class HomeInteractionCoordinator(
    private val strings: AppStrings,
    private val favoritesRepository: FavoritesRepository,
    private val preferencesStore: PlaybackPreferencesStore,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val uiState: MutableStateFlow<HomeUiState>,
    private val resolveSelection: (HomeUiState) -> HomeUiState,
    private val focusTracker: HomeFocusTracker,
    private val focusedItemKey: () -> String?,
    private val clock: () -> Long,
    private val isStarted: () -> Boolean,
    private val loadFavorites: (Boolean) -> Unit,
    private val restartFavorites: ((HomeUiState) -> HomeUiState) -> Unit,
    private val onEndReached: () -> Unit,
) {
    private var newFavoritesJob: Job? = null
    private val releaseFilterWriteJobs = mutableMapOf<HomeFeedMode, Job>()

    internal fun onItemFocused(itemKey: String) {
        val state = uiState.value
        val mode = itemMode(state, itemKey)
        val index = state.itemsForMode(mode).indexOfFirst { it.detailsUrl == itemKey }
        focusTracker.onItemFocused(mode, state.selectedMode, itemKey, index.coerceAtLeast(0))
        if (mode == HomeFeedMode.AllNew && state.newReleaseFilter == ReleaseWatchFilter.Favorites) {
            continueFilteredNewFeed()
        }
    }

    @Suppress("ComplexCondition", "SpreadOperator")
    internal fun onItemWatchedStateChanged(detailsUrl: String, isWatched: Boolean) {
        uiState.update { state ->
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
            ).let(resolveSelection)
        }
        continueFilteredNewFeed()
        val state = uiState.value
        if (isStarted() &&
            state.isFavoritesRailVisible &&
            !state.showFavoriteSeries &&
            state.favoriteReleaseFilter != ReleaseWatchFilter.All
        ) {
            loadFavorites(state.favoriteItems.isNotEmpty())
        }
    }

    internal fun onReleaseFilterSelected(filter: ReleaseWatchFilter) {
        val state = uiState.value
        when (state.selectedMode) {
            HomeFeedMode.Favorites -> if (filter != ReleaseWatchFilter.Favorites) {
                onFavoriteFilterSelected(filter)
            }
            HomeFeedMode.AllNew -> {
                if (state.newReleaseFilter == filter) return
                persistReleaseFilter(HomeFeedMode.AllNew, filter)
                focusTracker.update {
                    it.copy(
                        rememberedItemKeyByMode = it.rememberedItemKeyByMode - HomeFeedMode.AllNew,
                        selectedItemKey = null,
                    )
                }
                newFavoritesJob?.cancel()
                if (filter == ReleaseWatchFilter.Favorites) {
                    loadNewFavorites()
                } else {
                    uiState.update {
                        it.copy(
                            newReleaseFilter = filter,
                            favoriteSeriesPaths = emptySet(),
                            newFavoritesStatus = null,
                            newFavoritesToday = null,
                        ).let(resolveSelection)
                    }
                    continueFilteredNewFeed()
                }
            }
            else -> Unit
        }
    }

    internal fun loadNewFavorites(firstPageLoad: Job? = null) {
        newFavoritesJob?.cancel()
        val today = Instant.ofEpochMilli(clock()).atZone(ZoneId.systemDefault()).toLocalDate()
        uiState.update {
            it.copy(
                newReleaseFilter = ReleaseWatchFilter.Favorites,
                favoriteSeriesPaths = emptySet(),
                newFavoritesStatus = HomeModeContentState.Loading,
                newFavoritesToday = today,
            ).let(resolveSelection)
        }
        newFavoritesJob = scope.launch {
            val (paths, status) = try {
                val paths =
                    withContext(ioDispatcher) { favoritesRepository.loadFavoriteSeriesPaths() }
                val login = if (paths == null) {
                    HomeModeContentState.LoginRequired(strings[R.string.details_sign_in_required])
                } else {
                    null
                }
                paths.orEmpty() to login
            } catch (_: IOException) {
                val message = strings[R.string.home_favorites_load_failed]
                emptySet<String>() to HomeModeContentState.Error(message)
            }
            // Подгрузка избранного не должна отменять обновление первой страницы при запуске.
            firstPageLoad?.join()
            uiState.update {
                it.copy(
                    favoriteSeriesPaths = paths,
                    newFavoritesStatus = status,
                ).let(resolveSelection)
            }
            continueFilteredNewFeed()
        }
    }

    @Suppress("ComplexCondition")
    internal fun continueFilteredNewFeed(previousVisibleCount: Int = 0) {
        val state = uiState.value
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
            val focusedKey = focusedItemKey()
            val focusedIndex = visibleItems.indexOfFirst { it.detailsUrl == focusedKey }
            targetCount = maxOf(
                NEW_FAVORITES_MIN_ITEMS,
                focusedIndex + 1 + NEW_FAVORITES_PREFETCH_ITEMS,
            )
        }
        if (visibleItems.size < targetCount || visibleItems.size <= previousVisibleCount) {
            onEndReached()
        }
    }

    private fun onFavoriteFilterSelected(filter: ReleaseWatchFilter) {
        val state = uiState.value
        if (state.selectedMode != HomeFeedMode.Favorites ||
            state.showFavoriteSeries ||
            state.favoriteReleaseFilter == filter
        ) {
            return
        }
        persistReleaseFilter(HomeFeedMode.Favorites, filter)
        restartFavorites { it.copy(favoriteReleaseFilter = filter) }
    }

    internal fun onFavoriteSeriesSelected(showSeries: Boolean) {
        val state = uiState.value
        if (state.selectedMode != HomeFeedMode.Favorites ||
            state.showFavoriteSeries == showSeries
        ) {
            return
        }
        scope.launch(ioDispatcher) {
            preferencesStore.writeHomeFavoriteSeriesEnabled(showSeries)
        }
        restartFavorites { it.copy(showFavoriteSeries = showSeries) }
    }

    internal fun cancelNewFavorites() {
        newFavoritesJob?.cancel()
    }

    private fun persistReleaseFilter(mode: HomeFeedMode, filter: ReleaseWatchFilter) {
        releaseFilterWriteJobs.remove(mode)?.cancel()
        releaseFilterWriteJobs[mode] = scope.launch(ioDispatcher) {
            preferencesStore.writeReleaseFilter(mode, filter)
        }
    }
}
