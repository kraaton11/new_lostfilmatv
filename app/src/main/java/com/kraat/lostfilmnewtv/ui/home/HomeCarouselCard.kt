package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.ui.components.PlaybackIndicator
import com.kraat.lostfilmnewtv.ui.components.PosterImage
import com.kraat.lostfilmnewtv.ui.components.resolveArtworkForDisplay
import com.kraat.lostfilmnewtv.ui.components.tvLongPressClickable
import com.kraat.lostfilmnewtv.ui.theme.FocusBorder
import com.kraat.lostfilmnewtv.ui.theme.HomePanelSurfaceStrong
import com.kraat.lostfilmnewtv.ui.theme.LostFilmFocus
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.PosterTextColor
import com.kraat.lostfilmnewtv.ui.theme.PosterTextScrim

@Composable
internal fun HomeCarouselCard(
    item: ReleaseSummary,
    selected: Boolean,
    isFocused: Boolean,
    isSeries: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val emphasis by animateFloatAsState(if (selected) 1f else 0f, label = "Carousel card focus")
    val poster = resolveArtworkForDisplay(item.posterUrl)
    val artwork = if (isSeries) poster else resolveArtworkForDisplay(item.backdropUrl) ?: poster
    val shape = LostFilmShapes.Large

    Card(
        onClick = onClick,
        onLongClick = null,
        modifier = modifier
            .tvLongPressClickable(onLongClick = onLongClick, onClick = onClick)
            .zIndex(if (selected) 1f else 0f)
            .graphicsLayer {
                scaleX = 0.82f + 0.18f * emphasis
                scaleY = scaleX
            },
        shape = CardDefaults.shape(shape),
        border = CardDefaults.border(
            focusedBorder = Border(BorderStroke(LostFilmFocus.Width, FocusBorder), shape = shape),
        ),
        scale = CardDefaults.scale(focusedScale = 1f),
        colors = CardDefaults.colors(
            containerColor = HomePanelSurfaceStrong,
            focusedContainerColor = HomePanelSurfaceStrong,
        ),
    ) {
        Box(Modifier.fillMaxSize()) {
            PosterImage(
                model = artwork,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
            )
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
                Spacer(
                    Modifier.fillMaxWidth().height(18.dp).background(
                        Brush.verticalGradient(listOf(Color.Transparent, PosterTextScrim)),
                    ),
                )
                Column(
                    Modifier.fillMaxWidth()
                        .background(PosterTextScrim)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    Text(
                        text = item.titleRu,
                        color = PosterTextColor,
                        fontSize = 16.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = if (isFocused) Modifier.loopingTitle() else Modifier,
                        maxLines = 1,
                        softWrap = false,
                        overflow = if (isFocused) TextOverflow.Clip else TextOverflow.Ellipsis,
                    )
                    item.originalReleaseYear?.let { year ->
                        Text(
                            text = year.toString(),
                            color = PosterTextColor.copy(alpha = 0.8f),
                            fontSize = 12.sp,
                        )
                    }
                }
            }
            PlaybackIndicator(item.detailsUrl, Modifier.align(Alignment.BottomCenter))
            Box(
                Modifier.matchParentSize().drawBehind {
                    val dim = (1f - emphasis).coerceIn(0f, 1f)
                    if (dim > 0f) drawRect(Color.Black, alpha = dim * 0.22f)
                },
            )
        }
    }
}
