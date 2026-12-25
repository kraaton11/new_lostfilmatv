package com.kraat.lostfilmnewtv.ui.overview

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.components.TvCenteredState
import com.kraat.lostfilmnewtv.ui.components.TvLoadError
import com.kraat.lostfilmnewtv.ui.components.TvStateMessage
import com.kraat.lostfilmnewtv.ui.theme.BackgroundPrimary
import com.kraat.lostfilmnewtv.ui.theme.DetailsBackgroundMid
import com.kraat.lostfilmnewtv.ui.theme.DetailsBackgroundTop
import com.kraat.lostfilmnewtv.ui.theme.ScreenHorizontalPadding

@Composable
internal fun OverviewErrorState(message: String, onRetry: () -> Unit, subtitle: String? = null) {
    TvLoadError(
        message,
        onRetry,
        modifier = Modifier.fillMaxSize().padding(horizontal = ScreenHorizontalPadding),
        label = stringResource(R.string.overview_retry_label),
        subtitle = subtitle,
    )
}

@Composable
internal fun OverviewEmptyState(message: String) {
    TvCenteredState { TvStateMessage(message) }
}

@Composable
internal fun overviewBackgroundBrush(): Brush = Brush.verticalGradient(
    0f to DetailsBackgroundTop,
    0.35f to DetailsBackgroundMid,
    1f to BackgroundPrimary,
)
