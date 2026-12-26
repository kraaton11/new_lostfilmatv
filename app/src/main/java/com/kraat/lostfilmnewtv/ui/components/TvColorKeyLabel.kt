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
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.FocusBorder
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmFocus
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.RemoteKeySpacing
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

@Suppress("LongParameterList")
@Composable
internal fun TvColorKeyLabel(
    label: String,
    key: RemoteColorKey,
    selected: Boolean,
    modifier: Modifier = Modifier,
    isFocusable: Boolean = false,
    underlineSelection: Boolean = !isFocusable,
    fillSelection: Boolean = false,
    onFocusChanged: (Boolean) -> Unit = {},
    onClick: () -> Unit,
) {
    val color = key.color
    val colors = LocalLostFilmColors.current
    val filled = selected && fillSelection
    val marked = selected && (!underlineSelection || fillSelection)
    var isFocused by remember { mutableStateOf(false) }
    val highlighted = isFocusable && isFocused
    Row(
        modifier = modifier
            .then(
                if (isFocusable) {
                    Modifier
                        .onFocusChanged {
                            isFocused = it.isFocused
                            onFocusChanged(it.isFocused)
                        }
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
            .keySurface(color, highlighted, marked, fillSelection)
            .selectionUnderline(selected && !marked)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(RemoteKeySpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val dot = if (filled && key == RemoteColorKey.Red) colors.onAccent else color
        Box(Modifier.size(7.dp).background(dot, LostFilmShapes.Pill))
        Text(
            text = if (marked) "$label ✓" else label,
            color = when {
                filled -> colors.onAccent
                selected || highlighted -> TextPrimary
                else -> DetailsTextSecondary
            },
            style = LostFilmTypography.RemoteLabel,
            maxLines = 1,
        )
    }
}

@Composable
private fun Modifier.keySurface(
    color: Color,
    highlighted: Boolean,
    marked: Boolean,
    fillSelection: Boolean,
): Modifier {
    val colors = LocalLostFilmColors.current
    val fillColor = when {
        fillSelection && marked -> colors.accent
        highlighted -> color.copy(alpha = 0.20f)
        else -> Color.Transparent
    }
    val outline = when {
        highlighted && fillSelection -> colors.focusBorder
        highlighted -> color
        marked && !fillSelection -> color.copy(alpha = 0.85f)
        else -> Color.Transparent
    }
    return background(fillColor, LostFilmShapes.Small)
        .border(LostFilmFocus.Width, outline, LostFilmShapes.Small)
}

@Composable
private fun Modifier.selectionUnderline(visible: Boolean): Modifier {
    if (!visible) return this
    val color = FocusBorder
    return drawBehind {
        val stroke = 2.dp.toPx()
        val y = size.height - stroke / 2
        drawLine(color, Offset(0f, y), Offset(size.width, y), stroke)
    }
}

@Composable
internal fun TvRemoteInstruction(text: String) {
    Text(
        text = text,
        color = DetailsTextSecondary,
        style = LocalTextStyle.current.merge(LostFilmTypography.RemoteInstruction),
    )
}
