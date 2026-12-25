package com.kraat.lostfilmnewtv.ui.schedule

import android.view.KeyEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ScheduleDay
import com.kraat.lostfilmnewtv.data.model.ScheduleItem
import com.kraat.lostfilmnewtv.ui.components.PosterImage
import com.kraat.lostfilmnewtv.ui.components.RemoteColorKey
import com.kraat.lostfilmnewtv.ui.components.ShimmerSkeletonBox
import com.kraat.lostfilmnewtv.ui.components.TvColorKeyLabel
import com.kraat.lostfilmnewtv.ui.components.TvErrorPanel
import com.kraat.lostfilmnewtv.ui.components.TvListState
import com.kraat.lostfilmnewtv.ui.components.TvLoadError
import com.kraat.lostfilmnewtv.ui.components.TvStateMessage
import com.kraat.lostfilmnewtv.ui.components.rememberShimmerSkeletonBrush
import com.kraat.lostfilmnewtv.ui.components.resolveArtworkForDisplay
import com.kraat.lostfilmnewtv.ui.home.LostFilmWordmark
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.theme.BackgroundPrimary
import com.kraat.lostfilmnewtv.ui.theme.CompactScreenPadding
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGold
import com.kraat.lostfilmnewtv.ui.theme.DetailsSurfaceReadable
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.HomePanelBorder
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmFocus
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.PanelBorderWidth
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val fullDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
private val ScheduleRowShape = LostFilmShapes.Small
private val ScheduleRowHeight = 74.dp
private val ScheduleArtworkSize = 54.dp
private val ScheduleColumnSpacing = 22.dp

private data class ScheduleSelectionKey(
    val date: LocalDate,
    val targetUrl: String,
    val index: Int,
) : java.io.Serializable

private data class ScheduleSelection(
    val item: ScheduleItem,
    val date: LocalDate,
    val key: ScheduleSelectionKey,
)

private enum class ScheduleFocusRequest {
    Startup,
    ModeSwitch,
    Retry,
    None,
}

