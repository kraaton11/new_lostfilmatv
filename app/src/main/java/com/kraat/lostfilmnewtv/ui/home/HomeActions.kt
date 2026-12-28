package com.kraat.lostfilmnewtv.ui.home

import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import kotlinx.coroutines.flow.StateFlow

/** Все колбэки главного экрана одним объектом (раньше — 20+ параметров HomeScreen). */
class HomeActions(
    val onItemFocused: (String) -> Unit = {},
    val onCardFocused: (String, Int) -> Unit = { url, _ -> onItemFocused(url) },
    val readContinueFilter: () -> ContinueFilter = { ContinueFilter.All },
    val readContinueAllEpisodes: () -> Boolean = { false },
    val onContinueOptionsSelected: (ContinueFilter, Boolean) -> Unit = { _, _ -> },
    val onContinuingChanged: (Boolean) -> Unit = {},
    val onModeSelected: (HomeFeedMode) -> Unit = {},
    val onRailModeSelected: (HomeFeedMode) -> Unit = onModeSelected,
    val cancelRailSelection: () -> Unit = {},
    val onOpenDetails: (String) -> Unit = {},
    val onOpenSeriesOverview: (String) -> Unit = onOpenDetails,
    val onSeriesFocus: (String?) -> Unit = {},
    val onOpenSeries: (String) -> Unit = onOpenDetails,
    val onEndReached: () -> Unit = {},
    val onSearchClick: () -> Unit = {},
    val onScheduleClick: () -> Unit = {},
    val onHistoryClick: () -> Unit = {},
    val onSettingsClick: () -> Unit = {},
    val onUpdateClick: () -> Unit = {},
    val onHomeMenuLabelsVisibilitySelected: (Boolean) -> Unit = {},
    val onAuthClick: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onPagingRetry: () -> Unit = {},
    val onResume: () -> Unit = {},
    val onNavItemSelected: (NavItem) -> Unit = {},
    val onNavItemLongClick: (NavItem) -> Unit = {},
    val onCatalogSortSelected: (CatalogSort) -> Unit = {},
    val onReleaseFilterSelected: (ReleaseWatchFilter) -> Unit = {},
    val onModeSortSelected: (
        HomeFeedMode,
        CatalogSort,
    ) -> Unit = { _, sort -> onCatalogSortSelected(sort) },
    val onModeFilterSelected: (HomeFeedMode, ReleaseWatchFilter) -> Unit = { _, filter ->
        onReleaseFilterSelected(filter)
    },
    val onToggleFavoriteEpisodes: () -> Unit = {},
    val onLatestFavoriteEpisodesSelected: (Boolean) -> Unit = { onToggleFavoriteEpisodes() },
    val onFavoriteSeriesSelected: (Boolean) -> Unit = {},
    val onSeriesStatusSelected: (com.kraat.lostfilmnewtv.data.model.SeriesStatus) -> Unit = {},
    val loadReleasePreview: suspend (String) -> HomeReleasePreview = { HomeReleasePreview() },
)

/** Служебные параметры главного экрана, не относящиеся к состоянию ленты. */
data class HomeScreenServices(
    val isAuthenticated: Boolean = true,
    val externalSelectedItemKey: String? = null,
    val focusStateFlow: StateFlow<HomeFocusState>? = null,
    val selectedNavItem: NavItem = NavItem.HOME,
)
