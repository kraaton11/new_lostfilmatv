package com.kraat.lostfilmnewtv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.playback.ViewingList
import com.kraat.lostfilmnewtv.playback.ViewingProgress
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGold

internal val LocalViewing = compositionLocalOf { ViewingList() }
internal val LocalProgressActions = compositionLocalOf<ViewingProgress?> { null }

@Composable
internal fun PlaybackIndicator(url: String, modifier: Modifier) {
    LocalViewing.current[url]?.fraction?.let { PositionBar(it, modifier) }
}

@Composable
internal fun PositionBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    color: Color = HomeAccentGold,
) {
    Box(modifier.fillMaxWidth().height(3.dp).background(color.copy(alpha = 0.3f))) {
        Box(Modifier.fillMaxWidth(fraction).height(3.dp).background(color))
    }
}