@Composable
fun ScheduleScreen(
    state: ScheduleUiState,
    onRetry: () -> Unit,
    onOpenItem: (ScheduleItem) -> Unit,
    onModeSelected: (Boolean) -> Unit = {},
    loadPreview: suspend (ScheduleItem) -> SchedulePreview? = { null },
) {
    val itemRequester = remember { FocusRequester() }
    val retryRequester = remember { FocusRequester() }
    val modeRequester = remember { FocusRequester() }
    val alternateModeRequester = remember { FocusRequester() }
    val days = state.schedule?.days.orEmpty()
    val hasScheduleItems = days.any { it.items.isNotEmpty() }
    val allModeRequester = if (state.favoritesOnly) alternateModeRequester else modeRequester
    val favoritesModeRequester = if (state.favoritesOnly) modeRequester else alternateModeRequester

    var focusRequest by remember { mutableStateOf(ScheduleFocusRequest.Startup) }

    fun selectMode(favoritesOnly: Boolean) {
        if (favoritesOnly == state.favoritesOnly) return
        focusRequest = ScheduleFocusRequest.ModeSwitch
        onModeSelected(favoritesOnly)
    }

    LaunchedEffect(
        focusRequest,
        state.favoritesOnly,
        hasScheduleItems,
        state.errorMessage,
        state.isLoading,
    ) {
        if (focusRequest == ScheduleFocusRequest.None) return@LaunchedEffect
        val target = when (focusRequest) {
            ScheduleFocusRequest.ModeSwitch -> modeRequester
            ScheduleFocusRequest.Startup,
            ScheduleFocusRequest.Retry,
            -> when {
                hasScheduleItems -> itemRequester
                state.errorMessage != null -> retryRequester
                else -> modeRequester
            }
            ScheduleFocusRequest.None -> return@LaunchedEffect
        }
        if (!requestFocusWhenReady(target)) return@LaunchedEffect
        val requestCompleted = when (focusRequest) {
            ScheduleFocusRequest.ModeSwitch -> true
            ScheduleFocusRequest.Startup,
            ScheduleFocusRequest.Retry,
            -> hasScheduleItems || state.errorMessage != null || !state.isLoading
            ScheduleFocusRequest.None -> false
        }
        if (requestCompleted) {
            focusRequest = ScheduleFocusRequest.None
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                val keyEvent = event.nativeKeyEvent
                val favoritesOnly = when (keyEvent.keyCode) {
                    RemoteColorKey.Red.keyCode -> false
                    RemoteColorKey.Green.keyCode -> true
                    else -> return@onPreviewKeyEvent false
                }
                if (keyEvent.action == KeyEvent.ACTION_DOWN && keyEvent.repeatCount == 0) {
                    selectMode(favoritesOnly)
                }
                true
            }
            .background(BackgroundPrimary),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(CompactScreenPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) { LostFilmWordmark() }
                TvColorKeyLabel(
                    stringResource(R.string.schedule_filter_all),
                    RemoteColorKey.Red,
                    selected = !state.favoritesOnly,
                    modifier = Modifier.focusRequester(allModeRequester)
                        .semantics { selected = !state.favoritesOnly },
                    isFocusable = true,
                    underlineSelection = true,
                ) {
                    selectMode(false)
                }
                TvColorKeyLabel(
                    stringResource(R.string.schedule_filter_favorites),
                    RemoteColorKey.Green,
                    selected = state.favoritesOnly,
                    modifier = Modifier.focusRequester(favoritesModeRequester)
                        .semantics { selected = state.favoritesOnly },
                    isFocusable = true,
                    underlineSelection = true,
                ) {
                    selectMode(true)
                }
            }

            Text(
                text = stringResource(R.string.schedule_title),
                color = TextPrimary,
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
            )

            when {
                state.isLoading && state.schedule == null -> {
                    ScheduleLoadingSkeleton()
                }

                state.errorMessage != null && !hasScheduleItems -> {
                    TvLoadError(
                        message = state.errorMessage,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        requester = retryRequester,
                        buttonModifier = Modifier.testTag("schedule-retry"),
                        onRetry = {
                            focusRequest = ScheduleFocusRequest.Retry
                            onRetry()
                        },
                    )
                }

                !hasScheduleItems -> {
                    TvListState {
                        TvStateMessage(
                            text = if (state.favoritesOnly) {
                                stringResource(R.string.schedule_empty_favorites)
                            } else {
                                stringResource(R.string.schedule_empty_all)
                            },
                        )
                    }
                }

                else -> {
                    val todayDate = days.firstOrNull { it.isToday }?.date ?: LocalDate.now()
                    val initialDayIndex =
                        days.indexOfFirst { it.date >= todayDate && it.items.isNotEmpty() }
                            .takeIf { it >= 0 }
                            ?: days.indexOfFirst { it.items.isNotEmpty() }
                    val listState =
                        rememberLazyListState(initialFirstVisibleItemIndex = initialDayIndex)
                    if (state.isLoading) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                color = DetailsAccentGold,
                                strokeWidth = 2.dp,
                            )
                            Text(
                                text = stringResource(R.string.schedule_updating),
                                color = DetailsTextSecondary,
                                fontSize = 14.sp,
                            )
                        }
                    }
                    state.errorMessage?.let { message ->
                        TvErrorPanel(
                            message,
                            onRetry = onRetry,
                        )
                    }
                    val initialDay = days[initialDayIndex]
                    val initialKey = ScheduleSelectionKey(
                        date = initialDay.date,
                        targetUrl = initialDay.items.first().targetUrl,
                        index = 0,
                    )
                    var selectedItemKey by rememberSaveable(state.favoritesOnly) {
                        mutableStateOf(initialKey)
                    }
                    val selection = remember(days, selectedItemKey) {
                        days.asSequence()
                            .flatMap { day ->
                                day.items.asSequence().mapIndexed { index, item ->
                                    ScheduleSelection(
                                        item = item,
                                        date = day.date,
                                        key = ScheduleSelectionKey(
                                            date = day.date,
                                            targetUrl = item.targetUrl,
                                            index = index,
                                        ),
                                    )
                                }
                            }
                            .firstOrNull { it.key == selectedItemKey }
                            ?: ScheduleSelection(
                                item = initialDay.items.first(),
                                date = initialDay.date,
                                key = initialKey,
                            )
                    }
                    val focusKey = if (focusRequest == ScheduleFocusRequest.Startup) {
                        selection.key
                    } else {
                        initialKey
                    }
                    LaunchedEffect(focusRequest, focusKey) {
                        if (focusRequest == ScheduleFocusRequest.Startup) {
                            withFrameNanos { }
                            val index = days.indexOfFirst { it.date == focusKey.date }
                            if (listState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                                listState.scrollToItem(index)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(ScheduleColumnSpacing),
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.weight(0.54f).fillMaxHeight(),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(days, key = { day ->
                                day.date.toString()
                            }) { day ->
                                ScheduleDaySection(
                                    day = day,
                                    todayDate = todayDate,
                                    focusIndex = focusKey.index,
                                    itemRequester = if (day.date == focusKey.date) {
                                        itemRequester
                                    } else {
                                        null
                                    },
                                    onItemFocused = { key ->
                                        selectedItemKey = key
                                    },
                                    onOpenItem = onOpenItem,
                                )
                            }
                        }
                        key(selection.item.targetUrl) {
                            val preview by produceState<SchedulePreview?>(null) {
                                value = loadPreview(selection.item)
                            }
                            ScheduleReleasePreview(selection, preview, Modifier.weight(0.46f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.ScheduleLoadingSkeleton() {
    val brush = rememberShimmerSkeletonBrush(
        label = "schedule-loading",
        baseColor = DetailsSurfaceReadable,
        endOffset = 1_360f,
        verticalOffset = 180f,
    )
    Row(
        modifier = Modifier.fillMaxWidth().weight(1f).testTag("schedule-loading"),
        horizontalArrangement = Arrangement.spacedBy(ScheduleColumnSpacing),
    ) {
        LazyColumn(
            modifier = Modifier.weight(0.54f).fillMaxHeight(),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(4) { index ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ShimmerSkeletonBox(
                            brush,
                            Modifier.width(108.dp).height(24.dp),
                            LostFilmShapes.Small,
                        )
                        ShimmerSkeletonBox(
                            brush,
                            Modifier.width(80.dp).height(15.dp),
                            LostFilmShapes.Small,
                        )
                    }
                    repeat(if (index == 0) 4 else 2) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(ScheduleRowHeight)
                                .clip(ScheduleRowShape)
                                .background(DetailsSurfaceReadable)
                                .border(PanelBorderWidth, HomePanelBorder, ScheduleRowShape)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ShimmerSkeletonBox(
                                brush,
                                Modifier.width(ScheduleArtworkSize).height(ScheduleArtworkSize),
                                LostFilmShapes.Small,
                                baseColor = LocalLostFilmColors.current.scheduleSurface,
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                ShimmerSkeletonBox(
                                    brush,
                                    Modifier.width(270.dp).height(22.dp),
                                    LostFilmShapes.Small,
                                )
                                ShimmerSkeletonBox(
                                    brush,
                                    Modifier.width(185.dp).height(16.dp),
                                    LostFilmShapes.Small,
                                )
                            }
                        }
                    }
                }
            }
        }
        Column(
            modifier = Modifier
                .weight(0.46f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ShimmerSkeletonBox(
                brush,
                Modifier.fillMaxWidth().weight(1f),
                LostFilmShapes.Small,
            )
            ShimmerSkeletonBox(
                brush,
                Modifier.fillMaxWidth(0.85f).height(30.dp),
                LostFilmShapes.Small,
            )
            ShimmerSkeletonBox(
                brush,
                Modifier.fillMaxWidth(0.65f).height(18.dp),
                LostFilmShapes.Small,
            )
            ShimmerSkeletonBox(brush, Modifier.width(110.dp).height(16.dp), LostFilmShapes.Small)
        }
    }
}

@Composable
private fun ScheduleDaySection(
    day: ScheduleDay,
    todayDate: LocalDate,
    focusIndex: Int,
    itemRequester: FocusRequester?,
    onItemFocused: (ScheduleSelectionKey) -> Unit,
    onOpenItem: (ScheduleItem) -> Unit,
) {
    val groupDate = day.date.format(fullDateFormatter)
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = day.relativeDayLabel(todayDate) ?: day.label,
                color = TextPrimary,
                style = LocalTextStyle.current.merge(LostFilmTypography.ListTitle),
            )
            Text(
                text = groupDate,
                color = DetailsTextSecondary,
                fontSize = 13.sp,
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            day.items.forEachIndexed { index, item ->
                ScheduleItemRow(
                    item = item,
                    groupDate = groupDate,
                    onClick = { onOpenItem(item) },
                    onFocused = {
                        onItemFocused(ScheduleSelectionKey(day.date, item.targetUrl, index))
                    },
                    modifier = if (index == focusIndex && itemRequester != null) {
                        Modifier.focusRequester(itemRequester)
                    } else {
                        Modifier
                    },
                )
            }
        }
    }
}

