package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.ui.components.ShimmerSkeletonBox
import com.kraat.lostfilmnewtv.ui.components.TvStatePanel
import com.kraat.lostfilmnewtv.ui.components.rememberShimmerSkeletonBrush
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentBlue
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGold
import com.kraat.lostfilmnewtv.ui.theme.HomePanelBorder
import com.kraat.lostfilmnewtv.ui.theme.HomePanelSurface
import com.kraat.lostfilmnewtv.ui.theme.HomePanelSurfaceStrong
import com.kraat.lostfilmnewtv.ui.theme.HomeStatusError
import com.kraat.lostfilmnewtv.ui.theme.HomeTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

@Composable
internal fun HomeLoadingSkeleton(
    modifier: Modifier = Modifier,
    selectedMode: HomeFeedMode = HomeFeedMode.AllNew,
    seriesStatus: SeriesStatus = SeriesStatus.All,
    favoriteSeriesCount: Int? = null,
    newReleaseFilter: ReleaseWatchFilter = ReleaseWatchFilter.All,
    showFavoriteSeries: Boolean = false,
) {
    val shimmerBrush = rememberShimmerSkeletonBrush(
        label = "homeSkeleton",
        baseColor = HomePanelSurfaceStrong,
        highlightColor = LocalLostFilmColors.current.highlight,
        baseAlpha = 0.72f,
        highlightAlpha = 0.10f,
        startOffset = -520f,
        endOffset = 1_160f,
        shimmerWidth = 440f,
        durationMillis = 1_300,
    )

    if (selectedMode == HomeFeedMode.Movies || selectedMode == HomeFeedMode.Series) {
        CatalogLoadingSkeleton(selectedMode, seriesStatus, shimmerBrush, modifier)
        return
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        ReleaseHeroSkeleton(shimmerBrush)

        HomeRailSectionHeader(
            selectedMode,
            favoriteSeriesCount,
            newReleaseFilter = newReleaseFilter,
            showFavoriteSeries = showFavoriteSeries,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(218.dp)
                .padding(start = 12.dp, top = 12.dp, end = 10.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            repeat(8) {
                ShimmerSkeletonBox(
                    brush = shimmerBrush,
                    modifier = Modifier.size(width = 112.dp, height = 172.dp),
                    shape = LostFilmShapes.Medium,
                    baseColor = HomePanelSurfaceStrong,
                    borderColor = HomePanelBorder.copy(alpha = 0.14f),
                )
            }
        }
    }
}

@Composable
private fun ReleaseHeroSkeleton(brush: Brush) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(ReleaseHeroHeight)
            .padding(start = 2.dp, top = 4.dp, end = 280.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        ShimmerSkeletonBox(brush, Modifier.size(540.dp, 40.dp), LostFilmShapes.Medium)
        ShimmerSkeletonBox(brush, Modifier.size(240.dp, 19.dp), LostFilmShapes.Small)
        ShimmerSkeletonBox(brush, Modifier.size(330.dp, 22.dp), LostFilmShapes.Small)
        listOf(680.dp, 660.dp, 480.dp).forEach { width ->
            ShimmerSkeletonBox(brush, Modifier.size(width, 13.dp), LostFilmShapes.Small)
        }
    }
}

@Composable
private fun CatalogLoadingSkeleton(
    mode: HomeFeedMode,
    seriesStatus: SeriesStatus,
    brush: Brush,
    modifier: Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(214.dp)
                .padding(start = 12.dp, top = 4.dp, end = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ShimmerSkeletonBox(brush, Modifier.size(420.dp, 30.dp), LostFilmShapes.Medium)
            ShimmerSkeletonBox(brush, Modifier.size(250.dp, 18.dp), LostFilmShapes.Small)
            repeat(4) { index ->
                ShimmerSkeletonBox(
                    brush,
                    Modifier.size(width = if (index == 3) 440.dp else 680.dp, height = 13.dp),
                    LostFilmShapes.Small,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        HomeRailSectionHeader(
            selectedMode = mode,
            favoriteSeriesCount = null,
            seriesStatus = seriesStatus,
        )
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth().padding(bottom = 30.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            val cardWidth = homeCarouselCardWidth(maxWidth, maxHeight)
            Row(
                modifier = Modifier.padding(start = HOME_RAIL_HORIZONTAL_PADDING),
                horizontalArrangement = Arrangement.spacedBy(cardWidth * -0.15f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(3) { index ->
                    ShimmerSkeletonBox(
                        brush = brush,
                        modifier = Modifier
                            .size(cardWidth, cardWidth * (9f / 16f))
                            .graphicsLayer {
                                scaleX = if (index == 0) 1f else 0.82f
                                scaleY = scaleX
                            },
                        shape = LostFilmShapes.Large,
                    )
                }
            }
        }
    }
}

@Composable
internal fun HomeStatusPanel(
    text: String,
    isError: Boolean,
    modifier: Modifier = Modifier,
    tag: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val shape = LostFilmShapes.ExtraLarge
    val background = if (isError) {
        LocalLostFilmColors.current.errorSurface
    } else {
        HomePanelSurfaceStrong
    }
    val borderColor = if (isError) {
        HomeStatusError.copy(
            alpha = 0.42f,
        )
    } else {
        HomeAccentBlue.copy(alpha = 0.35f)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .background(background, shape)
            .border(BorderStroke(1.5.dp, borderColor), shape)
            .padding(horizontal = 22.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            color = if (isError) TextPrimary else HomeTextSecondary,
            fontSize = 16.sp,
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null && onAction != null) {
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isError) HomeAccentGold else HomePanelSurface,
                ),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isError) HomeAccentGold else HomePanelBorder,
                ),
            ) {
                Text(
                    text = actionLabel,
                    color = if (isError) LocalLostFilmColors.current.onAccent else TextPrimary,
                )
            }
        }
    }
}

@Composable
internal fun HomeActionPanel(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    actionFocusRequester: FocusRequester? = null,
    actionTestTag: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        TvStatePanel(modifier = Modifier.testTag("home-centered-panel")) {
            Text(
                text = message,
                color = TextPrimary,
                style = LostFilmTypography.StateMessage,
            )
            if (actionLabel != null && onAction != null) {
                Button(
                    onClick = onAction,
                    modifier = Modifier
                        .then(
                            if (actionFocusRequester !=
                                null
                            ) {
                                Modifier.focusRequester(actionFocusRequester)
                            } else {
                                Modifier
                            },
                        )
                        .then(
                            if (actionTestTag !=
                                null
                            ) {
                                Modifier.testTag(actionTestTag)
                            } else {
                                Modifier
                            },
                        ),
                    colors = ButtonDefaults.buttonColors(containerColor = HomeAccentGold),
                ) {
                    Text(actionLabel, color = LocalLostFilmColors.current.onAccent)
                }
            }
        }
    }
}
