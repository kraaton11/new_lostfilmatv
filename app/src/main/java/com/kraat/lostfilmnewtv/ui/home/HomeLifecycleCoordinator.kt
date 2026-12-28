package com.kraat.lostfilmnewtv.ui.home

import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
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
    private val awaitRailSelection: suspend () -> Unit,
    private val loadFirstPage: () -> Unit,
    private val loadCatalogForMode: (HomeFeedMode) -> Unit,
    private val loadFavorites: () -> Unit,
    private val cancelCatalog: (HomeFeedMode) -> Unit,
) {
    private val deferredModes = mutableSetOf<HomeFeedMode>()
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
                awaitRailSelection()
                if (loadPendingMode(mode)) delay(PRELOAD_INTERVAL_MS)
            }
        }
    }

    internal fun deferPendingNewFeed() {
        if (!isStarted() || HomeFeedMode.AllNew in pendingModes) {
            deferUntilOpen(HomeFeedMode.AllNew)
        }
    }

    internal fun deferUntilOpen(mode: HomeFeedMode) {
        deferredModes.add(mode)
        pendingModes.add(mode)
    }

    internal fun isDeferred(mode: HomeFeedMode) = mode in deferredModes

    internal fun markRequested(mode: HomeFeedMode) {
        pendingModes.remove(mode)
    }

    internal fun loadPendingMode(mode: HomeFeedMode): Boolean {
        if (isDeferred(mode) && uiState.value.activeMode != mode) return false
        deferredModes.remove(mode)
        val pending = pendingModes.remove(mode)
        if (pending) {
            when (mode) {
                HomeFeedMode.AllNew -> loadFirstPage()
                HomeFeedMode.Favorites -> loadFavorites()
                HomeFeedMode.Movies, HomeFeedMode.Series -> loadCatalogForMode(mode)
            }
        }
        return pending
    }

    @Suppress("ReturnCount")
    internal fun onResume() {
        if (!isStarted()) return
        // При быстром выходе из настроек запись может ещё стоять в очереди.
        scope.launch(mainDispatcher, start = CoroutineStart.UNDISPATCHED) {
            preferencesStore.withSettingsLock {
                // События экрана настроек могут быть пропущены при закрытии диалога.
                // Запись выполняет только SettingsViewModel, здесь сверяем итоговый выбор.
                onHomeModeVisibilityChanged(
                    HomeFeedMode.Favorites,
                    preferencesStore.readHomeFavoritesRailEnabled(),
                )
                onHomeModeVisibilityChanged(
                    HomeFeedMode.Movies,
                    preferencesStore.readHomeMoviesEnabled(),
                )
                onHomeModeVisibilityChanged(
                    HomeFeedMode.Series,
                    preferencesStore.readHomeSeriesEnabled(),
                )
                val autoHide = preferencesStore.readHomeMenuAutoHideEnabled()
                uiState.update {
                    it.copy(
                        isHomeMenuAutoHideEnabled = autoHide,
                        isHomeScheduleEnabled = preferencesStore.readHomeScheduleEnabled(),
                        isHomeHistoryEnabled = preferencesStore.readHomeHistoryEnabled(),
                        isHomeFiltersEnabled = preferencesStore.readHomeFiltersEnabled(),
                    )
                }
                val showFavoriteSeries = preferencesStore.readHomeFavoriteSeriesEnabled()
                if (uiState.value.showFavoriteSeries != showFavoriteSeries) {
                    restartFavorites { it.copy(showFavoriteSeries = showFavoriteSeries) }
                }
            }
        }
        val now = clock()
        val state = uiState.value
        if (HomeFeedMode.AllNew in pendingModes || isAllNewLoading()) return
        if (now - lastAllNewRefreshAt() in 0 until HOME_RESUME_REFRESH_INTERVAL_MS) return
        loadFirstPage()
    }

    @Suppress("CyclomaticComplexMethod")
    internal fun onHomeModeVisibilityChanged(mode: HomeFeedMode, isVisible: Boolean) {
        if (mode == HomeFeedMode.AllNew) return
        if (uiState.value.modeData(mode).isVisible == isVisible) return

        if (!isDeferred(mode)) pendingModes.remove(mode)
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
        if (isStarted() && isVisible && !isDeferred(mode)) {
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
