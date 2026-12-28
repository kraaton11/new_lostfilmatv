package com.kraat.lostfilmnewtv.ui.home

import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Взаимодействия главной: фокус карточек, отметки просмотра и фильтры лент.
 * Вынесено из HomeViewModel без
 * изменения поведения: состояние остаётся в VM, координатор только применяет
 * трансформации состояния и запускает загрузки через колбэки.
 */
@Suppress("LongParameterList")
internal class HomeInteractionCoordinator(
    private val preferencesStore: PlaybackPreferencesStore,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val uiState: MutableStateFlow<HomeUiState>,
    private val resolveSelection: (HomeUiState) -> HomeUiState,
    private val focusTracker: HomeFocusTracker,
    private val isStarted: () -> Boolean,
    private val loadFavorites: (Boolean) -> Unit,
    private val restartFavorites: ((HomeUiState) -> HomeUiState) -> Unit,
    private val onEndReached: () -> Unit,
) {
    private val releaseFilterWriteJobs = mutableMapOf<HomeFeedMode, Job>()
    private var favoriteViewWriteJob: Job? = null
    private var latestOnlyWriteJob: Job? = null

    internal fun onItemFocused(itemKey: String, indexHint: Int = -1) {
        val state = uiState.value
        val mode = if (indexHint >= 0) state.selectedMode else itemMode(state, itemKey)
        val items = state.itemsForMode(mode)
        val url = preferredDetailsUrl(itemKey) ?: itemKey
        val index = if (items.getOrNull(indexHint)?.detailsUrl == url) {
            indexHint
        } else {
            items.indexOfFirst { it.detailsUrl == url }
        }
        if (indexHint >= 0 && index < 0) return
        focusTracker.onItemFocused(mode, state.selectedMode, url, index.coerceAtLeast(0))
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

    internal fun onReleaseFilterSelected(
        filter: ReleaseWatchFilter,
        mode: HomeFeedMode = uiState.value.selectedMode,
    ) {
        val state = uiState.value
        when (mode) {
            HomeFeedMode.Favorites -> if (filter != ReleaseWatchFilter.Favorites) {
                onFavoriteFilterSelected(filter)
            }
            HomeFeedMode.AllNew -> {
                if (filter == ReleaseWatchFilter.Favorites ||
                    state.newReleaseFilter == filter
                ) {
                    return
                }
                persistReleaseFilter(HomeFeedMode.AllNew, filter)
                if (state.activeMode != mode) {
                    uiState.update { it.copy(newReleaseFilter = filter) }
                    return
                }
                focusTracker.update {
                    it.copy(
                        rememberedItemKeyByMode = it.rememberedItemKeyByMode - HomeFeedMode.AllNew,
                        selectedItemKey = null,
                    )
                }
                uiState.update {
                    it.copy(newReleaseFilter = filter).let(resolveSelection)
                }
                continueFilteredNewFeed()
            }
            else -> Unit
        }
    }

    @Suppress("ComplexCondition")
    internal fun continueFilteredNewFeed(previousVisibleCount: Int = 0) {
        val state = uiState.value
        val data = state.modeData(HomeFeedMode.AllNew)
        if (state.activeMode != HomeFeedMode.AllNew ||
            state.newReleaseFilter == ReleaseWatchFilter.All ||
            !state.hasNextPage ||
            data.isPaging ||
            data.contentState !is HomeModeContentState.Content ||
            data.pagingErrorMessage != null
        ) {
            return
        }
        if (state.visibleNewItems.size <= previousVisibleCount) {
            onEndReached()
        }
    }

    private fun onFavoriteFilterSelected(filter: ReleaseWatchFilter) {
        val state = uiState.value
        if (state.showFavoriteSeries || state.favoriteReleaseFilter == filter) return
        persistReleaseFilter(HomeFeedMode.Favorites, filter)
        restartFavorites { it.copy(favoriteReleaseFilter = filter) }
    }

    internal fun onToggleFavoriteEpisodes() {
        onLatestFavoriteEpisodesSelected(!uiState.value.latestFavoriteEpisodesOnly)
    }

    internal fun onLatestFavoriteEpisodesSelected(latestOnly: Boolean) {
        val state = uiState.value
        if (state.showFavoriteSeries || state.latestFavoriteEpisodesOnly == latestOnly) return
        latestOnlyWriteJob?.cancel()
        latestOnlyWriteJob = scope.launch(ioDispatcher) {
            preferencesStore.writeLatestFavoriteEpisodesOnly(latestOnly)
        }
        restartFavorites { it.copy(latestFavoriteEpisodesOnly = latestOnly) }
    }

    internal fun onFavoriteSeriesSelected(showSeries: Boolean) {
        val state = uiState.value
        if (state.showFavoriteSeries == showSeries) return
        favoriteViewWriteJob?.cancel()
        // Занимаем общий с настройками mutex до передачи записи на IO.
        favoriteViewWriteJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            preferencesStore.withSettingsLock {
                withContext(ioDispatcher) {
                    preferencesStore.writeHomeFavoriteSeriesEnabled(showSeries)
                }
            }
        }
        restartFavorites { it.copy(showFavoriteSeries = showSeries) }
    }

    private fun persistReleaseFilter(mode: HomeFeedMode, filter: ReleaseWatchFilter) {
        releaseFilterWriteJobs.remove(mode)?.cancel()
        releaseFilterWriteJobs[mode] = scope.launch(ioDispatcher) {
            preferencesStore.writeReleaseFilter(mode, filter)
        }
    }
}
