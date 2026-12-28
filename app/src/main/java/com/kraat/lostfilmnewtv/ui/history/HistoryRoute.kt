package com.kraat.lostfilmnewtv.ui.history

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.WatchHistoryFilter
import com.kraat.lostfilmnewtv.ui.components.RemoteColorKey
import com.kraat.lostfilmnewtv.ui.components.TvColorKeyLabel
import com.kraat.lostfilmnewtv.ui.components.TvLoadError
import com.kraat.lostfilmnewtv.ui.components.TvStateMessage
import com.kraat.lostfilmnewtv.ui.components.TvStatePanel
import com.kraat.lostfilmnewtv.ui.home.LostFilmWordmark
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.theme.BackgroundPrimary
import com.kraat.lostfilmnewtv.ui.theme.CompactScreenPadding
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGold
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGoldFocus
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

private data class HistoryFilterOption(
    val filter: WatchHistoryFilter,
    val key: RemoteColorKey,
    @androidx.annotation.StringRes val labelRes: Int,
)

private val HistoryFilterOptions = listOf(
    HistoryFilterOption(WatchHistoryFilter.All, RemoteColorKey.Red, R.string.history_filter_all),
    HistoryFilterOption(
        WatchHistoryFilter.Favorites,
        RemoteColorKey.Green,
        R.string.history_filter_favorites,
    ),
    HistoryFilterOption(
        WatchHistoryFilter.Ongoing,
        RemoteColorKey.Yellow,
        R.string.history_filter_ongoing,
    ),
    HistoryFilterOption(
        WatchHistoryFilter.Completed,
        RemoteColorKey.Blue,
        R.string.history_filter_completed,
    ),
)

