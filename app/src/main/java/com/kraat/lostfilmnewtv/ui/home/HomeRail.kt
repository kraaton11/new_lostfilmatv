package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.ui.components.PosterCard
import com.kraat.lostfilmnewtv.ui.components.PosterCardSize
import com.kraat.lostfilmnewtv.ui.components.ShimmerBrush
import com.kraat.lostfilmnewtv.ui.components.ShimmerSkeletonBox
import com.kraat.lostfilmnewtv.ui.components.rememberShimmerSkeletonBrush
import com.kraat.lostfilmnewtv.ui.theme.HomePanelBorder
import com.kraat.lostfilmnewtv.ui.theme.HomePanelSurfaceStrong
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes

private const val HOME_PAGING_SKELETON_COUNT = 4
internal val HomeRailSpacing = 8.dp
internal val HomeRailStart = 12.dp
internal val HomeRailHeight = 218.dp
internal val HomeRailPadding = PaddingValues(
    start = HomeRailStart,
    top = 12.dp,
    end = 10.dp,
    bottom = 20.dp,
)
internal val HomeSectionSpacing = 7.dp
internal val CatalogRailBottom = 30.dp
private const val CAROUSEL_ASPECT_RATIO = 16f / 9f
private const val PREFETCH_REMAINING = 4
private const val CAROUSEL_OVERLAP = 0.15f