@Composable
private fun ScheduleDay.relativeDayLabel(todayDate: LocalDate): String? = when (date) {
    todayDate -> stringResource(R.string.schedule_today).takeUnless { hasPeriodLabel }
    todayDate.plusDays(1) -> stringResource(R.string.schedule_tomorrow).takeUnless {
        hasPeriodLabel
    }
    else -> null
}

private fun ScheduleItem.episodeSummary(): String = listOfNotNull(
    episodeLabel?.replace('х', '×')?.takeIf { it.isNotBlank() },
    episodeTitle?.takeUnless { it.isBlank() || it == title },
).joinToString(" · ")

@Composable
private fun ScheduleItemRow(
    item: ScheduleItem,
    groupDate: String,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) LostFilmFocus.ROW_SCALE else 1f,
        animationSpec = LostFilmFocus.Bouncy,
        label = "scheduleItemScale",
    )
    val subtitle = item.episodeSummary().ifBlank {
        stringResource(
            if (item.kind == ReleaseKind.MOVIE) {
                R.string.schedule_kind_movie
            } else {
                R.string.schedule_kind_series
            },
        )
    }
    val releaseDate = item.releaseDateLabel?.takeIf { it.isNotBlank() && !it.contains(groupDate) }
    val relativeDate = item.relativeDateLabel?.takeIf { it.isNotBlank() }

    val focusedText = LocalLostFilmColors.current.onAccent
    val secondary = if (isFocused) focusedText else DetailsTextSecondary
    Button(
        onClick = onClick,
        shape = ScheduleRowShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isFocused) DetailsAccentGold else Color.Transparent,
        ),
        contentPadding = PaddingValues(0.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(ScheduleRowHeight)
            .focusProperties { canFocus = true }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged {
                if (it.isFocused && !isFocused) onFocused()
                isFocused = it.isFocused
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 10.dp, end = 18.dp, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScheduleItemImage(
                item = item,
                modifier = Modifier.width(ScheduleArtworkSize).height(ScheduleArtworkSize),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = item.title,
                    color = if (isFocused) focusedText else TextPrimary,
                    style = LocalTextStyle.current.merge(LostFilmTypography.ListTitle),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    color = secondary,
                    style = LocalTextStyle.current.merge(LostFilmTypography.ListSubtitle),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (releaseDate != null || relativeDate != null) {
                Column(horizontalAlignment = Alignment.End) {
                    PreviewLine(releaseDate, 13, secondary)
                    PreviewLine(relativeDate, 12, if (isFocused) focusedText else DetailsAccentGold)
                }
            }
        }
    }
}

