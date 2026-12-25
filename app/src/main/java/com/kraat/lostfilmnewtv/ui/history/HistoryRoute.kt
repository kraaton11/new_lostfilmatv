package com.kraat.lostfilmnewtv.ui.history

import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.WatchHistoryEntry
import com.kraat.lostfilmnewtv.data.model.WatchHistoryFilter
import com.kraat.lostfilmnewtv.ui.components.PosterImage
import com.kraat.lostfilmnewtv.ui.components.RemoteColorKey
import com.kraat.lostfilmnewtv.ui.components.TvColorKeyLabel
import com.kraat.lostfilmnewtv.ui.components.TvLoadError
import com.kraat.lostfilmnewtv.ui.components.TvStateMessage
import com.kraat.lostfilmnewtv.ui.components.TvStatePanel
import com.kraat.lostfilmnewtv.ui.components.resolveArtworkForDisplay
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.theme.BackgroundPrimary
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGold
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGoldFocus
import com.kraat.lostfilmnewtv.ui.theme.DetailsBackgroundMid
import com.kraat.lostfilmnewtv.ui.theme.DetailsBackgroundTop
import com.kraat.lostfilmnewtv.ui.theme.DetailsSurfaceReadable
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.FocusBorder
import com.kraat.lostfilmnewtv.ui.theme.HomePanelBorder
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmFocus
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.PanelBorderWidth
import com.kraat.lostfilmnewtv.ui.theme.ScreenPadding
import com.kraat.lostfilmnewtv.ui.theme.ScreenSectionSpacing
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

private val HistoryRowShape = LostFilmShapes.Small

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
    val filtersRequester = remember { FocusRequester() }
    val optionRequesters = remember { List(HistoryFilterOptions.size) { FocusRequester() } }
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

    LaunchedEffect(state) {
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
            .background(
                Brush.verticalGradient(
                    0f to DetailsBackgroundTop,
                    0.32f to DetailsBackgroundMid,
                    1f to BackgroundPrimary,
                ),
            )
            .padding(ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(ScreenSectionSpacing),
    ) {
        Text(
            stringResource(R.string.details_history_title),
            color = TextPrimary,
            style = LostFilmTypography.ScreenTitle,
        )
        if (isAuthenticated) {
            Row(
                modifier = Modifier,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HistoryFilterOptions.forEachIndexed { index, option ->
                    TvColorKeyLabel(
                        stringResource(option.labelRes),
                        option.key,
                        selectedFilter == option.filter,
                        modifier = Modifier.focusRequester(
                            if (selectedFilter == option.filter) {
                                filtersRequester
                            } else {
                                optionRequesters[index]
                            },
                        ),
                        isFocusable = true,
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
            HistoryState.Loading -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = DetailsAccentGold)
            }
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
                    val missing = focusedSeriesUrl != null &&
                        entries.none { it.seriesUrl == focusedSeriesUrl }
                    val fallbackIndex = (focusedIndex - 1).coerceIn(0, entries.lastIndex)
                    val focusUrl = when {
                        missing -> entries[fallbackIndex].seriesUrl
                        focusedSeriesUrl != null -> focusedSeriesUrl
                        else -> lastOpenedSeries?.takeIf { url ->
                            entries.any { it.seriesUrl == url }
                        } ?: entries.first().seriesUrl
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
                    LazyColumn(
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(
                            entries,
                            key = { _, entry -> entry.seriesUrl },
                        ) { index, entry ->
                            HistoryRow(
                                entry = entry,
                                modifier = if (entry.seriesUrl == focusUrl) {
                                    Modifier.focusRequester(focusRequester)
                                } else {
                                    Modifier
                                },
                                onFocused = {
                                    focusedSeriesUrl = entry.seriesUrl
                                    focusedIndex = index
                                },
                                onClick = {
                                    lastOpenedSeries = entry.seriesUrl
                                    onOpenSeries(entry.seriesUrl)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(
    entry: WatchHistoryEntry,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(74.dp)
            .onFocusChanged { if (it.isFocused) onFocused() },
        shape = ButtonDefaults.shape(shape = HistoryRowShape),
        colors = ButtonDefaults.colors(
            containerColor = DetailsSurfaceReadable,
            focusedContainerColor = lerp(
                DetailsSurfaceReadable,
                LocalLostFilmColors.current.highlight,
                0.08f,
            ),
            contentColor = TextPrimary,
            focusedContentColor = TextPrimary,
        ),
        scale = ButtonDefaults.scale(focusedScale = 1f),
        border = ButtonDefaults.border(
            border = Border(
                BorderStroke(PanelBorderWidth, HomePanelBorder),
                shape = HistoryRowShape,
            ),
            focusedBorder = Border(
                BorderStroke(LostFilmFocus.Width, FocusBorder),
                shape = HistoryRowShape,
            ),
        ),
        contentPadding = PaddingValues(start = 10.dp, end = 18.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PosterImage(
                model = resolveArtworkForDisplay(entry.posterUrl),
                contentDescription = null,
                modifier = Modifier.size(54.dp).clip(LostFilmShapes.Small),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    entry.titleRu,
                    color = TextPrimary,
                    style = LocalTextStyle.current.merge(LostFilmTypography.ListTitle),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.titleEn.isNotBlank() && entry.titleEn != entry.titleRu) {
                    Text(
                        entry.titleEn,
                        color = DetailsTextSecondary,
                        style = LocalTextStyle.current.merge(LostFilmTypography.ListSubtitle),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                stringResource(R.string.history_watched_of, entry.watchedCount, entry.totalCount),
                color = DetailsAccentGold,
                fontSize = 15.sp,
                maxLines = 1,
            )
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
