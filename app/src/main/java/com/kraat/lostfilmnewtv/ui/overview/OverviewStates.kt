package com.kraat.lostfilmnewtv.ui.overview

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.components.TvCenteredState
import com.kraat.lostfilmnewtv.ui.components.TvStateMessage
import com.kraat.lostfilmnewtv.ui.theme.BackgroundPrimary
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGold
import com.kraat.lostfilmnewtv.ui.theme.DetailsBackgroundMid
import com.kraat.lostfilmnewtv.ui.theme.DetailsBackgroundTop
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors

@Composable
internal fun OverviewErrorState(message: String, onRetry: () -> Unit, subtitle: String? = null) {
    TvCenteredState {
        TvStateMessage(message, DetailsTextSecondary)
        Button(
            onClick = onRetry,
            colors = ButtonDefaults.buttonColors(
                containerColor = DetailsAccentGold,
                contentColor = LocalLostFilmColors.current.onAccent,
            ),
        ) {
            val label = stringResource(R.string.overview_retry_label)
            if (subtitle == null) {
                Text(text = label, fontWeight = FontWeight.SemiBold)
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = label, fontWeight = FontWeight.SemiBold)
                    Text(text = subtitle, fontSize = 12.sp)
                }
            }
        }
    }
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
