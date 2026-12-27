package com.kraat.lostfilmnewtv.ui.home

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.ui.components.LocalLostFilmBaseUrl
import com.kraat.lostfilmnewtv.ui.components.LocalProgressActions
import com.kraat.lostfilmnewtv.ui.components.LocalViewing
import com.kraat.lostfilmnewtv.ui.components.RemoteColorKey
import com.kraat.lostfilmnewtv.ui.theme.BackgroundPrimary
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.updates.SavedAppUpdate
import kotlinx.coroutines.delay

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

    val lifecycleOwner = LocalLifecycleOwner.current
    val positions = LocalViewing.current
    var filter by rememberSaveable { mutableStateOf(ContinueFilter.All) }
    var allEpisodes by rememberSaveable { mutableStateOf(false) }
    var controlsFocused by remember { mutableStateOf(false) }
    var continueKey by rememberSaveable { mutableStateOf<String?>(null) }
    val hasProgress = positions.latest.isNotEmpty()
    val entries = remember(positions, filter, allEpisodes) { positions.visibleEntries(filter, allEpisodes) }
    val progressActions = LocalProgressActions.current
    var continueSelected by rememberSaveable { mutableStateOf(false) }
    var continueGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var removedCard by remember { mutableStateOf<ReleaseSummary?>(null) }
    var restoringKey by remember { mutableStateOf<String?>(null) }
    val continueRequester = remember { FocusRequester() }
    val continuing = continueSelected && hasProgress
    // Local progress is independent of the server feed and its filters.
    val mode = state.selectedMode.takeUnless { continuing }
    val grouped = continuing && filter != ContinueFilter.Movies && !allEpisodes
    val episodeCounts = remember(grouped, positions) {
        if (grouped) positions.entries.filter { it.series }.groupingBy { it.group }.eachCount() else emptyMap()
    }
    val activeModeData = if (mode == null) {
        remember(entries) { continueWatchingData(entries) }
    } else {
        state.modeData(mode)
    }
    val isSeriesCatalog = mode == HomeFeedMode.Series
    val isCatalog = mode == HomeFeedMode.Movies || isSeriesCatalog
    val isFavorites = mode == HomeFeedMode.Favorites
    val isFavoriteSeries = isFavorites && state.showFavoriteSeries
    val seriesStatus = activeModeData.seriesStatus
    val sortOptions = if (isSeriesCatalog && seriesStatus == SeriesStatus.Completed) {
        completedSeriesSortOptions
    } else {
        catalogSortOptions
    }
    val hasReleaseWatchFilter =
        (isFavorites && !isFavoriteSeries) || mode == HomeFeedMode.AllNew
    val releaseWatchFilter =
        if (isFavorites) {
            state.favoriteReleaseFilter
        } else {
            state.newReleaseFilter.takeUnless { it == ReleaseWatchFilter.Favorites }
                ?: ReleaseWatchFilter.All
        }
    val releaseFilterOptions = favoriteFilterOptions
    val isFilteredNewFeed =
        mode == HomeFeedMode.AllNew && releaseWatchFilter != ReleaseWatchFilter.All
    val activeItems = if (isFilteredNewFeed) state.visibleNewItems else activeModeData.items
    val filteredPagingError = activeModeData.pagingErrorMessage.takeIf {
        isFilteredNewFeed && activeItems.isEmpty()
    }
    val activeModeState = if (mode == HomeFeedMode.AllNew &&
        state.fullScreenErrorMessage != null &&
        activeItems.isNotEmpty()
    ) {
        HomeModeContentState.Content(activeItems)
    } else if (isFilteredNewFeed && activeModeData.contentState is HomeModeContentState.Content) {
        when {
            activeItems.isNotEmpty() -> HomeModeContentState.Content(activeItems)
            filteredPagingError != null -> HomeModeContentState.Error(filteredPagingError)
            state.hasNextPage -> HomeModeContentState.Loading
            else -> HomeModeContentState.Empty
        }
    } else {
        activeModeData.contentState
    }
    val isAllNewMode = mode == HomeFeedMode.AllNew
    val visibleModes = remember(state.availableModes, services.isAuthenticated) {
        HomeFeedMode.entries.filter {
            it in state.availableModes && (services.isAuthenticated || it != HomeFeedMode.Favorites)
        }
    }
    val modeSwitchOrder = remember(visibleModes, hasProgress) {
        if (!hasProgress) visibleModes else visibleModes + listOf(null)
    }
    LaunchedEffect(services.isAuthenticated, mode) {
        if (!services.isAuthenticated && mode == HomeFeedMode.Favorites) {
            actions.onModeSelected(HomeFeedMode.AllNew)
        }
    }
    val activeRailId = when (mode) {
        null -> HOME_RAIL_CONTINUE
        HomeFeedMode.AllNew -> HOME_RAIL_ALL_NEW
        HomeFeedMode.Favorites -> HOME_RAIL_FAVORITES
        HomeFeedMode.Movies -> HOME_RAIL_MOVIES
        HomeFeedMode.Series -> HOME_RAIL_SERIES
    }
    val itemKeys = remember(activeItems) { activeItems.map { it.detailsUrl } }
    val indices = remember(itemKeys) { itemKeys.indices.associateBy(itemKeys::get) }
    val focusedKey = rememberSaveable(activeRailId, itemKeys) {
        val preferred = if (continuing) {
            val removed = removedCard
            if (removed != null && removed.detailsUrl !in indices) {
                itemKeys.getOrNull(removed.positionInPage.coerceAtMost(itemKeys.lastIndex))
            } else {
                activeItems.firstOrNull { it.id == continueKey }?.detailsUrl
                    ?: entries.firstOrNull { it.group == continueGroup }?.detailsUrl
            }
        } else {
            focusState.selectedItemKey?.takeIf { it in indices }
                ?: focusState.selectedItemIndex?.let(itemKeys::getOrNull)
                ?: state.selectedItemKey?.takeIf { it in indices }
        }
        mutableStateOf(preferred ?: itemKeys.firstOrNull())
    }
    var focusedItemKey by focusedKey
    var lastSyncedKey by remember { mutableStateOf<String?>(null) }
    val searchRequester = remember { FocusRequester() }
    val scheduleRequester = remember { FocusRequester() }
    val accountRequester = remember { FocusRequester() }
    val settingsRequester = remember { FocusRequester() }
    // The graph clears the selected action after Home is composed. Restore it once.
    var focusRequest by remember {
        val opener = when (services.selectedNavItem) {
            NavItem.SETTINGS -> settingsRequester
            NavItem.SEARCH -> searchRequester
            NavItem.SCHEDULE -> scheduleRequester
            NavItem.HISTORY, NavItem.AUTH -> accountRequester
            else -> null
        }
        mutableStateOf<HomeFocusRequest?>(
            opener?.let { HomeFocusRequest.Direct(it) } ?: HomeFocusRequest.Content(),
        )
    }
    val request = focusRequest
    val reload = request as? HomeFocusRequest.Reload
    val isSwitchingModeFromRail = request is HomeFocusRequest.SwitchMode
    var pendingModeIndex by remember(activeRailId) { mutableStateOf<Int?>(null) }
    var initialMenuFocusIgnored by remember { mutableStateOf(false) }
    var isContentRailFocused by remember(activeRailId) { mutableStateOf(false) }
    var showSeriesStatuses by remember(activeRailId) { mutableStateOf(false) }
    val hints = rememberHomeHints()
    var cardMenuTarget by remember { mutableStateOf<CardMenuOrigin?>(null) }
    var statusReturnRequester by remember(activeRailId) { mutableStateOf<FocusRequester?>(null) }
    var isHomeMenuFocused by rememberSaveable { mutableStateOf(true) }
    val menuWidth = if (state.isHomeMenuLabelsEnabled) ExpandedMenuWidth else CollapsedMenuWidth
    val menuGap = 26.dp
    val startInset = 22.dp
    val endInset = 10.dp
    val autoHide = state.isHomeMenuAutoHideEnabled
    val contentStart = if (autoHide) startInset else startInset + menuWidth + menuGap

    LaunchedEffect(services.focusStateFlow, state.selectedItemKey, activeRailId, itemKeys) {
        if (continuing) return@LaunchedEffect
        snapshotFlow { focusState.selectedItemKey }.collect { externalKey ->
            val preferredKey = externalKey?.takeIf { it in indices }
                ?: focusState.selectedItemIndex?.let(itemKeys::getOrNull)
                ?: state.selectedItemKey?.takeIf { it in indices }
                ?: itemKeys.firstOrNull()
            if (preferredKey != null && preferredKey != lastSyncedKey) {
                focusedItemKey = preferredKey
                lastSyncedKey = preferredKey
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (!isHomeMenuFocused && focusRequest == null) {
                    focusRequest = HomeFocusRequest.Content()
                    initialMenuFocusIgnored = false
                }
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
    val updateRequester = remember { FocusRequester() }
    val menuLabelsRequester = remember { FocusRequester() }
    val loginActionRequester = remember { FocusRequester() }
    val retryActionRequester = remember { FocusRequester() }
    val contentEntryRequester = remember { FocusRequester() }
    val filterFocusRequester = remember { FocusRequester() }
    val statusFocusRequester = remember { FocusRequester() }
    val colorFocusRequesters = remember {
        RemoteColorKey.entries.associateWith { FocusRequester() }
    }
    val requesterCache = remember(activeRailId) { linkedMapOf<String, FocusRequester>() }
    val listState = key(activeRailId) { rememberLazyListState() }
    val cardFocusRequesters = remember(activeRailId, itemKeys) {
        requesterCache.keys.retainAll(indices.keys)
        itemKeys.forEach { itemKey ->
            requesterCache.getOrPut(itemKey) { FocusRequester() }
        }
        requesterCache
    }
    val newestContentDetailsUrl = itemKeys.firstOrNull()
    val newestContentRequester = newestContentDetailsUrl?.let { detailsUrl ->
        cardFocusRequesters[detailsUrl]
    }
    val contentFocusTarget = when (activeModeState) {
        is HomeModeContentState.Content -> newestContentRequester ?: contentEntryRequester
        is HomeModeContentState.Error -> retryActionRequester
        is HomeModeContentState.LoginRequired -> loginActionRequester
        HomeModeContentState.Empty -> filterFocusRequester
        else -> null
    }
    val railItems = (activeModeState as? HomeModeContentState.Content)?.items ?: activeItems
    val host = LocalLostFilmBaseUrl.current
    val fallback = state.selectedItem.takeUnless { continuing }
    val selection = remember(railItems, focusedKey, fallback, host) {
        HomeSelection(railItems, focusedKey, fallback, indices)
    }
    fun commitModeSwitch(nextMode: HomeFeedMode?) {
        pendingModeIndex = null
        focusRequest = HomeFocusRequest.SwitchMode(nextMode)
        continueSelected = nextMode == null
        if (nextMode != null) actions.onModeSelected(nextMode)
    }

    fun switchModeFromRail(offset: Int) {
        if (modeSwitchOrder.size < 2) return
        val currentIndex = modeSwitchOrder.indexOf(mode)
        val from = pendingModeIndex ?: currentIndex
        if (from < 0) return
        val nextIndex = (from + offset + modeSwitchOrder.size) % modeSwitchOrder.size
        val nextMode = modeSwitchOrder[nextIndex]
        pendingModeIndex = nextIndex.takeUnless { nextMode == mode }
    }

    LaunchedEffect(pendingModeIndex, modeSwitchOrder) {
        val index = pendingModeIndex ?: return@LaunchedEffect
        delay(500)
        commitModeSwitch(modeSwitchOrder.getOrNull(index))
    }

    // Снимаем позицию до удаления узла, пока Compose ещё не передал фокус меню.
    var railAnchor by remember(activeRailId) { mutableStateOf<RailAnchor?>(null) }
    val missingIndex = remember(activeRailId, itemKeys) {
        railAnchor?.takeIf {
            isContentRailFocused &&
                it.url !in indices &&
                removedCard == null &&
                focusRequest == null &&
                cardMenuTarget == null &&
                !showSeriesStatuses
        }?.index
    }
    LaunchedEffect(activeRailId, itemKeys) {
        if (missingIndex != null && focusRequest == null) {
            focusedItemKey = itemKeys.getOrNull(missingIndex) ?: itemKeys.lastOrNull()
            railAnchor = null
            focusRequest = HomeFocusRequest.Content()
        }
    }

    val headerPrimaryRequester = mode?.let(modeFocusRequesters::getValue) ?: continueRequester
    val filterTarget = colorFocusRequesters.getValue(filter.key)
    fun selectContinue(key: RemoteColorKey) {
        val option = ContinueFilter.entries.firstOrNull { it.key == key }
        if (option != null) {
            filter = option
        } else if (filter != ContinueFilter.Movies) {
            allEpisodes = !allEpisodes
        } else {
            return
        }
        if (controlsFocused) {
            focusRequest = HomeFocusRequest.Direct(colorFocusRequesters.getValue(key))
        } else if (isContentRailFocused) {
            focusRequest = HomeFocusRequest.Content()
        }
    }
    LaunchedEffect(positions, entries, restoringKey, continuing) {
        val restored = restoringKey?.let { key -> positions.entries.firstOrNull { it.key == key } }
        val previous = removedCard
        if (restored != null && restored !in entries) {
            restoringKey = null
        } else if (restored != null) {
            continueKey = restored.key
            restoringKey = null
            continueSelected = true
            continueGroup = restored.group
            focusedItemKey = restored.detailsUrl
            focusRequest = HomeFocusRequest.Content()
        } else if (!hasProgress && continueSelected) {
            continueSelected = false
            continueGroup = null
            removedCard = null
            focusRequest = HomeFocusRequest.Direct(headerPrimaryRequester)
        } else if (continuing && entries.isEmpty()) {
            removedCard = null
            focusRequest = HomeFocusRequest.Direct(filterTarget)
        } else if (continuing && previous != null && previous.detailsUrl !in indices) {
            removedCard = null
            val index = (railAnchor?.index ?: previous.positionInPage).coerceAtMost(entries.lastIndex)
            val next = entries[index]
            continueKey = next.key
            continueGroup = next.group
            focusedItemKey = next.detailsUrl
            railAnchor = RailAnchor(next.detailsUrl, index)
            if (!isContentRailFocused) focusRequest = HomeFocusRequest.Content()
        }
    }
    val loading = activeModeState == HomeModeContentState.Loading
    val targetIndex = if (request == null) 0 else indices[focusedItemKey] ?: 0
    val target = when {
        request == null -> null
        request is HomeFocusRequest.Direct -> request.target
        request is HomeFocusRequest.SwitchMode && request.mode != mode -> null
        loading && reload != null -> reload.target ?: filterFocusRequester
        reload?.matches?.invoke(state) == false -> null
        continuing && entries.isEmpty() -> filterTarget
        activeModeState is HomeModeContentState.Content ->
            itemKeys.getOrNull(targetIndex)?.let {
                cardFocusRequesters[it]
            }
        else -> contentFocusTarget
    }
    LaunchedEffect(request, target, targetIndex, loading, listState) {
        if (request == null || target == null || focusRequest !== request) return@LaunchedEffect
        // Загрузка началась. Ждём результат, даже если вернётся та же ошибка.
        if (loading && reload?.isUnfiltered == true) {
            focusRequest = HomeFocusRequest.Reload(null, null)
            return@LaunchedEffect
        }
        if (request !is HomeFocusRequest.Direct &&
            activeModeState is HomeModeContentState.Content
        ) {
            listState.scrollToItem(targetIndex)
        }
        val focused = requestFocusWhenReady(target) { focusRequest === request }
        if (focusRequest !== request) return@LaunchedEffect
        // При загрузке фильтр лишь удерживает фокус до появления результата.
        if (loading && reload != null) return@LaunchedEffect
        if (focused && target == headerPrimaryRequester) {
            isHomeMenuFocused = true
            isContentRailFocused = false
        }
        focusRequest = null
    }

    fun beginReload(
        filter: ReleaseWatchFilter? = null,
        target: FocusRequester? = null,
        matches: (HomeUiState) -> Boolean,
    ) {
        focusRequest = HomeFocusRequest.Reload(filter, matches, target)
        isHomeMenuFocused = false
        focusedItemKey = null
    }

    fun selectReleaseFilter(filter: ReleaseWatchFilter) {
        val pending = (focusRequest as? HomeFocusRequest.Reload)?.filter
        if (filter == (pending ?: releaseWatchFilter)) return
        beginReload(
            filter = filter,
            target = colorFocusRequesters[releaseFilterOptions.first { it.filter == filter }.key],
        ) {
            (if (isFavorites) it.favoriteReleaseFilter else it.newReleaseFilter) == filter
        }
        actions.onReleaseFilterSelected(filter)
    }

    fun toggleFavoriteEpisodes() {
        beginReload(target = colorFocusRequesters[RemoteColorKey.Blue]) {
            it.latestFavoriteEpisodesOnly != state.latestFavoriteEpisodesOnly
        }
        actions.onToggleFavoriteEpisodes()
    }

    fun selectCatalogSort(sort: CatalogSort, fromCardMenu: Boolean = false) {
        if (showSeriesStatuses || sort == activeModeData.catalogSort) return
        val restoreList = fromCardMenu ||
            isContentRailFocused ||
            activeModeState == HomeModeContentState.Empty
        if (isFavoriteSeries || restoreList || reload != null) {
            beginReload(
                target = colorFocusRequesters[sortOptions.first { it.sort == sort }.key],
            ) { it.modeData(it.selectedMode).catalogSort == sort }
        }
        focusedItemKey = null
        actions.onCatalogSortSelected(sort)
    }

    fun openSeriesStatuses() {
        if (showSeriesStatuses) return
        statusReturnRequester = if (isContentRailFocused) {
            focusedItemKey?.let {
                cardFocusRequesters[it]
            }
                ?: newestContentRequester
        } else {
            modeFocusRequesters[HomeFeedMode.Series]
        }
        showSeriesStatuses = true
    }

    fun selectFavoritesView(showSeries: Boolean) {
        if (showSeries == isFavoriteSeries) return
        beginReload { it.showFavoriteSeries == showSeries }
        actions.onFavoriteSeriesSelected(showSeries)
    }

    fun dismissSeriesStatuses() {
        showSeriesStatuses = false
        statusReturnRequester?.let { requester ->
            focusRequest = HomeFocusRequest.Direct(requester)
        }
    }

    fun closeCardMenu(restoreFocus: Boolean = true) {
        val target = cardMenuTarget ?: return
        cardMenuTarget = null
        if (restoreFocus) {
            focusedItemKey = target.poster?.detailsUrl
            focusRequest = HomeFocusRequest.Content()
        }
    }

    val canReturnToMenu = !showSeriesStatuses && cardMenuTarget == null

    val undoKey = positions.removedKey?.takeIf { canReturnToMenu }

    fun undoRemoval() {
        val key = undoKey ?: return
        restoringKey = key
        progressActions?.undoRemoval(key)
    }

    fun backToMenu() {
        pendingModeIndex = null
        focusRequest = HomeFocusRequest.Direct(headerPrimaryRequester)
    }

    fun backToContent(): Boolean {
        if (contentFocusTarget == null) return false
        if (!autoHide && !continuing) focusedItemKey = newestContentDetailsUrl
        // Видимой карточке возвращаем фокус без прокрутки. Для другой вкладки
        // сначала прокручиваем ленту к её сохранённой позиции.
        val current = focusedItemKey
        val visible = autoHide && listState.layoutInfo.visibleItemsInfo.any {
            itemKeys.getOrNull(it.index) == current
        }
        focusRequest = if (visible && current != null) {
            HomeFocusRequest.Direct(cardFocusRequesters.getValue(current))
        } else {
            HomeFocusRequest.Content()
        }
        return true
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                // Пока открыто меню, пульт управляет только его пунктами.
                if (!canReturnToMenu) return@onPreviewKeyEvent false
                val keyEvent = event.nativeKeyEvent
                val isInitialPress =
                    keyEvent.action == KeyEvent.ACTION_DOWN && keyEvent.repeatCount == 0
                if (keyEvent.keyCode == KeyEvent.KEYCODE_BACK && undoKey != null) {
                    if (keyEvent.action == KeyEvent.ACTION_UP) undoRemoval()
                    return@onPreviewKeyEvent true
                }
                val returnToMenu = keyEvent.keyCode == KeyEvent.KEYCODE_BACK ||
                    (loading && keyEvent.keyCode == KeyEvent.KEYCODE_DPAD_LEFT)
                if (returnToMenu && focusRequest is HomeFocusRequest.Reload) {
                    if (isInitialPress) backToMenu()
                    return@onPreviewKeyEvent true
                }
                if (continuing) {
                    val key = RemoteColorKey.entries.firstOrNull { it.keyCode == keyEvent.keyCode }
                    if (key != null) {
                        if (isInitialPress) selectContinue(key)
                        return@onPreviewKeyEvent true
                    }
                    if (controlsFocused && keyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                        if (isInitialPress) backToMenu()
                        return@onPreviewKeyEvent true
                    }
                    if (controlsFocused && keyEvent.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                        if (isInitialPress && entries.isNotEmpty()) focusRequest = HomeFocusRequest.Content()
                        return@onPreviewKeyEvent true
                    }
                }
                val channelStep = when (keyEvent.keyCode) {
                    KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP -> 1
                    KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> -1
                    else -> 0
                }
                if (isFavorites && channelStep != 0) {
                    if (isInitialPress) selectFavoritesView(!isFavoriteSeries)
                    return@onPreviewKeyEvent true
                }
                if (hasReleaseWatchFilter) {
                    if (isFavorites && keyEvent.keyCode == RemoteColorKey.Blue.keyCode) {
                        if (isInitialPress) toggleFavoriteEpisodes()
                        return@onPreviewKeyEvent true
                    }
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
                    if (isInitialPress) {
                        val statuses = SeriesStatus.entries
                        val nextIndex =
                            (seriesStatus.ordinal + channelStep + statuses.size) % statuses.size
                        val next = statuses[nextIndex]
                        beginReload(target = statusFocusRequester) {
                            it.modeData(HomeFeedMode.Series).seriesStatus == next
                        }
                        actions.onSeriesStatusSelected(next)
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
        HomeSelectionBackdrop(
            expandedMenu = !autoHide && state.isHomeMenuLabelsEnabled,
            selection = selection,
            actions = actions,
            prefetchSeries = (isSeriesCatalog || isFavoriteSeries) &&
                isContentRailFocused &&
                !showSeriesStatuses &&
                cardMenuTarget == null,
            isAuthenticated = services.isAuthenticated,
        )

        Box(Modifier.fillMaxSize()) {
            BackHandler(
                enabled = (controlsFocused || isContentRailFocused || reload != null) &&
                    canReturnToMenu,
                onBack = ::backToMenu,
            )

            val panel = if (autoHide) {
                var menuHasFocus by remember { mutableStateOf(false) }
                val open = menuHasFocus && canReturnToMenu &&
                    (request == null || request is HomeFocusRequest.Direct)
                val reveal = animateFloatAsState(
                    targetValue = if (open) 1f else 0f,
                    animationSpec = tween(200),
                    label = "homeMenuSlide",
                )
                val dismiss = if (open) {
                    Modifier.pointerInput(contentFocusTarget) {
                        detectTapGestures { backToContent() }
                    }
                } else {
                    Modifier
                }
                Box(
                    Modifier.matchParentSize()
                        .zIndex(1f)
                        .drawBehind {
                            if (reveal.value > 0f) drawRect(Color.Black, alpha = 0.35f * reveal.value)
                        }
                        .then(dismiss),
                )
                // Оставляем кнопки в дереве фокуса для перехода с первой карточки.
                Modifier
                    .zIndex(2f)
                    .onFocusChanged { menuHasFocus = it.hasFocus }
                    .focusGroup()
                    .graphicsLayer { translationX = (reveal.value - 1f) * size.width }
                    .background(LocalLostFilmColors.current.backgroundSurface)
                    .padding(end = startInset)
            } else {
                Modifier
            }

            HomeHeader(
                onContinue = if (!hasProgress) {
                    null
                } else {
                    {
                        continueSelected = true
                        isHomeMenuFocused = true
                        focusRequest = HomeFocusRequest.Direct(if (continuing) filterTarget else continueRequester)
                    }
                },
                continueRequester = continueRequester,
                selectedMode = if (pendingModeIndex == null) {
                    mode
                } else {
                    pendingModeIndex?.let(modeSwitchOrder::getOrNull)
                },
                availableModes = visibleModes,
                isAuthenticated = services.isAuthenticated,
                onModeActivated = { mode ->
                    pendingModeIndex = null
                    continueSelected = false
                    isHomeMenuFocused = true
                    if (mode in visibleModes) actions.onModeSelected(mode)
                    focusRequest = HomeFocusRequest.Direct(modeFocusRequesters.getValue(mode))
                },
                onHeaderInteraction = {
                    // Подавление действует только в пределах текущего восстановления.
                    if (focusRequest !is HomeFocusRequest.Reload && !isSwitchingModeFromRail) {
                        if (initialMenuFocusIgnored && focusRequest is HomeFocusRequest.Content) {
                            focusRequest = null
                        }
                        initialMenuFocusIgnored = true
                        isHomeMenuFocused = true
                    }
                },
                onBackToContent = ::backToContent,
                onSearchClick = actions.onSearchClick,
                onScheduleClick = actions.onScheduleClick,
                onAccountClick = if (services.isAuthenticated) {
                    actions.onHistoryClick
                } else {
                    actions.onAuthClick
                },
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
                accountFocusRequester = accountRequester,
                updateFocusRequester = updateRequester,
                settingsFocusRequester = settingsRequester,
                menuLabelsFocusRequester = menuLabelsRequester,
                downTarget = if (continuing && entries.isEmpty()) {
                    filterTarget
                } else if (continuing && !isContentRailFocused) {
                    focusedItemKey?.let { cardFocusRequesters[it] }
                        ?: contentFocusTarget
                } else {
                    contentFocusTarget
                },
                showLabels = state.isHomeMenuLabelsEnabled,
                onHomeMenuLabelsVisibilitySelected = actions.onHomeMenuLabelsVisibilitySelected,
                isVisualFocusEnabled = !isSwitchingModeFromRail && !isContentRailFocused,
                modeSegmentsFocusable = !(loading && reload != null),
                modifier = panel
                    .padding(start = startInset, top = 22.dp, bottom = 14.dp)
                    .width(menuWidth)
                    .fillMaxHeight(),
            )

            HomeContentColumn(
                episodeCount = { url -> episodeCounts[positions[url]?.group] ?: 0 },
                continueControls = {
                    ContinueControls(
                        filter, allEpisodes, entries.isEmpty(), colorFocusRequesters,
                        onFocus = { controlsFocused = it },
                        onSelect = ::selectContinue,
                    )
                },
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
                colorFocusRequesters = colorFocusRequesters,
                statusFocusRequester = statusFocusRequester,
                onEmptyOptions = { cardMenuTarget = CardMenuOrigin(null) },
                filteredPagingError = filteredPagingError,
                selection = selection,
                activeRailId = activeRailId,
                focusedItemKey = focusedKey,
                cardFocusRequesters = cardFocusRequesters,
                contentEntryRequester = contentEntryRequester,
                listState = listState,
                isFilterFocusPending = reload != null,
                headerPrimaryRequester = headerPrimaryRequester,
                filterFocusRequester = filterFocusRequester,
                retryActionRequester = retryActionRequester,
                onRetryContent = {
                    beginReload { it.modeData(it.selectedMode).contentState != activeModeState }
                    actions.onRetry()
                },
                loginActionRequester = loginActionRequester,
                onSelectReleaseFilter = { filter -> selectReleaseFilter(filter) },
                onToggleFavoriteEpisodes = ::toggleFavoriteEpisodes,
                onSelectCatalogSort = { sort -> selectCatalogSort(sort) },
                onOpenSeriesStatuses = { openSeriesStatuses() },
                onSwitchFavoritesView = { selectFavoritesView(!isFavoriteSeries) },
                onItemFocused = { detailsUrl, index ->
                    isHomeMenuFocused = false
                    railAnchor = RailAnchor(detailsUrl, index)
                    focusedItemKey = detailsUrl
                    if (continuing) {
                        val entry = entries[index]
                        continueKey = entry.key
                        continueGroup = entry.group
                    } else {
                        actions.onCardFocused(detailsUrl, index)
                    }
                },
                onItemLongClick = { item -> cardMenuTarget = CardMenuOrigin(item) },
                onRailFocusChanged = { isFocused ->
                    isContentRailFocused = isFocused
                    if (isFocused) {
                        if (activeModeState == HomeModeContentState.Empty) {
                            railAnchor = RailAnchor(url = null, index = 0)
                        }
                        isHomeMenuFocused = false
                    }
                },
                // При одном доступном режиме вертикальная навигация не должна
                // перехватываться рейлом: null-колбэки оставляют Up/Down стандартной
                // системе фокуса Compose (иначе фокус «запирается» на карточке).
                onMoveToPreviousMode = if (modeSwitchOrder.size >= 2) {
                    { switchModeFromRail(offset = -1) }
                } else {
                    null
                },
                onMoveToNextMode = if (modeSwitchOrder.size >= 2) {
                    { switchModeFromRail(offset = 1) }
                } else {
                    null
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = contentStart, top = 30.dp, end = endInset, bottom = 14.dp),
            )
        }
        if (undoKey != null) {
            BackHandler(onBack = ::undoRemoval)
            RemovalNotice(Modifier.align(Alignment.BottomCenter))
        } else if ((isContentRailFocused || isHomeMenuFocused) && canReturnToMenu) {
            HomeHintLine(
                hints = hints,
                continuing = continuing,
                mode = state.selectedMode,
                seriesView = isFavoriteSeries,
                canSwitch = modeSwitchOrder.size > 1,
                inMenu = !isContentRailFocused,
                hasCards = activeModeState is HomeModeContentState.Content,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        start = contentStart,
                        end = endInset,
                        bottom = 9.dp,
                    ),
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
                        beginReload { it.modeData(HomeFeedMode.Series).seriesStatus == status }
                        showSeriesStatuses = false
                        actions.onSeriesStatusSelected(status)
                    }
                },
            )
        }
        val menuTarget = cardMenuTarget
        if (menuTarget != null) {
            BackHandler { closeCardMenu() }
            HomeCardMenu(
                title = menuTarget.poster?.titleRu ?: stringResource(R.string.home_list_options),
                openedByLongPress = menuTarget.poster != null,
                items = buildList {
                    if (continuing && menuTarget.poster != null) {
                        addContinueMenuItems(
                            filter = filter,
                            allEpisodes = allEpisodes,
                            onRemove = {
                                closeCardMenu()
                                val item = menuTarget.poster
                                if (progressActions != null && positions[item.detailsUrl] != null) {
                                    removedCard = item
                                    progressActions.remove(item.id)
                                }
                            },
                            onSelect = { key ->
                                closeCardMenu()
                                selectContinue(key)
                            },
                        )
                    }
                    if (isCatalog || isFavoriteSeries) {
                        add(
                            HomeCardMenuItem(
                                label = stringResource(R.string.home_card_menu_sort),
                                isHeader = true,
                            ),
                        )
                        sortOptions.forEach { option ->
                            add(
                                HomeCardMenuItem(
                                    label = stringResource(option.labelRes),
                                    isSelected = option.sort == activeModeData.catalogSort,
                                    onClick = {
                                        val same = option.sort == activeModeData.catalogSort
                                        closeCardMenu(restoreFocus = same)
                                        selectCatalogSort(option.sort, fromCardMenu = true)
                                    },
                                ),
                            )
                        }
                    }
                    if (isSeriesCatalog) {
                        add(
                            HomeCardMenuItem(
                                label = stringResource(R.string.home_card_menu_status),
                                isHeader = true,
                            ),
                        )
                        SeriesStatus.entries.forEach { status ->
                            add(
                                HomeCardMenuItem(
                                    label = stringResource(status.labelRes),
                                    isSelected = status == seriesStatus,
                                    onClick = {
                                        closeCardMenu(restoreFocus = status == seriesStatus)
                                        if (status != seriesStatus) {
                                            beginReload {
                                                val data = it.modeData(HomeFeedMode.Series)
                                                data.seriesStatus == status
                                            }
                                            actions.onSeriesStatusSelected(status)
                                        }
                                    },
                                ),
                            )
                        }
                    }
                    if (hasReleaseWatchFilter) {
                        add(
                            HomeCardMenuItem(
                                label = stringResource(R.string.home_card_menu_filter),
                                isHeader = true,
                            ),
                        )
                        releaseFilterOptions.forEach { option ->
                            add(
                                HomeCardMenuItem(
                                    label = stringResource(option.labelRes),
                                    isSelected = option.filter == releaseWatchFilter,
                                    onClick = {
                                        closeCardMenu(
                                            restoreFocus = option.filter == releaseWatchFilter,
                                        )
                                        selectReleaseFilter(option.filter)
                                    },
                                ),
                            )
                        }
                        if (isFavorites) {
                            add(
                                HomeCardMenuItem(
                                    label = stringResource(R.string.home_favorites_latest_only),
                                    isSelected = state.latestFavoriteEpisodesOnly,
                                    shortcut = RemoteColorKey.Blue,
                                    onClick = {
                                        closeCardMenu(restoreFocus = false)
                                        toggleFavoriteEpisodes()
                                    },
                                ),
                            )
                        }
                    }
                    if (isFavorites) {
                        add(
                            HomeCardMenuItem(
                                label = stringResource(R.string.home_card_menu_view),
                                isHeader = true,
                            ),
                        )
                        add(
                            HomeCardMenuItem(
                                label = stringResource(R.string.settings_favorites_by_series),
                                isSelected = isFavoriteSeries,
                                onClick = {
                                    closeCardMenu(restoreFocus = isFavoriteSeries)
                                    selectFavoritesView(showSeries = true)
                                },
                            ),
                        )
                        add(
                            HomeCardMenuItem(
                                label = stringResource(R.string.settings_favorites_by_episodes),
                                isSelected = !isFavoriteSeries,
                                onClick = {
                                    closeCardMenu(restoreFocus = !isFavoriteSeries)
                                    selectFavoritesView(showSeries = false)
                                },
                            ),
                        )
                    }
                },
            )
        }
    }
}

private data class RailAnchor(val url: String?, val index: Int)

private data class CardMenuOrigin(val poster: ReleaseSummary?)

// Читаем выбор только в превью и карточках, чтобы не перестраивать меню при каждом шаге.
internal class HomeSelection(
    items: List<ReleaseSummary>,
    focusedKey: State<String?>,
    fallback: ReleaseSummary?,
    indices: Map<String, Int> = items.indices.associateBy { items[it].detailsUrl },
) {
    val item by derivedStateOf {
        indices[focusedKey.value]?.let(items::getOrNull) ?: fallback ?: items.firstOrNull()
    }
    private var loaded by mutableStateOf<Pair<String, HomeReleasePreview>?>(null)
    val currentPreview: HomeReleasePreview?
        get() = loaded?.takeIf { it.first == item?.detailsUrl }?.second
    val preview: HomeReleasePreview
        get() = currentPreview ?: HomeReleasePreview()

    fun update(url: String, preview: HomeReleasePreview) {
        if (item?.detailsUrl == url) loaded = url to preview
    }
}

@Composable
internal fun HomeSelectionBackdrop(
    expandedMenu: Boolean,
    selection: HomeSelection,
    actions: HomeActions,
    prefetchSeries: Boolean,
    isAuthenticated: Boolean,
) {
    val url = selection.item?.detailsUrl
    if (prefetchSeries && url != null) {
        LifecycleResumeEffect(url, selection, isAuthenticated) {
            actions.onSeriesFocus(url)
            onPauseOrDispose { actions.onSeriesFocus(null) }
        }
    }
    LaunchedEffect(url, selection) {
        if (url != null) {
            delay(300)
            selection.update(url, actions.loadReleasePreview(url))
        }
    }
    val preview = selection.currentPreview
    HomeBackdrop(
        selectionKey = url,
        awaitingPreview = url != null && preview == null,
        backdropPath = preview?.backdropUrl ?: selection.item?.backdropUrl,
        expandedMenu = expandedMenu,
    )
}
