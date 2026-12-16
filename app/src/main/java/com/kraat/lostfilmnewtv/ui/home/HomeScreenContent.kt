package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.ui.theme.HomeTextSecondary

// Nullable-колбэки режимов: null = переключение невозможно (один доступный режим),
// рейл не перехватывает Up/Down — их обрабатывает стандартная навигация фокуса Compose.
@Suppress("CyclomaticComplexMethod")
@Composable
internal fun RowScope.HomeContentColumn(
    state: HomeUiState,
    actions: HomeActions,
    activeModeData: HomeModeData,
    activeModeState: HomeModeContentState,
    isAllNewMode: Boolean,
    isCatalog: Boolean,
    isSeriesCatalog: Boolean,
    isFavorites: Boolean,
    isFavoriteSeries: Boolean,
    hasReleaseWatchFilter: Boolean,
    releaseWatchFilter: ReleaseWatchFilter,
    releaseFilterOptions: List<FavoriteFilterOption>,
    sortOptions: List<CatalogSortOption>,
    seriesStatus: SeriesStatus,
    isEmptyRail: Boolean,
    filteredPagingError: String?,
    heroItem: ReleaseSummary?,
    focusedItem: ReleaseSummary?,
    releasePreview: HomeReleasePreview,
    activeRailId: String,
    focusedItemKey: String?,
    cardFocusRequesters: MutableMap<String, FocusRequester>,
    contentEntryRequester: FocusRequester,
    shouldFocusContent: Boolean,
    contentReturnFocusRequestVersion: Int,
    isFilterFocusPending: Boolean,
    headerPrimaryRequester: FocusRequester,
    filterFocusRequester: FocusRequester,
    retryActionRequester: FocusRequester,
    loginActionRequester: FocusRequester,
    onSelectReleaseFilter: (ReleaseWatchFilter) -> Unit,
    onSelectCatalogSort: (CatalogSort) -> Unit,
    onOpenSeriesStatuses: () -> Unit,
    onSwitchFavoritesView: () -> Unit,
    onItemFocused: (String) -> Unit,
    onItemLongClick: (ReleaseSummary) -> Unit,
    onRailFocusChanged: (Boolean) -> Unit,
    // Nullable: null = переключение режима невозможно (доступен один режим),
    // рейл не перехватывает Up/Down — их обрабатывает стандартная навигация фокуса.
    onMoveToPreviousMode: (() -> Unit)?,
    onMoveToNextMode: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (hasReleaseWatchFilter || isFavoriteSeries) {
            Row(
                modifier = Modifier
                    .focusRequester(filterFocusRequester)
                    .focusProperties {
                        canFocus = isFilterFocusPending || isEmptyRail
                        left = headerPrimaryRequester
                    }
                    .focusable(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isFavoriteSeries) {
                    CatalogSortLegend(
                        options = sortOptions,
                        selectedSort = activeModeData.catalogSort,
                        onSortSelected = onSelectCatalogSort,
                    )
                } else {
                    ReleaseWatchFilterLegend(
                        selectedFilter = releaseWatchFilter,
                        options = releaseFilterOptions,
                        onFilterSelected = onSelectReleaseFilter,
                    )
                }
                if (isFavorites) {
                    Text(
                        text = stringResource(R.string.home_favorites_view_shortcut),
                        modifier = Modifier.focusProperties { canFocus = false }
                            .clickable(onClick = onSwitchFavoritesView),
                        color = HomeTextSecondary,
                        fontSize = 12.sp,
                    )
                }
            }
        }
        if (isCatalog) {
            CatalogSortLegend(
                options = sortOptions,
                selectedSort = activeModeData.catalogSort,
                onSortSelected = onSelectCatalogSort,
                onStatusClick = if (isSeriesCatalog) onOpenSeriesStatuses else null,
                modifier = Modifier
                    .focusRequester(filterFocusRequester)
                    .focusProperties {
                        canFocus = isFilterFocusPending || isEmptyRail
                        left = headerPrimaryRequester
                    }
                    .focusable(),
            )
        }

        if (isAllNewMode &&
            state.fullScreenErrorMessage != null &&
            state.items.isNotEmpty()
        ) {
            HomeStatusPanel(
                tag = "home-error-status",
                text = state.fullScreenErrorMessage,
                isError = true,
                actionLabel = stringResource(R.string.action_retry),
                onAction = actions.onRetry,
            )
        }

        when {
            isAllNewMode &&
                state.isInitialLoading &&
                state.items.isEmpty() &&
                state.fullScreenErrorMessage == null -> {
                HomeLoadingSkeleton(
                    newReleaseFilter = state.newReleaseFilter,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            }
            isAllNewMode && state.items.isEmpty() && state.fullScreenErrorMessage != null -> {
                HomeActionPanel(
                    message = state.fullScreenErrorMessage,
                    actionLabel = stringResource(R.string.action_retry),
                    actionFocusRequester = retryActionRequester,
                    onAction = actions.onRetry,
                    modifier = Modifier.fillMaxWidth().weight(1f).padding(vertical = 8.dp),
                )
            }
            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (isFavorites &&
                        activeModeState !is HomeModeContentState.Content &&
                        activeModeState != HomeModeContentState.Loading
                    ) {
                        HomeRailSectionHeader(
                            selectedMode = state.selectedMode,
                            favoriteSeriesCount = state.favoriteSeriesCount,
                            showFavoriteSeries = isFavoriteSeries,
                        )
                    }
                    when (activeModeState) {
                        is HomeModeContentState.Content -> {
                            when {
                                isCatalog || isFavoriteSeries -> {
                                    CatalogInfoPanel(
                                        item = focusedItem,
                                        preview = releasePreview,
                                        isSeries = isSeriesCatalog || isFavoriteSeries,
                                    )
                                    Spacer(Modifier.weight(1f))
                                }
                                else -> HomeHeroStage(
                                    item = heroItem,
                                    compactMovieMetadata =
                                    state.selectedMode == HomeFeedMode.AllNew,
                                    modifier = Modifier.fillMaxWidth(),
                                    releasePreview = releasePreview,
                                )
                            }
                            HomeRailSectionHeader(
                                selectedMode = state.selectedMode,
                                favoriteSeriesCount = state.favoriteSeriesCount,
                                seriesStatus = seriesStatus,
                                showFavoriteSeries = isFavoriteSeries,
                                newReleaseFilter = state.newReleaseFilter,
                            )
                            HomeRail(
                                railId = activeRailId,
                                items = activeModeState.items,
                                modifier = if (isCatalog) {
                                    Modifier.padding(
                                        bottom = 30.dp,
                                    )
                                } else {
                                    Modifier
                                },
                                focusedItemKey = focusedItemKey,
                                entryFocusRequester = contentEntryRequester,
                                cardFocusRequesters = cardFocusRequesters,
                                shouldRequestFocus = shouldFocusContent,
                                returnFocusRequestVersion = contentReturnFocusRequestVersion,
                                leftTargetRequester = headerPrimaryRequester,
                                isPaging = activeModeData.isPaging,
                                onItemFocused = onItemFocused,
                                onItemLongClick = onItemLongClick,
                                onRailFocusChanged = onRailFocusChanged,
                                onOpenDetails = if (isSeriesCatalog || isFavoriteSeries) {
                                    actions.onOpenSeries
                                } else {
                                    actions.onOpenDetails
                                },
                                onMoveToPreviousMode = onMoveToPreviousMode,
                                onMoveToNextMode = onMoveToNextMode,
                                onEndReached = actions.onEndReached,
                                preferSeriesPortrait = isFavoriteSeries,
                                favoritePageToLoad = activeModeData.nextPage.takeIf {
                                    isFavorites &&
                                        activeModeData.hasNextPage &&
                                        !activeModeData.isPaging &&
                                        activeModeData.pagingErrorMessage == null
                                },
                            )
                        }
                        HomeModeContentState.Empty -> {
                            HomeActionPanel(
                                message = when (state.selectedMode) {
                                    HomeFeedMode.Favorites -> if (isFavoriteSeries) {
                                        stringResource(R.string.home_empty_favorite_series)
                                    } else {
                                        when (releaseWatchFilter) {
                                            ReleaseWatchFilter.All,
                                            ReleaseWatchFilter.Favorites,
                                            -> stringResource(
                                                R.string.home_empty_favorite_releases,
                                            )
                                            ReleaseWatchFilter.Unwatched -> stringResource(
                                                R.string.home_empty_unwatched_releases,
                                            )
                                            ReleaseWatchFilter.Watched -> stringResource(
                                                R.string.home_empty_watched_releases,
                                            )
                                        }
                                    }
                                    HomeFeedMode.Movies -> stringResource(
                                        R.string.home_empty_movies,
                                    )
                                    HomeFeedMode.AllNew -> when (releaseWatchFilter) {
                                        ReleaseWatchFilter.All -> stringResource(
                                            R.string.home_empty_new_releases,
                                        )
                                        ReleaseWatchFilter.Favorites ->
                                            stringResource(
                                                R.string.home_empty_new_favorites_window,
                                                NEW_FAVORITES_WINDOW_DAYS,
                                            )
                                        ReleaseWatchFilter.Unwatched -> stringResource(
                                            R.string.home_empty_unwatched_releases,
                                        )
                                        ReleaseWatchFilter.Watched -> stringResource(
                                            R.string.home_empty_watched_releases,
                                        )
                                    }
                                    HomeFeedMode.Series -> if (seriesStatus ==
                                        SeriesStatus.Favorites
                                    ) {
                                        stringResource(R.string.home_empty_favorite_series)
                                    } else {
                                        stringResource(R.string.home_empty_series)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().weight(1f),
                            )
                        }
                        is HomeModeContentState.Error -> {
                            HomeActionPanel(
                                message = activeModeState.message,
                                actionLabel = stringResource(R.string.action_retry),
                                actionFocusRequester = retryActionRequester,
                                actionTestTag = "home-mode-retry-action",
                                onAction = if (filteredPagingError !=
                                    null
                                ) {
                                    actions.onPagingRetry
                                } else {
                                    actions.onRetry
                                },
                                modifier = Modifier.fillMaxWidth().weight(1f),
                            )
                        }
                        is HomeModeContentState.LoginRequired -> {
                            HomeActionPanel(
                                message = activeModeState.message,
                                actionLabel = stringResource(R.string.action_sign_in),
                                actionFocusRequester = loginActionRequester,
                                actionTestTag = "home-mode-login-action",
                                onAction = actions.onAuthClick,
                                modifier = Modifier.fillMaxWidth().weight(1f),
                            )
                        }
                        HomeModeContentState.Loading -> {
                            HomeLoadingSkeleton(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                selectedMode = state.selectedMode,
                                seriesStatus = seriesStatus,
                                favoriteSeriesCount = state.favoriteSeriesCount,
                                showFavoriteSeries = isFavoriteSeries,
                                newReleaseFilter = state.newReleaseFilter,
                            )
                        }
                    }
                    val activePagingErrorMessage = activeModeData.pagingErrorMessage
                    if (activePagingErrorMessage != null && filteredPagingError == null) {
                        HomeStatusPanel(
                            tag = "home-paging-status",
                            text = activePagingErrorMessage,
                            isError = true,
                            actionLabel = stringResource(R.string.action_retry),
                            onAction = actions.onPagingRetry,
                        )
                    }
                }
            }
        }
    }
}
