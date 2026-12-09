package com.kraat.lostfilmnewtv.ui.home

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.ui.components.LocalLostFilmBaseUrl
import com.kraat.lostfilmnewtv.ui.components.RemoteColorKey
import com.kraat.lostfilmnewtv.ui.theme.BackgroundPrimary
import com.kraat.lostfilmnewtv.ui.theme.HomeTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.updates.SavedAppUpdate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@Composable
fun HomeScreen(
    state: HomeUiState = demoHomeUiState(),
    isAuthenticated: Boolean = true,
    externalSelectedItemKey: String? = null,
    focusStateFlow: StateFlow<HomeFocusState>? = null,
    onItemFocused: (String) -> Unit = {},
    onModeSelected: (HomeFeedMode) -> Unit = {},
    onOpenDetails: (String) -> Unit = {},
    onOpenSeriesOverview: (String) -> Unit = onOpenDetails,
    onOpenSeriesGuide: (String) -> Unit = onOpenSeriesOverview,
    onEndReached: () -> Unit = {},
    onSearchClick: () -> Unit = {},
    onScheduleClick: () -> Unit = {},
    onHistoryClick: () -> Unit = {},
    onSettingsClick: () -> Unit = {},
    onUpdateClick: () -> Unit = {},
    onHomeMenuLabelsVisibilitySelected: (Boolean) -> Unit = {},
    onAuthClick: () -> Unit = {},
    onRetry: () -> Unit = {},
    onPagingRetry: () -> Unit = {},
    onResume: () -> Unit = {},
    selectedNavItem: NavItem = NavItem.HOME,
    onNavItemSelected: (NavItem) -> Unit = {},
    onNavItemLongClick: (NavItem) -> Unit = {},
    savedAppUpdate: SavedAppUpdate? = null,
    isUpdateDownloading: Boolean = false,
    updateDownloadProgress: Int? = null,
    loadReleasePreview: suspend (String) -> HomeReleasePreview = { HomeReleasePreview() },
    onCatalogSortSelected: (CatalogSort) -> Unit = {},
    onReleaseFilterSelected: (ReleaseWatchFilter) -> Unit = {},
    onFavoriteSeriesSelected: (Boolean) -> Unit = {},
    onSeriesStatusSelected: (SeriesStatus) -> Unit = {},
) {
    val focusState by if (focusStateFlow != null) {
        focusStateFlow.collectAsStateWithLifecycle()
    } else {
        remember { mutableStateOf(HomeFocusState(selectedItemKey = externalSelectedItemKey)) }
    }
    val resolvedExternalSelectedItemKey = focusState.selectedItemKey

    val lifecycleOwner = LocalLifecycleOwner.current
    val activeModeData = state.modeData(state.selectedMode)
    val isSeriesCatalog = state.selectedMode == HomeFeedMode.Series
    val isCatalog = state.selectedMode == HomeFeedMode.Movies || isSeriesCatalog
    val isFavorites = state.selectedMode == HomeFeedMode.Favorites
    val isFavoriteSeries = isFavorites && state.showFavoriteSeries
    val seriesStatus = activeModeData.seriesStatus
    val sortOptions = if (isSeriesCatalog && seriesStatus == SeriesStatus.Completed) {
        completedSeriesSortOptions
    } else {
        catalogSortOptions
    }
    val hasReleaseWatchFilter =
        (isFavorites && !isFavoriteSeries) || state.selectedMode == HomeFeedMode.AllNew
    val releaseWatchFilter = if (isFavorites) state.favoriteReleaseFilter else state.newReleaseFilter
    val releaseFilterOptions = if (isFavorites) favoriteFilterOptions else newReleaseFilterOptions
    val isFilteredNewFeed =
        state.selectedMode == HomeFeedMode.AllNew && releaseWatchFilter != ReleaseWatchFilter.All
    val activeItems = if (isFilteredNewFeed) state.visibleNewItems else activeModeData.items
    val filteredPagingError = activeModeData.pagingErrorMessage.takeIf {
        isFilteredNewFeed &&
            state.newFavoritesStatus == null &&
            state.canPageNewFeed &&
            activeItems.isEmpty()
    }
    val activeModeState = if (isFilteredNewFeed && state.newFavoritesStatus != null) {
        state.newFavoritesStatus
    } else if (isFilteredNewFeed && activeModeData.contentState is HomeModeContentState.Content) {
        when {
            activeItems.isNotEmpty() -> HomeModeContentState.Content(activeItems)
            filteredPagingError != null -> HomeModeContentState.Error(filteredPagingError)
            state.canPageNewFeed -> HomeModeContentState.Loading
            else -> HomeModeContentState.Empty
        }
    } else {
        activeModeData.contentState
    }
    val isEmptyRail = activeModeState == HomeModeContentState.Empty
    val isAllNewMode by remember(state.selectedMode) {
        derivedStateOf { state.selectedMode == HomeFeedMode.AllNew }
    }
    val visibleModes = remember(state.availableModes, isAuthenticated) {
        HomeFeedMode.entries.filter {
            it in state.availableModes && (isAuthenticated || it != HomeFeedMode.Favorites)
        }
    }
    val modeSwitchOrder = visibleModes
    LaunchedEffect(isAuthenticated, state.selectedMode) {
        if (!isAuthenticated && state.selectedMode == HomeFeedMode.Favorites) {
            onModeSelected(HomeFeedMode.AllNew)
        }
    }
    val activeRailId = when (state.selectedMode) {
        HomeFeedMode.AllNew -> HOME_RAIL_ALL_NEW
        HomeFeedMode.Favorites -> HOME_RAIL_FAVORITES
        HomeFeedMode.Movies -> HOME_RAIL_MOVIES
        HomeFeedMode.Series -> HOME_RAIL_SERIES
    }
    val itemKeys = remember(activeItems) { activeItems.map { it.detailsUrl } }
    var focusedItemKey by rememberSaveable(state.selectedMode, itemKeys) {
        mutableStateOf(
            resolvedExternalSelectedItemKey ?: state.selectedItemKey ?: itemKeys.firstOrNull(),
        )
    }
    var lastSyncedKey by remember { mutableStateOf<String?>(null) }
    var startupContentFocusPending by rememberSaveable { mutableStateOf(true) }
    var initialMenuFocusIgnored by remember { mutableStateOf(false) }
    var pendingRailMode by remember { mutableStateOf<HomeFeedMode?>(null) }
    val isSwitchingModeFromRail = pendingRailMode != null
    var contentReturnFocusRequestVersion by remember { mutableStateOf(0) }
    var isContentRailFocused by remember(activeRailId) { mutableStateOf(false) }
    var isFilterFocusPending by remember(activeRailId) { mutableStateOf(false) }
    var showSeriesStatuses by remember(activeRailId) { mutableStateOf(false) }
    var statusReturnRequester by remember(activeRailId) { mutableStateOf<FocusRequester?>(null) }
    var isHomeMenuFocused by rememberSaveable { mutableStateOf(true) }
    val shouldShowHomeMenuLabels = state.isHomeMenuLabelsEnabled || isHomeMenuFocused

    LaunchedEffect(
        resolvedExternalSelectedItemKey,
        state.selectedItemKey,
        state.selectedMode,
        itemKeys,
    ) {
        val preferredKey =
            resolvedExternalSelectedItemKey ?: state.selectedItemKey ?: itemKeys.firstOrNull()
        if (preferredKey != null && preferredKey != lastSyncedKey) {
            focusedItemKey = preferredKey
            lastSyncedKey = preferredKey
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                startupContentFocusPending = true
                initialMenuFocusIgnored = false
                pendingRailMode = null
                onResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val modeFocusRequesters = remember {
        HomeFeedMode.entries.associateWith { FocusRequester() }
    }
    val searchRequester = remember { FocusRequester() }
    val scheduleRequester = remember { FocusRequester() }
    val historyRequester = remember { FocusRequester() }
    val settingsRequester = remember { FocusRequester() }
    val updateRequester = remember { FocusRequester() }
    val menuLabelsRequester = remember { FocusRequester() }
    val loginActionRequester = remember { FocusRequester() }
    val retryActionRequester = remember { FocusRequester() }
    val contentEntryRequester = remember { FocusRequester() }
    val filterFocusRequester = remember { FocusRequester() }
    val cardFocusRequesters = remember(activeRailId) {
        linkedMapOf<String, FocusRequester>()
    }
    val focusScope = rememberCoroutineScope()
    val activeItemFocusKeys = remember(activeRailId, itemKeys) {
        itemKeys.map { detailsUrl -> homeItemKey(activeRailId, detailsUrl) }
    }
    val activeItemFocusKeySet = remember(activeItemFocusKeys) { activeItemFocusKeys.toSet() }
    cardFocusRequesters.keys.retainAll(activeItemFocusKeySet)
    activeItemFocusKeys.forEach { itemKey ->
        cardFocusRequesters.getOrPut(itemKey) { FocusRequester() }
    }
    val newestContentDetailsUrl = itemKeys.firstOrNull()
    val newestContentRequester = newestContentDetailsUrl?.let { detailsUrl ->
        cardFocusRequesters[homeItemKey(activeRailId, detailsUrl)]
    }
    val contentFocusTarget = when (activeModeState) {
        is HomeModeContentState.Content -> newestContentRequester ?: contentEntryRequester
        is HomeModeContentState.Error -> retryActionRequester
        is HomeModeContentState.LoginRequired -> loginActionRequester
        HomeModeContentState.Empty -> filterFocusRequester
        else -> null
    }
    val railItems = (activeModeState as? HomeModeContentState.Content)?.items ?: activeItems
    val focusedItem = railItems.firstOrNull { it.detailsUrl == focusedItemKey }
        ?: state.selectedItem
        ?: railItems.firstOrNull()
    val focusedDetailsUrl = focusedItem?.detailsUrl
    val lostFilmHost = LocalLostFilmBaseUrl.current
    var releasePreview by remember(focusedDetailsUrl, lostFilmHost) {
        mutableStateOf(HomeReleasePreview())
    }
    LaunchedEffect(focusedDetailsUrl, lostFilmHost) {
        if (focusedDetailsUrl != null) {
            delay(300)
            releasePreview = loadReleasePreview(focusedDetailsUrl)
        }
    }
    val heroItem = focusedItem?.let { item ->
        releasePreview.description?.let { item.copy(episodeOverviewRu = it) } ?: item
    }
    fun switchModeFromRail(offset: Int) {
        val currentIndex = modeSwitchOrder.indexOf(state.selectedMode)
        if (currentIndex < 0 || modeSwitchOrder.size < 2) return
        val nextIndex = (currentIndex + offset + modeSwitchOrder.size) % modeSwitchOrder.size
        val nextMode = modeSwitchOrder[nextIndex]
        pendingRailMode = nextMode
        onModeSelected(nextMode)
    }

    val startupAuxFocusTarget = when (activeModeState) {
        is HomeModeContentState.Error -> retryActionRequester
        is HomeModeContentState.LoginRequired -> loginActionRequester
        HomeModeContentState.Empty -> filterFocusRequester
        else -> null
    }

    val shouldFocusContent = if (isSwitchingModeFromRail) pendingRailMode == state.selectedMode else startupContentFocusPending
    LaunchedEffect(shouldFocusContent, activeModeState, startupAuxFocusTarget) {
        if (!shouldFocusContent || startupAuxFocusTarget == null) {
            return@LaunchedEffect
        }
        if (activeModeState == HomeModeContentState.Loading) {
            return@LaunchedEffect
        }
        if (requestFocusWhenReady(startupAuxFocusTarget)) {
            pendingRailMode = null
            startupContentFocusPending = false
            isFilterFocusPending = false
        }
    }

    fun focusFilterDuringReload() {
        isFilterFocusPending = true
        startupContentFocusPending = true
        filterFocusRequester.requestFocus()
        isHomeMenuFocused = false
        focusedItemKey = null
    }

    fun selectReleaseFilter(filter: ReleaseWatchFilter) {
        if (filter == releaseWatchFilter) return
        focusFilterDuringReload()
        onReleaseFilterSelected(filter)
    }

    fun selectCatalogSort(sort: CatalogSort) {
        if (showSeriesStatuses || sort == activeModeData.catalogSort) return
        if (isFavoriteSeries || isContentRailFocused) focusFilterDuringReload()
        focusedItemKey = null
        onCatalogSortSelected(sort)
    }

    fun openSeriesStatuses() {
        if (showSeriesStatuses) return
        statusReturnRequester = if (isContentRailFocused) {
            focusedItemKey?.let { cardFocusRequesters[homeItemKey(activeRailId, it)] }
                ?: newestContentRequester
        } else {
            modeFocusRequesters[HomeFeedMode.Series]
        }
        showSeriesStatuses = true
    }

    fun switchFavoritesView() {
        focusFilterDuringReload()
        onFavoriteSeriesSelected(!isFavoriteSeries)
    }

    fun dismissSeriesStatuses() {
        showSeriesStatuses = false
        statusReturnRequester?.let { requester ->
            focusScope.launch { requestFocusWhenReady(requester) }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                val keyEvent = event.nativeKeyEvent
                val isInitialPress =
                    keyEvent.action == KeyEvent.ACTION_DOWN && keyEvent.repeatCount == 0
                val channelStep = when (keyEvent.keyCode) {
                    KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP -> 1
                    KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> -1
                    else -> 0
                }
                if (isFavorites && channelStep != 0) {
                    if (isInitialPress) switchFavoritesView()
                    return@onPreviewKeyEvent true
                }
                if (hasReleaseWatchFilter) {
                    val option =
                        releaseFilterOptions.firstOrNull { it.key.keyCode == keyEvent.keyCode }
                            ?: return@onPreviewKeyEvent false
                    if (isInitialPress) selectReleaseFilter(option.filter)
                    return@onPreviewKeyEvent true
                }
                if (!isCatalog && !isFavoriteSeries) return@onPreviewKeyEvent false
                if (isSeriesCatalog && keyEvent.keyCode == KeyEvent.KEYCODE_INFO) {
                    if (isInitialPress) openSeriesStatuses()
                    return@onPreviewKeyEvent true
                }
                if (isSeriesCatalog && channelStep != 0) {
                    if (isInitialPress && !showSeriesStatuses) {
                        val statuses = SeriesStatus.entries
                        val nextIndex =
                            (seriesStatus.ordinal + channelStep + statuses.size) % statuses.size
                        focusFilterDuringReload()
                        onSeriesStatusSelected(statuses[nextIndex])
                    }
                    return@onPreviewKeyEvent true
                }
                val option = sortOptions.firstOrNull { it.key.keyCode == keyEvent.keyCode }
                    ?: return@onPreviewKeyEvent false
                if (isInitialPress) selectCatalogSort(option.sort)
                true
            }
            .background(
                Brush.verticalGradient(
                    0f to LocalLostFilmColors.current.homeBackgroundTop,
                    0.34f to LocalLostFilmColors.current.homeBackgroundMid,
                    1f to BackgroundPrimary,
                ),
            ),
    ) {
        HomeBackdrop(backdropPath = releasePreview.backdropUrl ?: focusedItem?.backdropUrl)

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 22.dp, top = 22.dp, end = 10.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(26.dp),
        ) {
            val headerPrimaryRequester = modeFocusRequesters.getValue(state.selectedMode)

            BackHandler(enabled = isContentRailFocused && !showSeriesStatuses) {
                focusScope.launch {
                    requestFocusWhenReady(headerPrimaryRequester)
                }
            }

            HomeHeader(
                selectedMode = state.selectedMode,
                availableModes = visibleModes,
                isAuthenticated = isAuthenticated,
                onModeActivated = { mode ->
                    startupContentFocusPending = false
                    isHomeMenuFocused = true
                    if (mode in visibleModes) onModeSelected(mode)
                    focusScope.launch {
                        withFrameNanos { }
                        requestFocusWhenReady(modeFocusRequesters.getValue(mode))
                    }
                },
                onHeaderInteraction = {
                    if (!isSwitchingModeFromRail) {
                        isFilterFocusPending = false
                        if (initialMenuFocusIgnored) {
                            startupContentFocusPending = false
                        } else {
                            initialMenuFocusIgnored = true
                        }
                        isHomeMenuFocused = true
                    }
                },
                onBackToContent = {
                    if (contentFocusTarget == null) {
                        false
                    } else if (activeModeState is HomeModeContentState.Content) {
                        startupContentFocusPending = false
                        focusedItemKey = newestContentDetailsUrl
                        contentReturnFocusRequestVersion += 1
                        focusScope.launch {
                            requestFocusWhenReady(contentFocusTarget)
                        }
                        true
                    } else {
                        focusScope.launch {
                            requestFocusWhenReady(contentFocusTarget)
                        }
                        true
                    }
                },
                onSearchClick = onSearchClick,
                onScheduleClick = onScheduleClick,
                onHistoryClick = onHistoryClick,
                onSettingsClick = onSettingsClick,
                onUpdateClick = if (savedAppUpdate != null) onUpdateClick else onRetry,
                selectedNavItem = selectedNavItem,
                onNavItemSelected = onNavItemSelected,
                onNavItemLongClick = onNavItemLongClick,
                updateVersionText = savedAppUpdate?.latestVersion,
                isUpdateDownloading = isUpdateDownloading,
                updateDownloadProgress = updateDownloadProgress,
                modeFocusRequesters = modeFocusRequesters,
                searchFocusRequester = searchRequester,
                scheduleFocusRequester = scheduleRequester,
                historyFocusRequester = historyRequester,
                updateFocusRequester = updateRequester,
                settingsFocusRequester = settingsRequester,
                menuLabelsFocusRequester = menuLabelsRequester,
                downTarget = contentFocusTarget,
                showLabels = shouldShowHomeMenuLabels,
                menuLabelsEnabled = state.isHomeMenuLabelsEnabled,
                onHomeMenuLabelsVisibilitySelected = onHomeMenuLabelsVisibilitySelected,
                isVisualFocusEnabled = !isSwitchingModeFromRail,
                modifier = Modifier
                    .width(if (shouldShowHomeMenuLabels) ExpandedMenuWidth else CollapsedMenuWidth)
                    .fillMaxHeight(),
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(top = 8.dp),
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
                                onSortSelected = ::selectCatalogSort,
                            )
                        } else {
                            ReleaseWatchFilterLegend(
                                selectedFilter = releaseWatchFilter,
                                options = releaseFilterOptions,
                                onFilterSelected = ::selectReleaseFilter,
                            )
                        }
                        if (isFavorites) {
                            Text(
                                text = stringResource(R.string.home_favorites_view_shortcut),
                                modifier = Modifier.focusProperties { canFocus = false }
                                    .clickable(onClick = ::switchFavoritesView),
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
                        onSortSelected = ::selectCatalogSort,
                        onStatusClick = if (isSeriesCatalog) ::openSeriesStatuses else null,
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
                        onAction = onRetry,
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
                            onAction = onRetry,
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
                                        onItemFocused = { detailsUrl ->
                                            isFilterFocusPending = false
                                            startupContentFocusPending = false
                                            isHomeMenuFocused = false
                                            if (pendingRailMode ==
                                                state.selectedMode
                                            ) {
                                                pendingRailMode = null
                                            }
                                            focusedItemKey = detailsUrl
                                            onItemFocused(detailsUrl)
                                        },
                                        onRailFocusChanged = { isFocused ->
                                            isContentRailFocused = isFocused
                                            if (isFocused) {
                                                isHomeMenuFocused = false
                                            }
                                        },
                                        onOpenDetails = if (isSeriesCatalog || isFavoriteSeries) {
                                            onOpenSeriesGuide
                                        } else {
                                            onOpenDetails
                                        },
                                        onMoveToPreviousMode = { switchModeFromRail(offset = -1) },
                                        onMoveToNextMode = { switchModeFromRail(offset = 1) },
                                        onEndReached = onEndReached,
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
                                                    ReleaseWatchFilter.All, ReleaseWatchFilter.Favorites -> stringResource(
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
                                            onPagingRetry
                                        } else {
                                            onRetry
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
                                        onAction = onAuthClick,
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
                                    onAction = onPagingRetry,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (showSeriesStatuses) {
            BackHandler { dismissSeriesStatuses() }
            SeriesStatusPicker(
                selectedStatus = seriesStatus,
                onSelected = { status ->
                    if (status == seriesStatus) {
                        dismissSeriesStatuses()
                    } else {
                        focusFilterDuringReload()
                        showSeriesStatuses = false
                        onSeriesStatusSelected(status)
                    }
                },
            )
        }
    }
}

internal data class CatalogSortOption(
    val sort: CatalogSort,
    val key: RemoteColorKey,
    val label: String,
)

internal fun Modifier.loopingTitle(): Modifier = basicMarquee(
    iterations = Int.MAX_VALUE,
    initialDelayMillis = 2_000,
    repeatDelayMillis = 0,
    spacing = MarqueeSpacing(32.dp),
)

private fun demoHomeUiState(): HomeUiState {
    val demoItem = ReleaseSummary(
        id = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/",
        kind = ReleaseKind.SERIES,
        titleRu = "9-1-1",
        episodeTitleRu = "Маменькин сынок",
        seasonNumber = 9,
        episodeNumber = 13,
        releaseDateRu = "14.03.2026",
        posterUrl = "https://www.lostfilm.today/Static/Images/362/Posters/image_s9.jpg",
        detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/",
        pageNumber = 1,
        positionInPage = 0,
        fetchedAt = 0L,
    )

    return HomeUiState(
        items = listOf(demoItem),
        allNewModeState = HomeModeContentState.Content(listOf(demoItem)),
        selectedItem = demoItem,
        selectedItemKey = demoItem.detailsUrl,
        hasNextPage = true,
    )
}

internal suspend fun requestFocusWhenReady(requester: FocusRequester): Boolean {
    var focusMoved = false
    withTimeoutOrNull(1_000L) {
        while (!focusMoved) {
            withFrameNanos { }
            focusMoved =
                runCatching { requester.requestFocus(FocusDirection.Enter) }.getOrDefault(false)
        }
    }
    return focusMoved
}
