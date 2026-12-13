package com.kraat.lostfilmnewtv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

@Suppress("LongParameterList")
@Composable
internal fun TvColorKeyLabel(
    label: String,
    key: RemoteColorKey,
    selected: Boolean,
    modifier: Modifier = Modifier,
    isFocusable: Boolean = false,
    onClick: () -> Unit,
) {
    val color = key.color
    var isFocused by remember { mutableStateOf(false) }
    val highlighted = isFocusable && isFocused
    Row(
        modifier = modifier
            .then(
                if (isFocusable) {
                    Modifier
                        .onFocusChanged { isFocused = it.isFocused }
                        .onPreviewKeyEvent { event ->
                            if (!event.key.isTvActivationKey()) return@onPreviewKeyEvent false
                            if (event.type == KeyEventType.KeyUp) onClick()
                            true
                        }
                        .focusable()
                } else {
                    Modifier.focusProperties { canFocus = false }
                },
            )
            .clickable(onClick = onClick)
            .background(
                color = if (highlighted) color.copy(alpha = 0.20f) else Color.Transparent,
                shape = LostFilmShapes.Small,
            )
            .border(
                2.dp,
                when {
                    highlighted -> color
                    selected -> color.copy(alpha = 0.85f)
                    else -> Color.Transparent
                },
                LostFilmShapes.Small,
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).background(color, LostFilmShapes.Pill))
        Text(
            text = if (selected) "$label ✓" else label,
            color = if (selected || highlighted) TextPrimary else DetailsTextSecondary,
            style = LostFilmTypography.RemoteLabel,
            maxLines = 1,
        )
    }
}

private fun Key.isTvActivationKey(): Boolean =
    this == Key.DirectionCenter || this == Key.Enter || this == Key.NumPadEnter
