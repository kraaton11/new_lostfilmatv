package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors

@Composable
internal fun LostFilmWordmark() {
    val colors = LocalLostFilmColors.current
    val lost = stringResource(R.string.wordmark_lost_path)
    val film = stringResource(R.string.wordmark_film_path)
    val lostOutline = remember(lost) {
        PathParser().parsePathString(lost).toPath().apply { fillType = PathFillType.EvenOdd }
    }
    val filmOutline = remember(film) { PathParser().parsePathString(film).toPath() }
    Canvas(
        modifier = Modifier
            .size(width = 128.dp, height = 26.dp)
            .semantics { contentDescription = "LOSTFILM" },
    ) {
        val scale = minOf(size.width / 128f, size.height / 26f)
        scale(scale, scale, pivot = Offset.Zero) {
            drawPath(lostOutline, colors.textPrimary)
            drawPath(filmOutline, colors.accent)
        }
    }
}
