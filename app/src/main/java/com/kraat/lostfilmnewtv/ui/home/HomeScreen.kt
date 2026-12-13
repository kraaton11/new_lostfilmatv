package com.kraat.lostfilmnewtv.ui.home

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.ui.components.LocalLostFilmBaseUrl
import com.kraat.lostfilmnewtv.ui.theme.BackgroundPrimary
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.updates.SavedAppUpdate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    state: HomeUiState = demoHomeUiState(),
    actions: HomeActions = HomeActions(),
    services: HomeScreenServices = HomeScreenServices(),
    savedAppUpdate: SavedAppUpdate? = null,
    isUpdateDownloading: Boolean = false,
    updateDownloadProgress: Int? = null,
) {
    val focusState by if (services.focusStateFlow != null) {
        services.focusStateFlow.collectAsStateWithLifecycle()
    } else {
        remember {
            mutableStateOf(HomeFocusState(selectedItemKey = services.externalSelectedItemKey))
        }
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
    val releaseWatchFilter =
        if (isFavorites) state.favoriteReleaseFilter else state.newReleaseFilter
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
    val hasFilterRow = hasReleaseWatchFilter || isCatalog || isFavoriteSeries
    val isAllNewMode by remember(state.selectedMode) {
        derivedStateOf { state.selectedMode == HomeFeedMode.AllNew }
    }
    val visibleModes = remember(state.availableModes, services.isAuthenticated) {
        HomeFeedMode.entries.filter {
            it in state.availableModes && (services.isAuthenticated || it != HomeFeedMode.Favorites)
        }
    }
    val modeSwitchOrder = visibleModes
    LaunchedEffect(services.isAuthenticated, state.selectedMode) {
        if (!services.isAuthenticated && state.selectedMode == HomeFeedMode.Favorites) {
            actions.onModeSelected(HomeFeedMode.AllNew)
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
    var suppressNextHeaderInteraction by remember { mutableStateOf(false) }
    var pendingRailMode by remember { mutableStateOf<HomeFeedMode?>(null) }
    val isSwitchingModeFromRail = pendingRailMode != null
    var contentReturnFocusRequestVersion by remember { mutableStateOf(0) }
    var isContentRailFocused by remember(activeRailId) { mutableStateOf(false) }
    var isFilterRowFocused by remember(activeRailId) { mutableStateOf(false) }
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
                actions.onResume()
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
    val requesterCache = remember(activeRailId) { linkedMapOf<String, FocusRequester>() }
    val focusScope = rememberCoroutineScope()
    val cardFocusRequesters = remember(activeRailId, itemKeys) {
        val activeKeys = itemKeys.mapTo(linkedSetOf()) { detailsUrl ->
            homeItemKey(activeRailId, detailsUrl)
        }
        requesterCache.keys.retainAll(activeKeys)
        activeKeys.forEach { itemKey ->
            requesterCache.getOrPut(itemKey) { FocusRequester() }
        }
        requesterCache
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
            releasePreview = actions.loadReleasePreview(focusedDetailsUrl)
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
        actions.onModeSelected(nextMode)
    }

    fun focusFilterRow() {
        isFilterRowFocused = true
        focusScope.launch { requestFocusWhenReady(filterFocusRequester) }
    }

    fun focusContentOrNextMode() {
        isFilterRowFocused = false
        val target = contentFocusTarget
        if (target != null && activeModeState is HomeModeContentState.Content) {
            focusScope.launch { requestFocusWhenReady(target) }
        } else {
            switchModeFromRail(offset = 1)
        }
    }

    val startupAuxFocusTarget = when (activeModeState) {
        is HomeModeContentState.Error -> retryActionRequester
        is HomeModeContentState.LoginRequired -> loginActionRequester
        HomeModeContentState.Empty -> filterFocusRequester
        else -> null
    }

    val shouldFocusContent =
        if (isSwitchingModeFromRail) {
            pendingRailMode == state.selectedMode
        } else {
            startupContentFocusPending
        }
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
            isFilterRowFocused = false
        }
    }

    fun focusFilterDuringReload() {
        isFilterRowFocused = true
        startupContentFocusPending = false
        focusScope.launch { requestFocusWhenReady(filterFocusRequester) }
        suppressNextHeaderInteraction = true
        isHomeMenuFocused = false
        focusedItemKey = null
    }

    fun selectReleaseFilter(filter: ReleaseWatchFilter) {
        if (filter == releaseWatchFilter) return
        focusFilterDuringReload()
        actions.onReleaseFilterSelected(filter)
    }

    fun selectCatalogSort(sort: CatalogSort) {
        if (showSeriesStatuses || sort == activeModeData.catalogSort) return
        if (isFavoriteSeries || isContentRailFocused) focusFilterDuringReload()
        focusedItemKey = null
        actions.onCatalogSortSelected(sort)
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
        actions.onFavoriteSeriesSelected(!isFavoriteSeries)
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
                if (isInitialPress && keyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    if (isFilterRowFocused) {
                        switchModeFromRail(offset = -1)
                        return@onPreviewKeyEvent true
                    }
                    if (isContentRailFocused && hasFilterRow) {
                        focusFilterRow()
                        return@onPreviewKeyEvent true
                    }
                }
                if (isInitialPress && keyEvent.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (isFilterRowFocused) {
                        focusContentOrNextMode()
                        return@onPreviewKeyEvent true
                    }
                    if (isContentRailFocused) {
                        switchModeFromRail(offset = 1)
                        return@onPreviewKeyEvent true
                    }
                }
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
                        actions.onSeriesStatusSelected(statuses[nextIndex])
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
                isAuthenticated = services.isAuthenticated,
                onModeActivated = { mode ->
                    startupContentFocusPending = false
                    isHomeMenuFocused = true
                    if (mode in visibleModes) actions.onModeSelected(mode)
                    focusScope.launch {
                        withFrameNanos { }
                        requestFocusWhenReady(modeFocusRequesters.getValue(mode))
                    }
                },
                onHeaderInteraction = {
                    if (suppressNextHeaderInteraction) {
                        suppressNextHeaderInteraction = false
                        return@HomeHeader Unit
                    }
                    if (!isSwitchingModeFromRail) {
                        isFilterRowFocused = false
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
                onSearchClick = actions.onSearchClick,
                onScheduleClick = actions.onScheduleClick,
                onHistoryClick = actions.onHistoryClick,
                onSettingsClick = actions.onSettingsClick,
                onUpdateClick = if (savedAppUpdate !=
                    null
                ) {
                    actions.onUpdateClick
                } else {
                    actions.onRetry
                },
                selectedNavItem = services.selectedNavItem,
                onNavItemSelected = actions.onNavItemSelected,
                onNavItemLongClick = actions.onNavItemLongClick,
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
                onHomeMenuLabelsVisibilitySelected = actions.onHomeMenuLabelsVisibilitySelected,
                isVisualFocusEnabled = !isSwitchingModeFromRail,
                modifier = Modifier
                    .width(if (shouldShowHomeMenuLabels) ExpandedMenuWidth else CollapsedMenuWidth)
                    .fillMaxHeight(),
            )

            HomeContentColumn(
                state = state,
                actions = actions,
                activeModeData = activeModeData,
                activeModeState = activeModeState,
                isAllNewMode = isAllNewMode,
                isCatalog = isCatalog,
                isSeriesCatalog = isSeriesCatalog,
                isFavorites = isFavorites,
                isFavoriteSeries = isFavoriteSeries,
                hasReleaseWatchFilter = hasReleaseWatchFilter,
                releaseWatchFilter = releaseWatchFilter,
                releaseFilterOptions = releaseFilterOptions,
                sortOptions = sortOptions,
                seriesStatus = seriesStatus,
                filteredPagingError = filteredPagingError,
                heroItem = heroItem,
                focusedItem = focusedItem,
                releasePreview = releasePreview,
                activeRailId = activeRailId,
                focusedItemKey = focusedItemKey,
                cardFocusRequesters = cardFocusRequesters,
                contentEntryRequester = contentEntryRequester,
                shouldFocusContent = shouldFocusContent,
                contentReturnFocusRequestVersion = contentReturnFocusRequestVersion,
                headerPrimaryRequester = headerPrimaryRequester,
                filterFocusRequester = filterFocusRequester,
                retryActionRequester = retryActionRequester,
                loginActionRequester = loginActionRequester,
                onSelectReleaseFilter = { filter -> selectReleaseFilter(filter) },
                onSelectCatalogSort = { sort -> selectCatalogSort(sort) },
                onOpenSeriesStatuses = { openSeriesStatuses() },
                onSwitchFavoritesView = { switchFavoritesView() },
                onItemFocused = { detailsUrl ->
                    isFilterRowFocused = false
                    startupContentFocusPending = false
                    isHomeMenuFocused = false
                    if (pendingRailMode == state.selectedMode) {
                        pendingRailMode = null
                    }
                    focusedItemKey = detailsUrl
                    actions.onItemFocused(detailsUrl)
                },
                onRailFocusChanged = { isFocused ->
                    isContentRailFocused = isFocused
                    if (isFocused) {
                        isFilterRowFocused = false
                        isHomeMenuFocused = false
                    }
                },
                onMoveToPreviousMode = { switchModeFromRail(offset = -1) },
                onMoveToNextMode = { switchModeFromRail(offset = 1) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(top = 8.dp),
            )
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
                        actions.onSeriesStatusSelected(status)
                    }
                },
            )
        }
    }
}
