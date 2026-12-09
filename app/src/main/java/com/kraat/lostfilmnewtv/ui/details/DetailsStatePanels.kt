package com.kraat.lostfilmnewtv.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.components.ShimmerSkeletonBox
import com.kraat.lostfilmnewtv.ui.components.rememberShimmerSkeletonBrush
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGold
import com.kraat.lostfilmnewtv.ui.theme.DetailsBorderDefault
import com.kraat.lostfilmnewtv.ui.theme.DetailsSurfaceSoft
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes

@Composable
internal fun DetailsLoadingState() {
    val shimmerBrush = rememberShimmerSkeletonBrush(
        label = "detailsSkeleton",
        baseColor = DetailsSurfaceSoft,
        baseAlpha = 0.56f,
        highlightAlpha = 0.68f,
        startOffset = -560f,
        endOffset = 1_360f,
        shimmerWidth = 520f,
        verticalOffset = 280f,
        durationMillis = 1_400,
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(detailsBackgroundBrush()),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 44.dp, top = 44.dp, end = 48.dp, bottom = 40.dp)
                .testTag("details-loading"),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(26.dp),
                verticalAlignment = Alignment.Top,
            ) {
                ShimmerSkeletonBox(
                    brush = shimmerBrush,
                    modifier = Modifier.size(width = DetailsPosterWidth, height = 360.dp),
                    shape = LostFilmShapes.ExtraLarge,
                    borderColor = DetailsBorderDefault.copy(alpha = 0.74f),
                )
                Column(
                    modifier = Modifier.padding(top = 46.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    ShimmerSkeletonBox(
                        brush = shimmerBrush,
                        modifier = Modifier.size(width = 540.dp, height = 32.dp),
                        shape = LostFilmShapes.Medium,
                    )
                    ShimmerSkeletonBox(
                        brush = shimmerBrush,
                        modifier = Modifier.size(width = 360.dp, height = 25.dp),
                        shape = LostFilmShapes.Small,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(4) { index ->
                            ShimmerSkeletonBox(
                                brush = shimmerBrush,
                                modifier = Modifier.size(
                                    width = listOf(78.dp, 72.dp, 92.dp, 64.dp)[index],
                                    height = 27.dp,
                                ),
                                shape = LostFilmShapes.Pill,
                                borderColor = DetailsBorderDefault.copy(alpha = 0.58f),
                            )
                        }
                    }
                    repeat(2) { index ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ShimmerSkeletonBox(
                                brush = shimmerBrush,
                                modifier = Modifier.size(22.dp),
                                shape = LostFilmShapes.Small,
                                borderColor = DetailsBorderDefault.copy(alpha = 0.45f),
                            )
                            ShimmerSkeletonBox(
                                brush = shimmerBrush,
                                modifier = Modifier.size(
                                    width = if (index ==
                                        0
                                    ) {
                                        310.dp
                                    } else {
                                        250.dp
                                    },
                                    height = 16.dp,
                                ),
                                shape = LostFilmShapes.Small,
                            )
                        }
                    }
                    ShimmerSkeletonBox(
                        brush = shimmerBrush,
                        modifier = Modifier.size(width = 640.dp, height = 1.dp),
                        shape = LostFilmShapes.ExtraSmall,
                    )
                    repeat(4) { index ->
                        ShimmerSkeletonBox(
                            brush = shimmerBrush,
                            modifier = Modifier.size(
                                width = listOf(660.dp, 640.dp, 610.dp, 470.dp)[index],
                                height = 16.dp,
                            ),
                            shape = LostFilmShapes.Small,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ShimmerSkeletonBox(
                    brush = shimmerBrush,
                    modifier = Modifier.size(width = 242.dp, height = 56.dp),
                    shape = LostFilmShapes.Medium,
                    borderColor = DetailsAccentGold.copy(alpha = 0.70f),
                )
                repeat(4) { index ->
                    ShimmerSkeletonBox(
                        brush = shimmerBrush,
                        modifier = Modifier.size(
                            width = listOf(118.dp, 104.dp, 128.dp, 152.dp)[index],
                            height = 48.dp,
                        ),
                        shape = LostFilmShapes.Medium,
                        borderColor = DetailsBorderDefault,
                    )
                }
            }
        }
    }
}

@Composable
internal fun DetailsErrorState(message: String, onRetry: () -> Unit) {
    val retryRequester = remember { FocusRequester() }

    LaunchedEffect(message) {
        withFrameNanos { }
        runCatching { retryRequester.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(detailsBackgroundBrush()),
        contentAlignment = Alignment.Center,
    ) {
        DetailsCenteredStatePanel {
            Text(text = message, color = DetailsTextSecondary, fontSize = DetailsTypography.error)
            StageButton(
                label = stringResource(R.string.action_retry),
                subtitle = stringResource(R.string.details_retry_description),
                onClick = onRetry,
                modifier = Modifier.focusRequester(retryRequester),
                isPrimary = true,
                actionType = DetailsStageActionType.NONE,
            )
        }
    }
}