@Suppress("CyclomaticComplexMethod")
@Composable
internal fun HistoryRoute(
    isAuthenticated: Boolean,
    onSignIn: () -> Unit,
    onOpenSeries: (String) -> Unit,
    viewModel: HistoryViewModel? = null,
) {
    val routeViewModel: HistoryViewModel = viewModel ?: hiltViewModel()
    val loadedState by routeViewModel.uiState.collectAsStateWithLifecycle()
    val selectedFilter by routeViewModel.selectedFilter.collectAsStateWithLifecycle()
    val state = if (isAuthenticated) loadedState else HistoryState.SignIn
    val focusRequester = remember { FocusRequester() }
    val optionRequesters = remember { List(HistoryFilterOptions.size) { FocusRequester() } }
    val selectedIndex = HistoryFilterOptions.indexOfFirst { it.filter == selectedFilter }
    val filtersRequester = optionRequesters[selectedIndex]
    val focusFilters =
        state == HistoryState.Loading || state is HistoryState.Loaded && state.entries.isEmpty()
    val listState = rememberLazyListState()
    var lastOpenedSeries by rememberSaveable { mutableStateOf<String?>(null) }
    var focusedIndex by remember { mutableStateOf(0) }
    var focusedSeriesUrl by remember { mutableStateOf<String?>(null) }

    fun selectFilter(filter: WatchHistoryFilter) {
        if (filter == selectedFilter) return
        lastOpenedSeries = null
        focusedSeriesUrl = null
        routeViewModel.selectFilter(filter)
    }

    LaunchedEffect(isAuthenticated) { routeViewModel.setAuthenticated(isAuthenticated) }

    LaunchedEffect(state, selectedFilter) {
        if (state == HistoryState.SignIn || state == HistoryState.Error) {
            focusedSeriesUrl = null
            if (state == HistoryState.SignIn) requestFocusWhenReady(focusRequester)
        } else if (focusFilters) {
            requestFocusWhenReady(filtersRequester)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (!isAuthenticated) return@onPreviewKeyEvent false
                val keyEvent = event.nativeKeyEvent
                val option = HistoryFilterOptions.firstOrNull { it.key.keyCode == keyEvent.keyCode }
                    ?: return@onPreviewKeyEvent false
                if (keyEvent.action == KeyEvent.ACTION_DOWN && keyEvent.repeatCount == 0) {
                    selectFilter(option.filter)
                }
                true
            }
            .background(BackgroundPrimary)
            .padding(CompactScreenPadding),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) { LostFilmWordmark() }
            if (isAuthenticated) {
                HistoryFilterOptions.forEachIndexed { index, option ->
                    TvColorKeyLabel(
                        stringResource(option.labelRes),
                        option.key,
                        selectedFilter == option.filter,
                        modifier = Modifier
                            .focusRequester(optionRequesters[index])
                            .semantics { selected = selectedFilter == option.filter },
                        isFocusable = true,
                        underlineSelection = true,
                        onFocusChanged = { focused ->
                            if (focused) {
                                val loadedEntries = (state as? HistoryState.Loaded)?.entries
                                focusedSeriesUrl = focusedSeriesUrl?.takeIf { url ->
                                    loadedEntries != null &&
                                        loadedEntries.none { it.seriesUrl == url }
                                }
                            }
                        },
                    ) {
                        selectFilter(option.filter)
                    }
                }
            }
        }
        Text(
            stringResource(R.string.details_history_title),
            color = TextPrimary,
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
        )
        when (state) {
            HistoryState.SignIn -> HistoryStatePanel(
                stringResource(R.string.history_sign_in_to_see),
            ) {
                HistoryAction(
                    stringResource(R.string.action_sign_in),
                    onSignIn,
                    Modifier.focusRequester(focusRequester),
                )
            }
            HistoryState.Loading -> HistoryLoadingSkeleton()
            HistoryState.Error -> TvLoadError(
                message = stringResource(R.string.history_load_failed),
                onRetry = routeViewModel::load,
                modifier = Modifier.fillMaxWidth().weight(1f),
                requester = focusRequester,
            )
            is HistoryState.Loaded -> {
                val entries = state.entries
                if (entries.isEmpty()) {
                    HistoryStatePanel(stringResource(R.string.history_empty))
                } else {
                    LaunchedEffect(selectedFilter) {
                        val index = entries.indexOfFirst {
                            it.seriesUrl == lastOpenedSeries
                        }.coerceAtLeast(0)
                        if (listState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                            listState.scrollToItem(index)
                        }
                        requestFocusWhenReady(focusRequester)
                    }
                    val focusedEntry = entries.firstOrNull { it.seriesUrl == focusedSeriesUrl }
                    val missing = focusedSeriesUrl != null && focusedEntry == null
                    val fallbackIndex = (focusedIndex - 1).coerceIn(0, entries.lastIndex)
                    val preview = focusedEntry ?: if (missing) {
                        entries[fallbackIndex]
                    } else {
                        entries.firstOrNull { it.seriesUrl == lastOpenedSeries } ?: entries.first()
                    }
                    LaunchedEffect(entries) {
                        if (missing) {
                            val visible = listState.layoutInfo.visibleItemsInfo
                            if (visible.none { it.index == fallbackIndex }) {
                                listState.scrollToItem(fallbackIndex)
                            }
                            requestFocusWhenReady(focusRequester)
                        }
                    }
                    HistoryContent(
                        entries = entries,
                        preview = preview,
                        listState = listState,
                        focusRequester = focusRequester,
                        filtersRequester = filtersRequester,
                        onFocused = { index ->
                            // При удалении строки Compose может сначала выбрать первую видимую.
                            if (!missing || index == fallbackIndex) {
                                focusedSeriesUrl = entries[index].seriesUrl
                                focusedIndex = index
                            }
                        },
                        onOpen = { url ->
                            lastOpenedSeries = url
                            onOpenSeries(url)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.HistoryStatePanel(
    message: String,
    action: (@Composable () -> Unit)? = null,
) {
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
        TvStatePanel(horizontalAlignment = Alignment.CenterHorizontally) {
            TvStateMessage(message, DetailsTextSecondary)
            action?.invoke()
        }
    }
}

@Composable
private fun HistoryAction(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        modifier = modifier,
        colors = ButtonDefaults.colors(
            containerColor = DetailsAccentGold,
            focusedContainerColor = DetailsAccentGoldFocus,
        ),
    ) {
        Text(label, color = LocalLostFilmColors.current.onAccent)
    }
}