@Composable
private fun ScheduleReleasePreview(
    selection: ScheduleSelection,
    preview: SchedulePreview?,
    modifier: Modifier = Modifier,
) {
    val item = selection.item
    val date = item.releaseDateLabel?.takeIf { it.isNotBlank() }
        ?: selection.date.format(fullDateFormatter)
    Box(modifier.fillMaxHeight().background(BackgroundPrimary)) {
        resolveArtworkForDisplay(preview?.artwork)?.let { url ->
            PosterImage(
                model = rememberScheduleImageRequest(url),
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().fillMaxHeight(0.68f),
            )
        }
        Box(
            Modifier.fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to BackgroundPrimary,
                        0.1f to Color.Transparent,
                        0.38f to Color.Transparent,
                        0.65f to BackgroundPrimary,
                    ),
                )
                .background(
                    Brush.horizontalGradient(
                        0f to BackgroundPrimary,
                        0.13f to Color.Transparent,
                        0.9f to Color.Transparent,
                        1f to BackgroundPrimary,
                    ),
                ),
        )
        Column(
            modifier = Modifier.align(Alignment.BottomStart)
                .padding(start = 12.dp, end = 8.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            PreviewLine(item.title, 30, TextPrimary, FontWeight.Bold)
            PreviewLine(preview?.originalTitle?.takeUnless { it == item.title })
            PreviewLine(preview?.facts, 17, TextPrimary, FontWeight.SemiBold)
            PreviewLine(preview?.genres, 16)
            PreviewLine(item.episodeSummary(), 19, DetailsAccentGold, FontWeight.Bold)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                PreviewLine(date, 14, TextPrimary)
                item.relativeDateLabel?.takeIf { it.isNotBlank() }?.let {
                    Box(
                        Modifier
                            .background(DetailsAccentGold.copy(alpha = 0.13f), LostFilmShapes.Small)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    ) {
                        PreviewLine(it, 13, DetailsAccentGold, FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewLine(
    value: String?,
    size: Int = 14,
    color: Color = DetailsTextSecondary,
    weight: FontWeight = FontWeight.Normal,
) {
    if (value.isNullOrBlank()) return
    Text(
        text = value,
        color = color,
        fontSize = size.sp,
        lineHeight = (size + 3).sp,
        fontWeight = weight,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun ScheduleItemImage(item: ScheduleItem, modifier: Modifier = Modifier) {
    val posterUrl = resolveArtworkForDisplay(item.posterUrl)
    Box(
        modifier = modifier
            .clip(LostFilmShapes.Small)
            .background(
                Brush.horizontalGradient(
                    0f to LocalLostFilmColors.current.scheduleSurface,
                    1f to LocalLostFilmColors.current.scheduleSurfaceEnd,
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (posterUrl != null) {
            val request = rememberScheduleImageRequest(posterUrl)
            PosterImage(
                model = request,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = item.title,
                color = DetailsTextSecondary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 14.dp),
            )
        }
    }
}

@Composable
private fun rememberScheduleImageRequest(posterUrl: String): ImageRequest {
    val context = LocalContext.current
    return remember(context, posterUrl) {
        ImageRequest.Builder(context)
            .data(posterUrl)
            .crossfade(true)
            .build()
    }
}
