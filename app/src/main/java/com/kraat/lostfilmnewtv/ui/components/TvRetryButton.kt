package com.kraat.lostfilmnewtv.ui.components

import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors

@Composable
internal fun TvRetryButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalLostFilmColors.current
    Button(
        onClick = onClick,
        modifier = modifier,
        colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
    ) {
        Text(stringResource(R.string.action_retry), color = colors.onAccent)
    }
}
