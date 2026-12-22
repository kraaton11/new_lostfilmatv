package com.kraat.lostfilmnewtv.ui.details

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.components.PositionBar
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentBlue
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGold
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGoldFocus
import com.kraat.lostfilmnewtv.ui.theme.DetailsBorderDefault
import com.kraat.lostfilmnewtv.ui.theme.DetailsSurfaceCard
import com.kraat.lostfilmnewtv.ui.theme.DetailsSurfaceFocused
import com.kraat.lostfilmnewtv.ui.theme.DetailsSurfaceSoft
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextMuted
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

@Composable
internal fun StageButton(
    label: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isPrimary: Boolean = false,
    isSecondary: Boolean = false,
    isHighlighted: Boolean = false,
    actionType: DetailsStageActionType = DetailsStageActionType.NONE,
    qualityLabel: String? = null,
    fraction: Float? = null,
    onFocusedChange: (Boolean) -> Unit = {},
) {
    var isFocused by remember { mutableStateOf(false) }
    val isInteractionEnabled = enabled
    val scale by animateFloatAsState(
        targetValue = if (isFocused && isInteractionEnabled) 1.04f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "buttonScale",
    )

    val background = when {
        !enabled -> DetailsSurfaceSoft.copy(alpha = 0.6f)
        isPrimary -> DetailsAccentGold
        isFocused -> DetailsSurfaceFocused
        isSecondary -> DetailsSurfaceSoft
        else -> DetailsSurfaceCard
    }
    val border = when {
        isPrimary && isFocused -> DetailsAccentGoldFocus
        isPrimary -> DetailsAccentGold
        isHighlighted && isFocused -> DetailsAccentGoldFocus
        isFocused -> DetailsAccentBlue
        isHighlighted -> Color.Transparent
        else -> DetailsBorderDefault
    }
    val textColor = when {
        isPrimary -> LocalLostFilmColors.current.onAccent
        isHighlighted -> DetailsAccentGold
        else -> TextPrimary
    }
    val subtitleColor = when {
        isPrimary -> LocalLostFilmColors.current.onAccentMuted
        isHighlighted -> DetailsAccentGoldFocus
        else -> DetailsTextMuted
    }
    val isIconOnly = !isPrimary && label.isBlank() && subtitle.isBlank()

    Button(
        onClick = {
            if (isInteractionEnabled) {
                onClick()
            }
        },
        enabled = true,
        shape = LostFilmShapes.Medium,
        contentPadding = PaddingValues(
            horizontal = if (isPrimary) 16.dp else 10.dp,
            vertical = 0.dp,
        ),
        colors = ButtonDefaults.buttonColors(
            containerColor = background,
            disabledContainerColor = DetailsSurfaceSoft.copy(alpha = 0.55f),
        ),
        modifier = modifier
            .semantics {
                if (!enabled) disabled()
                if (actionType == DetailsStageActionType.TOGGLE_WATCHED) selected = isHighlighted
            }
            .height(if (isPrimary) 56.dp else 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                if (isPrimary) transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .border(if (isFocused) 2.dp else 1.dp, border, LostFilmShapes.Medium)
            .onFocusChanged {
                isFocused = it.isFocused
                onFocusedChange(it.isFocused)
            },
    ) {
        Row(
            modifier = if (isPrimary || isIconOnly) Modifier.fillMaxWidth() else Modifier,
            horizontalArrangement = when {
                isIconOnly -> Arrangement.Center
                isPrimary -> Arrangement.spacedBy(12.dp)
                else -> Arrangement.spacedBy(6.dp)
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StageButtonIcon(
                actionType = actionType,
                isPrimary = isPrimary,
                label = label,
                tint = if (enabled) textColor else DetailsTextMuted,
            )
            if (!isIconOnly) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(if (isPrimary) 1.dp else 0.dp),
                    modifier = if (isPrimary) Modifier.weight(1f) else Modifier,
                ) {
                    Text(
                        text = label,
                        color = if (enabled) textColor else DetailsTextMuted,
                        fontSize = if (isPrimary) {
                            DetailsTypography.primaryAction
                        } else {
                            DetailsTypography.action
                        },
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = DetailsTypography.actionLine,
                        maxLines = if (isPrimary) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (fraction != null) PositionBar(fraction, color = textColor)
                    if (isPrimary && qualityLabel == null && subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            color = if (enabled) {
                                subtitleColor
                            } else {
                                DetailsTextMuted.copy(
                                    alpha = 0.8f,
                                )
                            },
                            fontSize = DetailsTypography.action,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (isPrimary && !qualityLabel.isNullOrBlank()) {
                Text(
                    text = qualityLabel,
                    color = subtitleColor,
                    fontSize = DetailsTypography.action,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .widthIn(max = 92.dp)
                        .background(
                            LocalLostFilmColors.current.onAccent.copy(alpha = 0.12f),
                            LostFilmShapes.Small,
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun StageButtonIcon(
    actionType: DetailsStageActionType,
    isPrimary: Boolean,
    label: String,
    tint: Color,
) {
    val fallbackDescription = stringResource(R.string.details_quality_content_description)
    val modifier = Modifier.size(if (isPrimary) 32.dp else 18.dp).semantics {
        contentDescription = label.ifBlank { fallbackDescription }
    }
    if (isPrimary && actionType != DetailsStageActionType.OPEN_AUTH) {
        PrimaryPlayIcon(tint = DetailsAccentGold, modifier = modifier)
    } else {
        when (actionType) {
            DetailsStageActionType.OPEN_SERIES_OVERVIEW -> InfoIcon(
                tint = tint,
                modifier = modifier,
            )
            DetailsStageActionType.OPEN_MOVIE_OVERVIEW -> InfoIcon(tint = tint, modifier = modifier)
            DetailsStageActionType.OPEN_SERIES_GUIDE -> EpisodeListIcon(
                tint = tint,
                modifier = modifier,
            )
            DetailsStageActionType.TOGGLE_FAVORITE -> HeartIcon(tint = tint, modifier = modifier)
            DetailsStageActionType.TOGGLE_WATCHED -> WatchedIcon(tint = tint, modifier = modifier)
            DetailsStageActionType.OPEN_TORRSERVE -> PrimaryPlayIcon(
                tint = tint,
                modifier = modifier,
            )
            DetailsStageActionType.OPEN_MORE_ACTIONS -> MoreIcon(tint = tint, modifier = modifier)
            else -> InfoIcon(tint = tint, modifier = modifier)
        }
    }
}

@Composable
private fun PrimaryPlayIcon(tint: Color, modifier: Modifier) {
    val circleColor = LocalLostFilmColors.current.onAccent.copy(alpha = 0.92f)
    Canvas(modifier = modifier) {
        val radius = size.minDimension / 2f
        drawCircle(color = circleColor, radius = radius)
        val triangle = Path().apply {
            moveTo(size.width * 0.43f, size.height * 0.33f)
            lineTo(size.width * 0.43f, size.height * 0.67f)
            lineTo(size.width * 0.68f, size.height * 0.50f)
            close()
        }
        drawPath(path = triangle, color = tint)
    }
}

@Composable
private fun InfoIcon(tint: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = 1.55.dp.toPx()
        drawCircle(
            color = tint.copy(alpha = 0.92f),
            radius = size.minDimension * 0.43f,
            style = Stroke(width = strokeWidth),
        )
        drawCircle(
            color = tint.copy(alpha = 0.96f),
            radius = 1.15.dp.toPx(),
            center = Offset(size.width * 0.50f, size.height * 0.34f),
        )
        drawLine(
            color = tint.copy(alpha = 0.96f),
            start = Offset(size.width * 0.50f, size.height * 0.45f),
            end = Offset(size.width * 0.50f, size.height * 0.66f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun EpisodeListIcon(tint: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = 1.45.dp.toPx()
        drawRoundRect(
            color = tint.copy(alpha = 0.9f),
            topLeft = Offset(size.width * 0.18f, size.height * 0.18f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.64f, size.height * 0.64f),
            cornerRadius = CornerRadius(2.8.dp.toPx(), 2.8.dp.toPx()),
            style = Stroke(width = strokeWidth),
        )
        val rows = listOf(0.38f, 0.50f, 0.62f)
        rows.forEach { yFactor ->
            val y = size.height * yFactor
            drawCircle(
                color = tint.copy(alpha = 0.95f),
                radius = 0.85.dp.toPx(),
                center = Offset(size.width * 0.36f, y),
            )
            drawLine(
                color = tint.copy(alpha = 0.95f),
                start = Offset(size.width * 0.45f, y),
                end = Offset(size.width * 0.64f, y),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun HeartIcon(tint: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = 1.65.dp.toPx()
        val path = Path().apply {
            moveTo(size.width * 0.50f, size.height * 0.76f)
            cubicTo(
                size.width * 0.19f,
                size.height * 0.54f,
                size.width * 0.15f,
                size.height * 0.37f,
                size.width * 0.26f,
                size.height * 0.27f,
            )
            cubicTo(
                size.width * 0.36f,
                size.height * 0.18f,
                size.width * 0.47f,
                size.height * 0.24f,
                size.width * 0.50f,
                size.height * 0.34f,
            )
            cubicTo(
                size.width * 0.53f,
                size.height * 0.24f,
                size.width * 0.64f,
                size.height * 0.18f,
                size.width * 0.74f,
                size.height * 0.27f,
            )
            cubicTo(
                size.width * 0.85f,
                size.height * 0.37f,
                size.width * 0.81f,
                size.height * 0.54f,
                size.width * 0.50f,
                size.height * 0.76f,
            )
        }
        drawPath(
            path = path,
            color = tint.copy(alpha = 0.95f),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
private fun WatchedIcon(tint: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = 1.55.dp.toPx()
        drawCircle(
            color = tint.copy(alpha = 0.92f),
            radius = size.minDimension * 0.43f,
            style = Stroke(width = strokeWidth),
        )
        val path = Path().apply {
            moveTo(size.width * 0.32f, size.height * 0.51f)
            lineTo(size.width * 0.45f, size.height * 0.64f)
            lineTo(size.width * 0.70f, size.height * 0.36f)
        }
        drawPath(
            path = path,
            color = tint.copy(alpha = 0.96f),
            style = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
private fun MoreIcon(tint: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val radius = size.minDimension * 0.09f
        val centerY = size.height * 0.5f
        listOf(0.28f, 0.5f, 0.72f).forEach { centerX ->
            drawCircle(
                color = tint,
                radius = radius,
                center = Offset(size.width * centerX, centerY),
            )
        }
    }
}
