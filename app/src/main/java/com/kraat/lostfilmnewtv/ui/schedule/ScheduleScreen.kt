package com.kraat.lostfilmnewtv.ui.schedule

import android.view.KeyEvent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
import com.kraat.lostfilmnewtv.ui.components.TvStatePanel
import com.kraat.lostfilmnewtv.ui.components.rememberShimmerSkeletonBrush
import com.kraat.lostfilmnewtv.ui.components.resolveArtworkForDisplay
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.theme.BackgroundPrimary
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGold
import com.kraat.lostfilmnewtv.ui.theme.DetailsBackgroundMid
import com.kraat.lostfilmnewtv.ui.theme.DetailsBackgroundTop
import com.kraat.lostfilmnewtv.ui.theme.DetailsSurfaceReadable
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.FocusBorder
import com.kraat.lostfilmnewtv.ui.theme.HomePanelBorder
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.ScreenPadding
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val fullDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
private val ScheduleRowShape = LostFilmShapes.Small
private val ScheduleRowHeight = 74.dp
private val ScheduleArtworkSize = 54.dp
private val SchedulePreviewArtworkSize = 104.dp
private val ScheduleColumnSpacing = 22.dp
private val SchedulePreviewShape = LostFilmShapes.Large

private data class ScheduleSelectionKey(val date: LocalDate, val targetUrl: String, val index: Int)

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
    val firstItemRequester = remember { FocusRequester() }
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
                hasScheduleItems -> firstItemRequester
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
            .background(scheduleBackgroundBrush()),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.schedule_title),
                color = TextPrimary,
                style = LostFilmTypography.ScreenTitle,
            )

            Row(
                modifier = Modifier,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvColorKeyLabel(
                    stringResource(R.string.schedule_filter_all),
                    RemoteColorKey.Red,
                    selected = !state.favoritesOnly,
                    modifier = Modifier.focusRequester(allModeRequester),
                    isFocusable = true,
                ) {
                    selectMode(false)
                }
                TvColorKeyLabel(
                    stringResource(R.string.schedule_filter_favorites),
                    RemoteColorKey.Green,
                    selected = state.favoritesOnly,
                    modifier = Modifier.focusRequester(favoritesModeRequester),
                    isFocusable = true,
                ) {
                    selectMode(true)
                }
            }

            when {
                state.isLoading && state.schedule == null -> {
                    ScheduleLoadingSkeleton()
                }

                state.errorMessage != null && state.schedule == null -> {
                    ScheduleCenteredStatePanel {
                        Text(
                            text = state.errorMessage,
                            color = DetailsTextSecondary,
                            style = LostFilmTypography.StateMessage,
                        )
                        Button(
                            onClick = {
                                focusRequest = ScheduleFocusRequest.Retry
                                onRetry()
                            },
                            modifier = Modifier
                                .focusRequester(retryRequester)
                                .testTag("schedule-retry"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DetailsAccentGold,
                            ),
                        ) {
                            Text(
                                stringResource(R.string.action_retry),
                                color = LocalLostFilmColors.current.onAccent,
                            )
                        }
                    }
                }

                !hasScheduleItems -> {
                    ScheduleCenteredStatePanel {
                        Text(
                            text = if (state.favoritesOnly) {
                                stringResource(R.string.schedule_empty_favorites)
                            } else {
                                stringResource(R.string.schedule_empty_all)
                            },
                            color = TextPrimary,
                            style = LostFilmTypography.StateMessage,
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
                    val initialDay = days[initialDayIndex]
                    val initialKey = ScheduleSelectionKey(
                        date = initialDay.date,
                        targetUrl = initialDay.items.first().targetUrl,
                        index = 0,
                    )
                    var selectedItemKey by remember { mutableStateOf(initialKey) }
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
                    Row(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(ScheduleColumnSpacing),
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.weight(0.58f).fillMaxHeight(),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            itemsIndexed(days, key = { _, day ->
                                day.date.toString()
                            }) { index, day ->
                                ScheduleDaySection(
                                    day = day,
                                    todayDate = todayDate,
                                    firstItemRequester = if (index ==
                                        initialDayIndex
                                    ) {
                                        firstItemRequester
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
                            ScheduleReleasePreview(selection, preview, Modifier.weight(0.42f))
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
        highlightColor = LocalLostFilmColors.current.highlight,
        baseAlpha = 0.72f,
        highlightAlpha = 0.10f,
        startOffset = -560f,
        endOffset = 1_360f,
        shimmerWidth = 520f,
        verticalOffset = 180f,
        durationMillis = 1_350,
    )
    Row(
        modifier = Modifier.fillMaxWidth().weight(1f).testTag("schedule-loading"),
        horizontalArrangement = Arrangement.spacedBy(ScheduleColumnSpacing),
    ) {
        LazyColumn(
            modifier = Modifier.weight(0.58f).fillMaxHeight(),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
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
                                .border(1.dp, HomePanelBorder, ScheduleRowShape)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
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
                .weight(0.42f)
                .background(DetailsSurfaceReadable, SchedulePreviewShape)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ShimmerSkeletonBox(
                brush,
                Modifier.width(SchedulePreviewArtworkSize).height(SchedulePreviewArtworkSize),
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
    firstItemRequester: FocusRequester?,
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
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = groupDate,
                color = DetailsTextSecondary,
                fontSize = 13.sp,
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            day.items.forEachIndexed { index, item ->
                ScheduleItemRow(
                    item = item,
                    groupDate = groupDate,
                    onClick = { onOpenItem(item) },
                    onFocused = {
                        onItemFocused(ScheduleSelectionKey(day.date, item.targetUrl, index))
                    },
                    modifier = if (index == 0 && firstItemRequester != null) {
                        Modifier.focusRequester(firstItemRequester)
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
        targetValue = if (isFocused) 1.015f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "scheduleItemScale",
    )
    val episodeLabel = item.episodeLabel?.takeIf { it.isNotBlank() }?.replace('х', '×')
    val episodeTitle = item.episodeTitle?.takeIf { it.isNotBlank() && it != item.title }
    val subtitle = listOfNotNull(episodeLabel, episodeTitle).joinToString(" · ").ifBlank {
        stringResource(
            if (item.kind ==
                ReleaseKind.MOVIE
            ) {
                R.string.schedule_kind_movie
            } else {
                R.string.schedule_kind_series
            },
        )
    }
    val releaseDate = item.releaseDateLabel?.takeIf { it.isNotBlank() && !it.contains(groupDate) }
    val relativeDate = item.relativeDateLabel?.takeIf { it.isNotBlank() }

    Button(
        onClick = onClick,
        shape = ScheduleRowShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isFocused) {
                lerp(
                    DetailsSurfaceReadable,
                    LocalLostFilmColors.current.highlight,
                    0.08f,
                )
            } else {
                DetailsSurfaceReadable
            },
        ),
        contentPadding = PaddingValues(0.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(ScheduleRowHeight)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) FocusBorder else HomePanelBorder,
                shape = ScheduleRowShape,
            )
            .onFocusChanged {
                if (it.isFocused && !isFocused) onFocused()
                isFocused = it.isFocused
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 10.dp, end = 18.dp, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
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
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    color = DetailsTextSecondary,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (releaseDate != null || relativeDate != null) {
                Column(horizontalAlignment = Alignment.End) {
                    releaseDate?.let {
                        Text(it, color = DetailsTextSecondary, fontSize = 13.sp, maxLines = 1)
                    }
                    relativeDate?.let {
                        Text(it, color = DetailsAccentGold, fontSize = 12.sp, maxLines = 1)
                    }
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
    val artwork = preview?.artwork?.takeIf { it.isNotBlank() }
    Column(
        modifier = modifier.fillMaxHeight()
            .clip(SchedulePreviewShape)
            .background(DetailsSurfaceReadable)
            .border(1.dp, HomePanelBorder, SchedulePreviewShape),
    ) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (artwork != null) {
                ScheduleItemImage(item.copy(posterUrl = artwork), Modifier.fillMaxSize())
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0.45f to DetailsSurfaceReadable.copy(alpha = 0f),
                        1f to DetailsSurfaceReadable,
                    ),
                ),
            )
        }
        Column(
            modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PreviewLine(item.title, 23, TextPrimary, FontWeight.Bold)
            PreviewLine(preview?.originalTitle?.takeUnless { it == item.title })
            PreviewLine(preview?.facts, 14, TextPrimary, FontWeight.Medium)
            PreviewLine(preview?.genres)
            Box(
                Modifier.padding(vertical = 4.dp).fillMaxWidth().height(1.dp)
                    .background(HomePanelBorder),
            )
            PreviewLine(
                item.episodeLabel?.replace('х', '×'),
                17,
                DetailsAccentGold,
                FontWeight.Bold,
            )
            PreviewLine(item.episodeTitle?.takeUnless { it == item.title }, 16, TextPrimary)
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
    color: androidx.compose.ui.graphics.Color = DetailsTextSecondary,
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

@Composable
private fun ColumnScope.ScheduleCenteredStatePanel(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TvStatePanel(horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

@Composable
private fun scheduleBackgroundBrush(): Brush = Brush.verticalGradient(
    0f to DetailsBackgroundTop,
    0.32f to DetailsBackgroundMid,
    1f to BackgroundPrimary,
)
