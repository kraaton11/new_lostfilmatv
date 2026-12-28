package com.kraat.lostfilmnewtv.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import com.kraat.lostfilmnewtv.ui.theme.BackgroundSurface
import com.kraat.lostfilmnewtv.ui.theme.DetailsSurfaceSoft
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.PanelBorderWidth

internal const val FEATURE_SHIMMER_MILLIS = 1_400

@Composable
fun rememberShimmerSkeletonBrush(
    label: String,
    baseColor: Color = DetailsSurfaceSoft,
    highlightColor: Color = LocalLostFilmColors.current.highlight,
    baseAlpha: Float = 0.72f,
    highlightAlpha: Float = 0.10f,
    startOffset: Float = -560f,
    endOffset: Float = 1_320f,
    shimmerWidth: Float = 520f,
    verticalOffset: Float = 260f,
    durationMillis: Int = 1_350,
): ShimmerBrush {
    val transition = rememberInfiniteTransition(label = label)
    val xOffset = transition.animateFloat(
        initialValue = startOffset,
        targetValue = endOffset,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "$label-offset",
    )

    return remember(
        baseColor,
        highlightColor,
        baseAlpha,
        highlightAlpha,
        shimmerWidth,
        verticalOffset,
        xOffset,
    ) {
        val base = baseColor.copy(alpha = baseAlpha)
        val gradient = Brush.linearGradient(
            0f to base,
            0.38f to base,
            0.5f to highlightColor.copy(alpha = highlightAlpha),
            0.62f to base,
            1f to base,
            start = Offset.Zero,
            end = Offset(shimmerWidth, verticalOffset),
        )
        ShimmerBrush(gradient, xOffset)
    }
}

class ShimmerBrush internal constructor(
    internal val gradient: Brush,
    internal val offset: State<Float>,
)

@Composable
fun ShimmerSkeletonBox(
    brush: ShimmerBrush,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = LostFilmShapes.Medium,
    baseColor: Color = BackgroundSurface.copy(alpha = 0.46f),
    borderColor: Color = Color.Transparent,
) {
    SkeletonBox(
        modifier,
        shape,
        baseColor,
        borderColor,
        Modifier.drawBehind {
            val x = brush.offset.value
            translate(left = x) {
                drawRect(brush.gradient, topLeft = Offset(-x, 0f), size = size)
            }
        },
    )
}

@Composable
fun ShimmerSkeletonBox(
    brush: Brush,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = LostFilmShapes.Medium,
    baseColor: Color = BackgroundSurface.copy(alpha = 0.46f),
    borderColor: Color = Color.Transparent,
) {
    SkeletonBox(modifier, shape, baseColor, borderColor, Modifier.background(brush))
}

@Composable
private fun SkeletonBox(
    modifier: Modifier,
    shape: RoundedCornerShape,
    baseColor: Color,
    borderColor: Color,
    fill: Modifier,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(baseColor)
            .then(fill)
            .then(
                if (borderColor == Color.Transparent) {
                    Modifier
                } else {
                    Modifier.border(PanelBorderWidth, borderColor, shape)
                },
            ),
    )
}
