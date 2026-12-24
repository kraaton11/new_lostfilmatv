package com.kraat.lostfilmnewtv.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmFocus
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography

@Composable
internal fun TvRetryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = stringResource(R.string.action_retry),
    subtitle: String? = null,
) {
    val focused = remember { mutableStateOf(false) }
    val colors = LocalLostFilmColors.current
    Button(
        onClick = onClick,
        modifier = modifier.onFocusChanged { focused.value = it.isFocused }
            .then(
                if (focused.value) {
                    Modifier.border(LostFilmFocus.Width, colors.textPrimary, LostFilmShapes.Pill)
                } else {
                    Modifier
                },
            ),
        colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, color = colors.onAccent)
            if (subtitle != null) {
                Text(subtitle, color = colors.onAccent, style = LostFilmTypography.RemoteHint)
            }
        }
    }
}
