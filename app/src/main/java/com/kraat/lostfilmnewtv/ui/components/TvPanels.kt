package com.kraat.lostfilmnewtv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.PanelPadding

@Composable
internal fun Modifier.tvPanelSurface(gradient: Boolean = false): Modifier {
    val colors = LocalLostFilmColors.current
    val shape = LostFilmShapes.Panel
    val surface = if (gradient) {
        background(
            Brush.verticalGradient(listOf(colors.panelSurfaceStrong, colors.backgroundSurface)),
            shape,
        )
    } else {
        background(colors.panelSurfaceStrong, shape)
    }
    return surface.border(1.dp, colors.panelBorder, shape)
}

@Composable
internal fun TvStatePanel(
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.tvPanelSurface().padding(PanelPadding),
        horizontalAlignment = horizontalAlignment,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content,
    )
}
