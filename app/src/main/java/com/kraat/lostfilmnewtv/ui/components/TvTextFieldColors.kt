package com.kraat.lostfilmnewtv.ui.components

import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors

@Composable
internal fun tvTextFieldColors() = LocalLostFilmColors.current.let { colors ->
    OutlinedTextFieldDefaults.colors(
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary,
        focusedLabelColor = colors.accent,
        unfocusedLabelColor = colors.textSecondary,
        cursorColor = colors.accent,
        focusedBorderColor = colors.focusBorder,
        unfocusedBorderColor = colors.textMuted,
        focusedContainerColor = colors.focusBackground,
        unfocusedContainerColor = colors.panelSurface,
    )
}
