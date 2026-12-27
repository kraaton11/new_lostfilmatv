package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.playback.playbackTime
import com.kraat.lostfilmnewtv.ui.components.LocalViewing
import com.kraat.lostfilmnewtv.ui.components.RemoteColorKey
import com.kraat.lostfilmnewtv.ui.components.TvColorKeyLabel
import com.kraat.lostfilmnewtv.ui.components.TvErrorPanel
import com.kraat.lostfilmnewtv.ui.components.TvLoadError
import com.kraat.lostfilmnewtv.ui.theme.HomeTextSecondary

// Nullable-колбэки режимов: null = переключение невозможно (один доступный режим),
// рейл не перехватывает Up/Down — их обрабатывает стандартная навигация фокуса Compose.
@Suppress("CyclomaticComplexMethod")
@Composable
internal fun HomeContentColumn(
    episodeCount: (String) -> Int,
    continueControls: @Composable () -> Unit,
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
    colorFocusRequesters: Map<RemoteColorKey, FocusRequester>,
    statusFocusRequester: FocusRequester,
    onEmptyOptions: () -> Unit,
    filteredPagingError: String?,
    selection: HomeSelection,
    activeRailId: String,
    focusedItemKey: State<String?>,
    cardFocusRequesters: MutableMap<String, FocusRequester>,
    contentEntryRequester: FocusRequester,
    listState: LazyListState,
    isFilterFocusPending: Boolean,
    headerPrimaryRequester: FocusRequester,
    filterFocusRequester: FocusRequester,
    retryActionRequester: FocusRequester,
    onRetryContent: () -> Unit,
    loginActionRequester: FocusRequester,
    onSelectReleaseFilter: (ReleaseWatchFilter) -> Unit,
    onToggleFavoriteEpisodes: () -> Unit,
    onSelectCatalogSort: (CatalogSort) -> Unit,
    onOpenSeriesStatuses: () -> Unit,
    onSwitchFavoritesView: () -> Unit,
    onItemFocused: (String, Int) -> Unit,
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
        if (activeRailId == HOME_RAIL_CONTINUE) continueControls()
        if (hasReleaseWatchFilter || isFavoriteSeries) {
            Row(
                modifier = Modifier
                    .focusRequester(filterFocusRequester)
                    .focusProperties {
                        canFocus = isFilterFocusPending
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
                        colorFocusRequesters = colorFocusRequesters,
                        isColorFocusable = isFilterFocusPending,
                        onSortSelected = onSelectCatalogSort,
                    )
                } else {
                    ReleaseWatchFilterLegend(
                        selectedFilter = releaseWatchFilter,
                        options = releaseFilterOptions,
                        colorFocusRequesters = colorFocusRequesters,
                        isColorFocusable = isFilterFocusPending,
                        onFilterSelected = onSelectReleaseFilter,
                    )
                    if (isFavorites) {
                        val label = if (state.latestFavoriteEpisodesOnly) {
                            R.string.resume_one
                        } else {
                            R.string.resume_all_episodes
                        }
                        TvColorKeyLabel(
                            label = stringResource(label),
                            key = RemoteColorKey.Blue,
                            selected = false,
                            modifier = Modifier
                                .focusRequester(colorFocusRequesters.getValue(RemoteColorKey.Blue))
                                .testTag("home-color-key-blue"),
                            isFocusable = isFilterFocusPending,
                            onClick = onToggleFavoriteEpisodes,
                        )
                    }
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
                colorFocusRequesters = colorFocusRequesters,
                isColorFocusable = isFilterFocusPending,
                onSortSelected = onSelectCatalogSort,
                onStatusClick = if (isSeriesCatalog) onOpenSeriesStatuses else null,
                statusFocusRequester = statusFocusRequester,
                isStatusFocusable = isFilterFocusPending,
                modifier = Modifier
                    .focusRequester(filterFocusRequester)
                    .focusProperties {
                        canFocus = isFilterFocusPending
                        left = headerPrimaryRequester
                    }
                    .focusable(),
            )
        }

        val focusRetry: () -> Unit = { retryActionRequester.requestFocus() }
        val refreshError = state.fullScreenErrorMessage.takeIf { isAllNewMode }
        val pagingError = activeModeData.pagingErrorMessage.takeIf { filteredPagingError == null }
        val inlineError = (refreshError ?: pagingError)
            ?.takeIf { activeModeState is HomeModeContentState.Content }
        if (inlineError != null) {
            val tag = if (refreshError != null) "home-error-status" else "home-paging-status"
            TvErrorPanel(
                text = inlineError,
                modifier = Modifier.testTag(tag),
                onRetry = if (refreshError != null) actions.onRetry else actions.onPagingRetry,
                retryRequester = retryActionRequester,
            )
        }

        when {
            isAllNewMode &&
                state.isInitialLoading &&
                state.items.isEmpty() &&
                state.fullScreenErrorMessage == null -> {
                HomeLoadingSkeleton(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            }
            refreshError != null && activeModeState !is HomeModeContentState.Content -> {
                TvLoadError(
                    message = refreshError,
                    panelModifier = Modifier.testTag("home-centered-panel"),
                    requester = retryActionRequester,
                    onRetry = onRetryContent,
                    buttonModifier = Modifier.onFocusChanged { onRailFocusChanged(it.isFocused) },
                    modifier = Modifier.fillMaxWidth().weight(1f).padding(vertical = 8.dp),
                )
            }
            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(HomeSectionSpacing),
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
                            val showCatalogInfo = isCatalog || isFavoriteSeries
                            val continuing = activeRailId == HOME_RAIL_CONTINUE
                            SelectionHeader(
                                selection = selection,
                                showCatalogInfo = showCatalogInfo,
                                isSeries = isSeriesCatalog || isFavoriteSeries,
                                compactMovieMetadata = isAllNewMode || continuing,
                                continuing = continuing,
                            )
                            if (showCatalogInfo) Spacer(Modifier.weight(1f))
                            HomeRailSectionHeader(
                                selectedMode = state.selectedMode.takeUnless { continuing },
                                favoriteSeriesCount = state.favoriteSeriesCount,
                                seriesStatus = seriesStatus,
                                showFavoriteSeries = isFavoriteSeries,
                            )
                            HomeRail(
                                episodeCount = episodeCount,
                                railId = activeRailId,
                                items = activeModeState.items,
                                modifier = if (isCatalog) {
                                    Modifier.padding(bottom = CatalogRailBottom)
                                } else {
                                    Modifier
                                },
                                focusedItemKey = focusedItemKey,
                                entryFocusRequester = contentEntryRequester,
                                cardFocusRequesters = cardFocusRequesters,
                                listState = listState,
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
                                onMoveToPreviousMode = if (inlineError != null) {
                                    focusRetry
                                } else {
                                    onMoveToPreviousMode
                                },
                                onMoveToNextMode = onMoveToNextMode,
                                onEndReached = if (continuing) ({}) else actions.onEndReached,
                                preferSeriesPortrait = isFavoriteSeries,
                                hasNextPage = !continuing && activeModeData.hasNextPage,
                                pagingFailed = activeModeData.pagingErrorMessage != null,
                            )
                        }
                        HomeModeContentState.Empty -> {
                            val focused = remember { mutableStateOf(false) }
                            HomeActionPanel(
                                actionLabel = stringResource(R.string.home_list_options),
                                actionModifier = Modifier
                                    .focusRequester(filterFocusRequester)
                                    .focusProperties {
                                        canFocus = true
                                        left = headerPrimaryRequester
                                    }
                                    .menuItemBorder(focused.value)
                                    .onFocusChanged {
                                        focused.value = it.isFocused
                                        onRailFocusChanged(it.isFocused)
                                    }
                                    .testTag("home-empty-filters"),
                                onAction = onEmptyOptions,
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
                                        ReleaseWatchFilter.Favorites -> stringResource(
                                            R.string.home_empty_new_releases,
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
                            TvLoadError(
                                message = activeModeState.message,
                                panelModifier = Modifier.testTag("home-centered-panel"),
                                requester = retryActionRequester,
                                buttonModifier = Modifier.testTag("home-mode-retry-action")
                                    .onFocusChanged { onRailFocusChanged(it.isFocused) },
                                onRetry = if (filteredPagingError != null) {
                                    actions.onPagingRetry
                                } else {
                                    onRetryContent
                                },
                                modifier = Modifier.fillMaxWidth().weight(1f),
                            )
                        }
                        is HomeModeContentState.LoginRequired -> {
                            HomeActionPanel(
                                message = activeModeState.message,
                                actionLabel = stringResource(R.string.action_sign_in),
                                actionModifier = Modifier
                                    .focusRequester(loginActionRequester)
                                    .testTag("home-mode-login-action")
                                    .onFocusChanged { onRailFocusChanged(it.isFocused) },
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
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionHeader(
    selection: HomeSelection,
    showCatalogInfo: Boolean,
    isSeries: Boolean,
    compactMovieMetadata: Boolean,
    continuing: Boolean,
) {
    val selected = selection.item
    val progress = if (continuing && selected != null) {
        LocalViewing.current[selected.detailsUrl]
    } else {
        null
    }
    val item = if (progress != null) {
        selected?.copy(
            availabilityLabel = if (progress.duration > 0) {
                val remaining = progress.duration - progress.position
                stringResource(R.string.resume_left, playbackTime(remaining))
            } else {
                stringResource(R.string.resume_at, playbackTime(progress.position))
            },
        )
    } else {
        selected
    }
    val preview = selection.preview
    if (showCatalogInfo) {
        CatalogInfoPanel(item = item, preview = preview, isSeries = isSeries)
    } else {
        HomeHeroStage(
            item = preview.description?.let { item?.copy(episodeOverviewRu = it) } ?: item,
            compactMovieMetadata = compactMovieMetadata,
            modifier = Modifier.fillMaxWidth(),
            releasePreview = preview,
        )
    }
}
