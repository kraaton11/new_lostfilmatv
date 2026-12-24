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
import com.kraat.lostfilmnewtv.ui.components.FEATURE_SHIMMER_MILLIS
import com.kraat.lostfilmnewtv.ui.components.ShimmerSkeletonBox
import com.kraat.lostfilmnewtv.ui.components.rememberShimmerSkeletonBrush
import com.kraat.lostfilmnewtv.ui.home.LostFilmWordmark
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGold
import com.kraat.lostfilmnewtv.ui.theme.DetailsBorderDefault
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes

@Composable
internal fun DetailsLoadingState() {
    val shimmerBrush = rememberShimmerSkeletonBrush(
        label = "detailsSkeleton",
        baseAlpha = 0.56f,
        highlightAlpha = 0.68f,
        endOffset = 1_360f,
        verticalOffset = 280f,
        durationMillis = FEATURE_SHIMMER_MILLIS,
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(detailsBackgroundBrush()),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 44.dp, top = 26.dp, end = 48.dp, bottom = 40.dp)
                .testTag("details-loading"),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            LostFilmWordmark()
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ShimmerSkeletonBox(
                    brush = shimmerBrush,
                    modifier = Modifier.fillMaxWidth(0.62f).height(38.dp),
                    shape = LostFilmShapes.Medium,
                )
                listOf(0.28f, 0.42f, 0.54f, 0.50f, 0.36f).forEach { fraction ->
                    ShimmerSkeletonBox(
                        brush = shimmerBrush,
                        modifier = Modifier.fillMaxWidth(fraction).height(18.dp),
                        shape = LostFilmShapes.Small,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ShimmerSkeletonBox(
                    brush = shimmerBrush,
                    modifier = Modifier.size(
                        width = DetailsWatchWidth,
                        height = DetailsActionHeight,
                    ),
                    shape = LostFilmShapes.Medium,
                    borderColor = DetailsAccentGold.copy(alpha = 0.70f),
                )
                repeat(4) { index ->
                    ShimmerSkeletonBox(
                        brush = shimmerBrush,
                        modifier = Modifier.size(
                            width = listOf(118.dp, 104.dp, 128.dp, 152.dp)[index],
                            height = DetailsActionHeight,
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
