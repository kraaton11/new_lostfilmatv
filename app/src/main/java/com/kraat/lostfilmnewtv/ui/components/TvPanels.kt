package com.kraat.lostfilmnewtv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.ui.theme.DialogPadding
import com.kraat.lostfilmnewtv.ui.theme.DialogSpacing
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.PanelBorderWidth
import com.kraat.lostfilmnewtv.ui.theme.PanelPadding
import com.kraat.lostfilmnewtv.ui.theme.ScreenHorizontalPadding
import com.kraat.lostfilmnewtv.ui.theme.ScreenSectionSpacing
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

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
    return surface.border(PanelBorderWidth, colors.panelBorder, shape)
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
        verticalArrangement = Arrangement.spacedBy(ScreenSectionSpacing),
        content = content,
    )
}

@Composable
internal fun TvDialogPanel(
    title: String,
    modifier: Modifier = Modifier,
    width: Dp = 400.dp,
    padding: Dp = DialogPadding,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.width(width).tvPanelSurface(gradient = true).padding(padding),
        horizontalAlignment = horizontalAlignment,
        verticalArrangement = Arrangement.spacedBy(DialogSpacing),
    ) {
        Text(text = title, color = TextPrimary, style = LostFilmTypography.PanelTitle)
        content()
    }
}

@Composable
internal fun ColumnScope.TvListState(content: @Composable ColumnScope.() -> Unit) {
    CenteredPanel(Modifier.fillMaxWidth().weight(1f), content)
}

@Composable
internal fun TvCenteredState(content: @Composable ColumnScope.() -> Unit) {
    CenteredPanel(Modifier.fillMaxSize().padding(horizontal = ScreenHorizontalPadding), content)
}

@Composable
private fun CenteredPanel(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TvStatePanel(horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

@Composable
internal fun TvStateMessage(text: String, color: Color = TextPrimary) {
    Text(text = text, color = color, style = LostFilmTypography.StateMessage)
}

@Composable
internal fun TvMenuTitle(text: String, maxLines: Int = Int.MAX_VALUE) {
    Text(
        text = text,
        color = TextPrimary,
        style = LocalTextStyle.current.merge(LostFilmTypography.MenuTitle),
        maxLines = maxLines,
    )
}
