package com.kraat.lostfilmnewtv.ui.details

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentBlue
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGold
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGoldFocus
import com.kraat.lostfilmnewtv.ui.theme.DetailsBorderDefault
import com.kraat.lostfilmnewtv.ui.theme.DetailsSurfaceSoft
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextMuted
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmFocus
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
    isHighlighted: Boolean = false,
    actionType: DetailsStageActionType = DetailsStageActionType.NONE,
    onFocusedChange: (Boolean) -> Unit = {},
) {
    var isFocused by remember { mutableStateOf(false) }
    val highlightedFocus = isFocused && enabled
    val scale by animateFloatAsState(
        targetValue = if (highlightedFocus) LostFilmFocus.ACTION_SCALE else 1f,
        animationSpec = LostFilmFocus.Steady,
        label = "buttonScale",
    )

    val background = when {
        !enabled -> DetailsSurfaceSoft.copy(alpha = 0.6f)
        highlightedFocus -> DetailsAccentGold
        else -> DetailsSurfaceSoft.copy(alpha = 0.86f)
    }
    val border = when {
        highlightedFocus -> DetailsAccentGoldFocus
        isFocused -> DetailsAccentBlue
        else -> DetailsBorderDefault
    }

    Button(
        onClick = {
            if (enabled) {
                onClick()
            }
        },
        enabled = true,
        shape = LostFilmShapes.Medium,
        contentPadding = PaddingValues(
            horizontal = if (isPrimary) 14.dp else 6.dp,
            vertical = 0.dp,
        ),
        colors = ButtonDefaults.buttonColors(
            containerColor = background,
            disabledContainerColor = DetailsSurfaceSoft.copy(alpha = 0.55f),
        ),
        modifier = modifier
            .actionSemantics(actionType, enabled, isHighlighted)
            .height(DetailsActionHeight)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                if (isPrimary) transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .border(LostFilmFocus.borderWidth(isFocused), border, LostFilmShapes.Medium)
            .onFocusChanged {
                isFocused = it.isFocused
                onFocusedChange(it.isFocused)
            },
    ) {
        StageButtonContent(
            label = label,
            subtitle = subtitle,
            actionType = actionType,
            isPrimary = isPrimary,
            enabled = enabled,
            focused = highlightedFocus,
            highlighted = isHighlighted,
        )
    }
}

private fun Modifier.actionSemantics(
    actionType: DetailsStageActionType,
    enabled: Boolean,
    highlighted: Boolean,
): Modifier = semantics {
    if (!enabled) disabled()
    if (actionType == DetailsStageActionType.TOGGLE_WATCHED) selected = highlighted
}

@Composable
private fun StageButtonContent(
    label: String,
    subtitle: String,
    actionType: DetailsStageActionType,
    isPrimary: Boolean,
    enabled: Boolean,
    focused: Boolean,
    highlighted: Boolean,
) {
    val tint = when {
        !enabled -> DetailsTextMuted
        focused -> LocalLostFilmColors.current.onAccent
        highlighted -> DetailsAccentGold
        else -> TextPrimary
    }
    val isIconOnly = actionType == DetailsStageActionType.OPEN_MORE_ACTIONS
    Row(
        modifier = if (isPrimary || isIconOnly) Modifier.fillMaxWidth() else Modifier,
        horizontalArrangement = when {
            isIconOnly -> Arrangement.Center
            isPrimary -> Arrangement.spacedBy(12.dp)
            else -> Arrangement.spacedBy(6.dp)
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StageButtonIcon(actionType, isPrimary, highlighted, label, tint)
        if (!isIconOnly) {
            val caption = if (actionType == DetailsStageActionType.TOGGLE_WATCHED) {
                stringResource(R.string.details_watched_done)
            } else {
                label
            }
            StageButtonLabel(
                caption = caption,
                subtitle = subtitle,
                tint = tint,
                isPrimary = isPrimary,
                focused = focused,
                modifier = if (isPrimary) Modifier.weight(1f) else Modifier,
            )
        }
    }
}

@Composable
private fun StageButtonLabel(
    caption: String,
    subtitle: String,
    tint: Color,
    isPrimary: Boolean,
    focused: Boolean,
    modifier: Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = caption,
            color = tint,
            fontSize = if (isPrimary) DetailsTypography.primaryAction else DetailsTypography.action,
            fontWeight = FontWeight.SemiBold,
            lineHeight = DetailsTypography.actionLine,
            maxLines = if (isPrimary) 1 else 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (isPrimary && subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                color = if (focused) {
                    LocalLostFilmColors.current.onAccentMuted
                } else {
                    DetailsTextMuted
                },
                fontSize = DetailsTypography.action,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StageButtonIcon(
    actionType: DetailsStageActionType,
    isPrimary: Boolean,
    isHighlighted: Boolean,
    label: String,
    tint: Color,
) {
    val fallbackDescription = stringResource(R.string.details_quality_content_description)
    val modifier = Modifier.size(if (isPrimary) 32.dp else 26.dp).semantics {
        contentDescription = label.ifBlank { fallbackDescription }
    }
    when (actionType) {
        DetailsStageActionType.OPEN_TORRSERVE -> PrimaryPlayIcon(tint, modifier)
        DetailsStageActionType.OPEN_SERIES_GUIDE -> EpisodeListIcon(tint, modifier)
        DetailsStageActionType.TOGGLE_FAVORITE -> HeartIcon(tint, modifier)
        DetailsStageActionType.TOGGLE_WATCHED -> WatchedIcon(tint, isHighlighted, modifier)
        DetailsStageActionType.OPEN_MORE_ACTIONS -> Canvas(modifier) {
            listOf(0.28f, 0.5f, 0.72f).forEach { x ->
                drawCircle(
                    color = tint,
                    radius = size.minDimension * 0.09f,
                    center = Offset(size.width * x, size.height * 0.5f),
                )
            }
        }
        DetailsStageActionType.NONE -> if (isPrimary) {
            PrimaryPlayIcon(tint, modifier)
        } else {
            InfoIcon(tint, modifier)
        }
        else -> InfoIcon(tint, modifier)
    }
}

@Composable
private fun PrimaryPlayIcon(tint: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val triangle = Path().apply {
            moveTo(size.width * 0.23f, size.height * 0.15f)
            lineTo(size.width * 0.23f, size.height * 0.85f)
            lineTo(size.width * 0.86f, size.height * 0.50f)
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
private fun WatchedIcon(tint: Color, checked: Boolean, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = 1.55.dp.toPx()
        drawCircle(
            color = tint.copy(alpha = 0.92f),
            radius = size.minDimension * 0.43f,
            style = Stroke(width = strokeWidth),
        )
        if (!checked) return@Canvas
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
