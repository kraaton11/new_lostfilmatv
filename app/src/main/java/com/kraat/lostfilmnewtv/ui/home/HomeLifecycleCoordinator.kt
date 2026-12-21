package com.kraat.lostfilmnewtv.ui.home

import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val INITIAL_PRELOAD_DELAY_MS = 5_000L
private const val PRELOAD_INTERVAL_MS = 2_000L
private const val HOME_RESUME_REFRESH_INTERVAL_MS = 30 * 60 * 1000L

/**
 * Жизненный цикл главной: старт/возобновление, видимость режимов и подписей меню.
 * Вынесено из HomeViewModel без изменения поведения: состояние и загрузки лент
 * остаются в VM/лоадерах, координатор только решает, когда их запускать,
 * и пишет настройки через переданные колбэки.
 */
@Suppress("LongParameterList")
internal class HomeLifecycleCoordinator(
    private val preferencesStore: PlaybackPreferencesStore,
    private val scope: CoroutineScope,
    private val mainDispatcher: CoroutineDispatcher,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val uiState: MutableStateFlow<HomeUiState>,
    private val resolveSelection: (HomeUiState) -> HomeUiState,
    private val clock: () -> Long,
    private val isStarted: () -> Boolean,
    private val markStarted: () -> Unit,
    private val lastAllNewRefreshAt: () -> Long,
    private val isAllNewLoading: () -> Boolean,
    private val refreshFavoritesIfSessionChanged: () -> Unit,
    private val restartFavorites: ((HomeUiState) -> HomeUiState) -> Unit,
    private val loadFirstPage: () -> Unit,
    private val loadNewFavoritesOnFirstStart: () -> Unit,
    private val loadCatalogForMode: (HomeFeedMode) -> Unit,
    private val loadFavorites: () -> Unit,
    private val cancelCatalog: (HomeFeedMode) -> Unit,
) {
    private val pendingModes = mutableSetOf<HomeFeedMode>()

    internal fun onStart(initialSelectedMode: HomeFeedMode) {
        if (isStarted()) {
            refreshFavoritesIfSessionChanged()
            onResume()
            return
        }
        markStarted()
        if (initialSelectedMode !in uiState.value.availableModes) {
            scope.launch(ioDispatcher) {
                preferencesStore.writeHomeSelectedFeedMode(HomeFeedMode.AllNew)
            }
        }
        val state = uiState.value
        pendingModes.addAll(state.availableModes)
        loadPendingMode(state.selectedMode)
        // Первый кадр и декодирование постеров не должны конкурировать со всеми каталогами.
        scope.launch(mainDispatcher) {
            delay(INITIAL_PRELOAD_DELAY_MS)
            for (mode in state.availableModes) {
                if (loadPendingMode(mode)) delay(PRELOAD_INTERVAL_MS)
            }
        }
    }

    internal fun loadPendingMode(mode: HomeFeedMode): Boolean {
        if (!pendingModes.remove(mode)) return false
        when (mode) {
            HomeFeedMode.AllNew -> {
                loadFirstPage()
                loadNewFavoritesOnFirstStart()
            }
            HomeFeedMode.Favorites -> loadFavorites()
            HomeFeedMode.Movies, HomeFeedMode.Series -> loadCatalogForMode(mode)
        }
        return true
    }

    @Suppress("ReturnCount")
    internal fun onResume() {
        if (!isStarted()) return
        val showFavoriteSeries = preferencesStore.readHomeFavoriteSeriesEnabled()
        if (uiState.value.showFavoriteSeries != showFavoriteSeries) {
            restartFavorites { it.copy(showFavoriteSeries = showFavoriteSeries) }
        }
        val now = clock()
        val state = uiState.value
        if (state.newReleaseFilter == ReleaseWatchFilter.Favorites) {
            val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
            if (today != state.newFavoritesToday) {
                uiState.update { it.copy(newFavoritesToday = today).let(resolveSelection) }
            }
        }
        if (HomeFeedMode.AllNew in pendingModes || isAllNewLoading()) return
        if (now - lastAllNewRefreshAt() < HOME_RESUME_REFRESH_INTERVAL_MS) return
        loadFirstPage()
    }

    @Suppress("CyclomaticComplexMethod")
    internal fun onHomeModeVisibilityChanged(mode: HomeFeedMode, isVisible: Boolean) {
        if (mode == HomeFeedMode.AllNew) return
        if (uiState.value.modeData(mode).isVisible == isVisible) return

        when (mode) {
            HomeFeedMode.Favorites -> scope.launch(ioDispatcher) {
                preferencesStore.writeHomeFavoritesRailEnabled(isVisible)
            }
            HomeFeedMode.Movies -> scope.launch(ioDispatcher) {
                preferencesStore.writeHomeMoviesEnabled(isVisible)
            }
            HomeFeedMode.Series -> scope.launch(ioDispatcher) {
                preferencesStore.writeHomeSeriesEnabled(isVisible)
            }
            HomeFeedMode.AllNew -> Unit
        }

        pendingModes.remove(mode)
        cancelCatalog(mode)
        val shouldPersistFallback = uiState.value.selectedMode == mode && !isVisible
        uiState.update { state ->
            val selectedMode = if (state.selectedMode == mode && !isVisible) {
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
            }.let(resolveSelection)
        }
        if (shouldPersistFallback) {
            loadPendingMode(HomeFeedMode.AllNew)
            scope.launch(ioDispatcher) {
                preferencesStore.writeHomeSelectedFeedMode(HomeFeedMode.AllNew)
            }
        }
        if (isStarted() && isVisible) {
            when (mode) {
                HomeFeedMode.Favorites -> loadFavorites()
                HomeFeedMode.Movies, HomeFeedMode.Series -> loadCatalogForMode(mode)
                HomeFeedMode.AllNew -> Unit
            }
        }
    }

    internal fun onHomeMenuLabelsVisibilityChanged(isVisible: Boolean) {
        scope.launch(ioDispatcher) {
            preferencesStore.writeHomeMenuLabelsEnabled(isVisible)
        }
        uiState.update { it.copy(isHomeMenuLabelsEnabled = isVisible) }
    }
}