@OptIn(ExperimentalFoundationApi::class)
private val carouselCentering = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        offset + (size - containerSize) / 2
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeRail(
    railId: String,
    items: List<ReleaseSummary>,
    focusedItemKey: State<String?>,
    entryFocusRequester: FocusRequester,
    cardFocusRequesters: Map<String, FocusRequester>,
    listState: LazyListState,
    leftTargetRequester: FocusRequester?,
    isPaging: Boolean,
    onItemFocused: (String, Int) -> Unit,
    onRailFocusChanged: (Boolean) -> Unit,
    onOpenDetails: (String) -> Unit,
    onItemLongClick: (ReleaseSummary) -> Unit = {},
    onMoveToPreviousMode: (() -> Unit)? = null,
    onMoveToNextMode: (() -> Unit)? = null,
    onEndReached: () -> Unit,
    modifier: Modifier = Modifier,
    hasNextPage: Boolean,
    pagingFailed: Boolean,
    preferSeriesPortrait: Boolean = false,
    episodeCount: (String) -> Int = { 0 },
) {
    fun cardKey(index: Int, item: ReleaseSummary) =
        if (railId == HOME_RAIL_CONTINUE) index.toString() else item.detailsUrl

    var focusedCardKey by remember(railId) { mutableStateOf<String?>(null) }
    val selectedKey by remember(railId, items, focusedItemKey) {
        derivedStateOf {
            focusedCardKey ?: focusedItemKey.value?.takeIf { key ->
                key in cardFocusRequesters
            } ?: items.firstOrNull()?.detailsUrl
        }
    }
    val canPrefetch = hasNextPage && !isPaging && !pagingFailed
    // Favorites can publish hasNextPage after focus has already settled.
    // Finishing a request alone must never trigger the next one.
    var waitingForPage by remember(railId) { mutableStateOf(false) }
    LaunchedEffect(hasNextPage) {
        if (hasNextPage && waitingForPage) {
            waitingForPage = false
            val start = (items.lastIndex - PREFETCH_REMAINING).coerceAtLeast(0)
            if (canPrefetch &&
                (start..items.lastIndex).any { items[it].detailsUrl == focusedCardKey }
            ) {
                onEndReached()
            }
        }
    }
    fun handleVerticalNavigation(key: Key): Boolean = when {
        key == Key.DirectionUp && onMoveToPreviousMode != null -> {
            onMoveToPreviousMode()
            true
        }
        key == Key.DirectionDown && onMoveToNextMode != null -> {
            onMoveToNextMode()
            true
        }
        // Нет действия переключения режима (null-колбэки): событие не перехватываем —
        // его обрабатывает стандартная навигация фокуса Compose.
        key == Key.DirectionUp || key == Key.DirectionDown -> false
        else -> false
    }

    val isCarousel = railId == HOME_RAIL_MOVIES || railId == HOME_RAIL_SERIES
    val carouselTag = if (railId ==
        HOME_RAIL_SERIES
    ) {
        "home-series-carousel"
    } else {
        "home-movie-carousel"
    }
    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = if (isCarousel) Alignment.BottomCenter else Alignment.Center,
    ) {
        val carouselCardSize = homeCarouselCardSize(maxWidth, maxHeight)
        val spacing = if (isCarousel) carouselSpacing(carouselCardSize) else HomeRailSpacing
        val carouselEndPadding = (maxWidth - carouselCardSize.width) / 2
        CompositionLocalProvider(
            LocalBringIntoViewSpec provides
                if (isCarousel) carouselCentering else LocalBringIntoViewSpec.current,
        ) {
            val showPaging by remember(listState, items.size, isPaging) {
                derivedStateOf {
                    isPaging && listState.layoutInfo.visibleItemsInfo.any { it.index >= items.size }
                }
            }
            val shimmer = if (showPaging) pagingShimmer() else null
            LazyRow(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { onRailFocusChanged(it.hasFocus) }
                    .focusRequester(entryFocusRequester)
                    .focusProperties {
                        // Cancel только когда вертикальная навигация реально переключает
                        // режим; при null-колбэках оставляем стандартную навигацию фокуса,
                        // иначе Up/Down на ленте полностью блокируются.
                        if (onMoveToPreviousMode != null) {
                            up = FocusRequester.Cancel
                        }
                        if (onMoveToNextMode != null) {
                            down = FocusRequester.Cancel
                        }
                    }
                    .onPreviewKeyEvent { event ->
                        event.type == KeyEventType.KeyDown &&
                            event.nativeKeyEvent.repeatCount == 0 &&
                            handleVerticalNavigation(event.key)
                    }
                    .height(if (isCarousel) carouselCardSize.height else HomeRailHeight)
                    .then(if (isCarousel) Modifier.testTag(carouselTag) else Modifier),
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalAlignment = if (isCarousel) Alignment.CenterVertically else Alignment.Top,
                contentPadding = if (isCarousel) {
                    PaddingValues(
                        start = HomeRailStart,
                        end = carouselEndPadding,
                    )
                } else {
                    HomeRailPadding
                },
            ) {
                // В «Продолжить» при удалении сохраняем узел фокуса на той же позиции.
                itemsIndexed(
                    items = items,
                    key = ::cardKey,
                ) { index, item ->
                    val focusKey = cardKey(index, item)
                    // При смене фокуса обновляются только старая и новая карточки.
                    val focused by remember(railId, focusKey) {
                        derivedStateOf { focusedCardKey == focusKey }
                    }
                    val cardModifier = Modifier
                        .focusRequester(cardFocusRequesters.getValue(item.detailsUrl))
                        .focusProperties {
                            // См. комментарий у LazyRow: Cancel только при активном
                            // переключении режимов, иначе стандартная навигация фокуса.
                            if (onMoveToPreviousMode != null) {
                                up = FocusRequester.Cancel
                            }
                            if (leftTargetRequester != null && index == 0) {
                                left = leftTargetRequester
                            }
                            if (onMoveToNextMode != null) {
                                down = FocusRequester.Cancel
                            }
                            if (isPaging && index == items.lastIndex) {
                                right = FocusRequester.Cancel
                            }
                        }
                        .testTag(posterTag(railId, item.detailsUrl))
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused) {
                                focusedCardKey = focusKey
                                onItemFocused(item.detailsUrl, index)
                                waitingForPage = railId == HOME_RAIL_FAVORITES && !hasNextPage
                                if (canPrefetch && items.lastIndex - index <= PREFETCH_REMAINING) {
                                    onEndReached()
                                }
                            } else if (focusedCardKey == focusKey) {
                                focusedCardKey = null
                            }
                        }
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) {
                                return@onPreviewKeyEvent false
                            }

                            when {
                                event.key == Key.Back && leftTargetRequester != null -> {
                                    leftTargetRequester.requestFocus()
                                    true
                                }
                                event.nativeKeyEvent.repeatCount == 0 &&
                                    handleVerticalNavigation(event.key) -> true
                                else -> false
                            }
                        }
                    val open = { onOpenDetails(item.detailsUrl) }
                    val openMenu = { onItemLongClick(item) }
                    if (isCarousel) {
                        val selected by remember(railId, items, item.detailsUrl, focusedItemKey) {
                            derivedStateOf { selectedKey == item.detailsUrl }
                        }
                        HomeCarouselCard(
                            item = item,
                            selected = selected,
                            isFocused = focused,
                            isSeries = railId == HOME_RAIL_SERIES,
                            onClick = open,
                            modifier = cardModifier.size(carouselCardSize),
                            onLongClick = openMenu,
                        )
                    } else {
                        PosterCard(
                            episodeCount = if (railId ==
                                HOME_RAIL_CONTINUE
                            ) {
                                episodeCount(item.detailsUrl)
                            } else {
                                0
                            },
                            item = item,
                            onClick = open,
                            isFocused = focused,
                            onLongClick = openMenu,
                            modifier = cardModifier,
                            preferSeriesPortrait = preferSeriesPortrait,
                            showReleaseLabel = railId == HOME_RAIL_ALL_NEW ||
                                railId == HOME_RAIL_CONTINUE ||
                                (railId == HOME_RAIL_FAVORITES && !preferSeriesPortrait),
                        )
                    }
                }

                if (isPaging) {
                    items(
                        count = if (isCarousel) 1 else HOME_PAGING_SKELETON_COUNT,
                        key = { skeletonIndex -> "paging-skeleton-$skeletonIndex" },
                    ) { skeletonIndex ->
                        AnimatedVisibility(
                            visible = true,
                            enter = fadeIn(),
                            exit = fadeOut(),
                        ) {
                            HomePagingPosterSkeleton(
                                shimmerBrush = shimmer,
                                size = if (isCarousel) {
                                    carouselCardSize * 0.82f
                                } else {
                                    PosterCardSize
                                },
                                modifier = Modifier
                                    .focusable(false)
                                    .testTag("home-paging-skeleton-$skeletonIndex"),
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun posterTag(detailsUrl: String): String = posterTag(HOME_RAIL_ALL_NEW, detailsUrl)

internal fun homeCarouselCardSize(maxWidth: Dp, maxHeight: Dp): DpSize {
    val width = homeCarouselCardWidth(maxWidth, maxHeight)
    return DpSize(width, width / CAROUSEL_ASPECT_RATIO)
}

internal fun homeCarouselCardWidth(maxWidth: Dp, maxHeight: Dp): Dp =
    minOf(maxWidth * 0.32f, maxHeight * CAROUSEL_ASPECT_RATIO, 360.dp)

internal fun carouselSpacing(size: DpSize): Dp = size.width * -CAROUSEL_OVERLAP

internal fun posterTag(railId: String, detailsUrl: String): String = "poster:$railId:$detailsUrl"

@Composable
private fun HomePagingPosterSkeleton(
    size: DpSize,
    shimmerBrush: ShimmerBrush?,
    modifier: Modifier = Modifier,
) {
    val shape = LostFilmShapes.Medium
    if (shimmerBrush == null) {
        Spacer(modifier.size(size))
        return
    }
    ShimmerSkeletonBox(
        brush = shimmerBrush,
        modifier = modifier.size(size),
        shape = shape,
        baseColor = HomePanelSurfaceStrong,
        borderColor = HomePanelBorder.copy(alpha = 0.20f),
    )
}

@Composable
private fun pagingShimmer() = rememberShimmerSkeletonBrush(
    label = "homePagingSkeleton",
    baseColor = HomePanelSurfaceStrong,
    highlightColor = LocalLostFilmColors.current.highlight,
    baseAlpha = 0.72f,
    highlightAlpha = 0.12f,
    startOffset = -220f,
    endOffset = 420f,
    shimmerWidth = 180f,
    verticalOffset = 264f,
    durationMillis = 1_150,
)
