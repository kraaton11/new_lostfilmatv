package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
internal fun HeaderVectorIcon(icon: HeaderActionIcon, color: Color) {
    when (icon) {
        HeaderActionIcon.Resume -> androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
            drawPath(
                androidx.compose.ui.graphics.Path().apply {
                    moveTo(size.width * 0.26f, size.height * 0.14f)
                    lineTo(size.width * 0.87f, size.height * 0.5f)
                    lineTo(size.width * 0.26f, size.height * 0.86f)
                    close()
                },
                color,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = 2.1f,
                    join = androidx.compose.ui.graphics.StrokeJoin.Round,
                ),
            )
        }
        HeaderActionIcon.Search -> SearchIcon(color = color)
        HeaderActionIcon.Calendar -> CalendarIcon(color = color)
        HeaderActionIcon.History -> HistoryIcon(color = color)
        HeaderActionIcon.SignIn -> SignInIcon(color = color)
        HeaderActionIcon.Refresh -> RefreshIcon(color = color)
        HeaderActionIcon.Filters -> FiltersIcon(color, Modifier.size(24.dp))
        HeaderActionIcon.Settings -> SettingsLineIcon(color = color)
        HeaderActionIcon.MenuCollapse -> MenuVisibilityIcon(color = color, collapsed = false)
        HeaderActionIcon.MenuExpand -> MenuVisibilityIcon(color = color, collapsed = true)
    }
}

@Composable
internal fun HeaderModeIcon(mode: HomeFeedMode, color: Color) {
    when (mode) {
        HomeFeedMode.AllNew -> SparklesIcon(color = color)
        HomeFeedMode.Favorites -> HeartIcon(color = color)
        HomeFeedMode.Movies -> ClapperIcon(color = color)
        HomeFeedMode.Series -> TvIcon(color = color)
    }
}

@Composable
private fun SparklesIcon(color: Color) {
    androidx.compose.foundation.Canvas(modifier = Modifier.size(24.dp)) {
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
            width = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round,
        )
        val main = androidx.compose.ui.graphics.Path().apply {
            moveTo(size.width * 0.33f, size.height * 0.16f)
            cubicTo(
                size.width * 0.35f,
                size.height * 0.38f,
                size.width * 0.41f,
                size.height * 0.46f,
                size.width * 0.63f,
                size.height * 0.50f,
            )
            cubicTo(
                size.width * 0.41f,
                size.height * 0.54f,
                size.width * 0.35f,
                size.height * 0.62f,
                size.width * 0.33f,
                size.height * 0.84f,
            )
            cubicTo(
                size.width * 0.31f,
                size.height * 0.62f,
                size.width * 0.25f,
                size.height * 0.54f,
                size.width * 0.03f,
                size.height * 0.50f,
            )
            cubicTo(
                size.width * 0.25f,
                size.height * 0.46f,
                size.width * 0.31f,
                size.height * 0.38f,
                size.width * 0.33f,
                size.height * 0.16f,
            )
        }
        drawPath(path = main, color = color, style = stroke)
        drawLine(
            color = color,
            start = Offset(size.width * 0.72f, size.height * 0.16f),
            end = Offset(size.width * 0.72f, size.height * 0.32f),
            strokeWidth = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(size.width * 0.64f, size.height * 0.24f),
            end = Offset(size.width * 0.80f, size.height * 0.24f),
            strokeWidth = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

@Composable
private fun HeartIcon(color: Color) {
    androidx.compose.foundation.Canvas(modifier = Modifier.size(24.dp)) {
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
            width = 2.1f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round,
        )
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(size.width * 0.50f, size.height * 0.80f)
            cubicTo(
                size.width * 0.23f,
                size.height * 0.64f,
                size.width * 0.13f,
                size.height * 0.46f,
                size.width * 0.18f,
                size.height * 0.31f,
            )
            cubicTo(
                size.width * 0.24f,
                size.height * 0.13f,
                size.width * 0.46f,
                size.height * 0.13f,
                size.width * 0.50f,
                size.height * 0.34f,
            )
            cubicTo(
                size.width * 0.54f,
                size.height * 0.13f,
                size.width * 0.76f,
                size.height * 0.13f,
                size.width * 0.82f,
                size.height * 0.31f,
            )
            cubicTo(
                size.width * 0.87f,
                size.height * 0.46f,
                size.width * 0.77f,
                size.height * 0.64f,
                size.width * 0.50f,
                size.height * 0.80f,
            )
        }
        drawPath(path = path, color = color, style = stroke)
    }
}

@Composable
private fun ClapperIcon(color: Color) {
    androidx.compose.foundation.Canvas(modifier = Modifier.size(24.dp)) {
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
            width = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round,
        )
        val left = size.width * 0.18f
        val top = size.height * 0.38f
        val right = size.width * 0.82f
        val bottom = size.height * 0.78f
        drawRoundRect(
            color = color,
            topLeft = Offset(left, top),
            size = androidx.compose.ui.geometry.Size(right - left, bottom - top),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f, 3f),
            style = stroke,
        )
        drawLine(
            color,
            Offset(left, top),
            Offset(right, size.height * 0.25f),
            strokeWidth = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            color,
            Offset(size.width * 0.34f, size.height * 0.35f),
            Offset(
                size.width * 0.45f,
                size.height * 0.30f,
            ),
            strokeWidth = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            color,
            Offset(size.width * 0.58f, size.height * 0.30f),
            Offset(
                size.width * 0.70f,
                size.height * 0.27f,
            ),
            strokeWidth = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            color,
            Offset(left, size.height * 0.51f),
            Offset(right, size.height * 0.51f),
            strokeWidth = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

@Composable
private fun TvIcon(color: Color) {
    androidx.compose.foundation.Canvas(modifier = Modifier.size(24.dp)) {
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
            width = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round,
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.18f, size.height * 0.30f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.64f, size.height * 0.42f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f, 3f),
            style = stroke,
        )
        drawLine(
            color,
            Offset(size.width * 0.35f, size.height * 0.84f),
            Offset(
                size.width * 0.65f,
                size.height * 0.84f,
            ),
            strokeWidth = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            color,
            Offset(size.width * 0.50f, size.height * 0.72f),
            Offset(
                size.width * 0.50f,
                size.height * 0.84f,
            ),
            strokeWidth = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            color,
            Offset(size.width * 0.38f, size.height * 0.22f),
            Offset(
                size.width * 0.50f,
                size.height * 0.30f,
            ),
            strokeWidth = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            color,
            Offset(size.width * 0.62f, size.height * 0.22f),
            Offset(
                size.width * 0.50f,
                size.height * 0.30f,
            ),
            strokeWidth = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

@Composable
private fun SearchIcon(color: Color) {
    androidx.compose.foundation.Canvas(modifier = Modifier.size(24.dp)) {
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.1f)
        drawCircle(
            color = color,
            radius = size.minDimension * 0.25f,
            center = Offset(size.width * 0.42f, size.height * 0.42f),
            style = stroke,
        )
        drawLine(
            color = color,
            start = Offset(size.width * 0.61f, size.height * 0.61f),
            end = Offset(size.width * 0.83f, size.height * 0.83f),
            strokeWidth = 2.1f,
        )
    }
}

@Composable
private fun MenuVisibilityIcon(color: Color, collapsed: Boolean) {
    androidx.compose.foundation.Canvas(modifier = Modifier.size(24.dp)) {
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
            width = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round,
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.16f, size.height * 0.20f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.68f, size.height * 0.60f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f, 3f),
            style = stroke,
        )
        drawLine(
            color = color,
            start = Offset(size.width * 0.36f, size.height * 0.20f),
            end = Offset(size.width * 0.36f, size.height * 0.80f),
            strokeWidth = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        val arrowX = if (collapsed) size.width * 0.64f else size.width * 0.54f
        val direction = if (collapsed) 1f else -1f
        drawLine(
            color = color,
            start = Offset(arrowX - direction * size.width * 0.08f, size.height * 0.40f),
            end = Offset(arrowX + direction * size.width * 0.04f, size.height * 0.50f),
            strokeWidth = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(arrowX - direction * size.width * 0.08f, size.height * 0.60f),
            end = Offset(arrowX + direction * size.width * 0.04f, size.height * 0.50f),
            strokeWidth = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

@Composable
private fun SignInIcon(color: Color) {
    androidx.compose.foundation.Canvas(modifier = Modifier.size(24.dp)) {
        val stroke = 2.dp.toPx()
        val door = androidx.compose.ui.graphics.Path().apply {
            moveTo(size.width * 0.5f, size.height * 0.14f)
            lineTo(size.width * 0.86f, size.height * 0.14f)
            lineTo(size.width * 0.86f, size.height * 0.86f)
            lineTo(size.width * 0.5f, size.height * 0.86f)
        }
        drawPath(door, color, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
        val tip = Offset(size.width * 0.6f, center.y)
        drawLine(color, Offset(size.width * 0.1f, center.y), tip, stroke)
        drawLine(color, Offset(size.width * 0.39f, size.height * 0.29f), tip, stroke)
        drawLine(color, Offset(size.width * 0.39f, size.height * 0.71f), tip, stroke)
    }
}

@Composable
private fun HistoryIcon(color: Color) {
    androidx.compose.foundation.Canvas(modifier = Modifier.size(24.dp)) {
        val stroke = 2.1f
        drawCircle(
            color = color,
            radius = size.minDimension * 0.34f,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke),
        )
        drawLine(color, Offset(center.x, size.height * 0.28f), center, stroke)
        drawLine(color, center, Offset(size.width * 0.65f, size.height * 0.59f), stroke)
    }
}

@Composable
private fun CalendarIcon(color: Color) {
    androidx.compose.foundation.Canvas(modifier = Modifier.size(24.dp)) {
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.1f)
        val left = size.width * 0.18f
        val top = size.height * 0.22f
        val right = size.width * 0.82f
        val bottom = size.height * 0.82f
        drawRoundRect(
            color = color,
            topLeft = Offset(left, top),
            size = androidx.compose.ui.geometry.Size(right - left, bottom - top),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f, 2f),
            style = stroke,
        )
        drawLine(
            color = color,
            start = Offset(left, size.height * 0.40f),
            end = Offset(right, size.height * 0.40f),
            strokeWidth = 2.1f,
        )
        drawLine(
            color = color,
            start = Offset(size.width * 0.34f, size.height * 0.14f),
            end = Offset(size.width * 0.34f, size.height * 0.28f),
            strokeWidth = 2.1f,
        )
        drawLine(
            color = color,
            start = Offset(size.width * 0.66f, size.height * 0.14f),
            end = Offset(size.width * 0.66f, size.height * 0.28f),
            strokeWidth = 2.1f,
        )
    }
}

@Composable
private fun RefreshIcon(color: Color) {
    androidx.compose.foundation.Canvas(modifier = Modifier.size(24.dp)) {
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
            width = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round,
        )
        val arcSize = androidx.compose.ui.geometry.Size(size.width * 0.66f, size.height * 0.66f)
        val arcTopLeft = Offset(size.width * 0.17f, size.height * 0.17f)
        drawArc(
            color = color,
            startAngle = 205f,
            sweepAngle = 205f,
            useCenter = false,
            topLeft = arcTopLeft,
            size = arcSize,
            style = stroke,
        )
        drawLine(
            color = color,
            start = Offset(size.width * 0.76f, size.height * 0.19f),
            end = Offset(size.width * 0.76f, size.height * 0.36f),
            strokeWidth = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(size.width * 0.76f, size.height * 0.19f),
            end = Offset(size.width * 0.58f, size.height * 0.19f),
            strokeWidth = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawArc(
            color = color,
            startAngle = 25f,
            sweepAngle = 205f,
            useCenter = false,
            topLeft = arcTopLeft,
            size = arcSize,
            style = stroke,
        )
        drawLine(
            color = color,
            start = Offset(size.width * 0.24f, size.height * 0.81f),
            end = Offset(size.width * 0.24f, size.height * 0.64f),
            strokeWidth = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(size.width * 0.24f, size.height * 0.81f),
            end = Offset(size.width * 0.42f, size.height * 0.81f),
            strokeWidth = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

@Composable
private fun SettingsLineIcon(color: Color) {
    androidx.compose.foundation.Canvas(modifier = Modifier.size(24.dp)) {
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
            width = 2.0f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round,
        )
        val cx = size.width * 0.50f
        val cy = size.height * 0.50f
        val teeth = 8
        val inner = size.minDimension * 0.31f
        val outer = size.minDimension * 0.42f
        val toothHalfAngle = Math.PI / 18.0
        val gapHalfAngle = Math.PI / teeth - toothHalfAngle
        val gear = androidx.compose.ui.graphics.Path()
        for (index in 0 until teeth) {
            val center = -Math.PI / 2.0 + index * 2.0 * Math.PI / teeth
            val points = listOf(
                center - gapHalfAngle to inner,
                center - toothHalfAngle to outer,
                center + toothHalfAngle to outer,
                center + gapHalfAngle to inner,
            )
            points.forEach { (angle, radius) ->
                val point = Offset(
                    x = cx + kotlin.math.cos(angle).toFloat() * radius,
                    y = cy + kotlin.math.sin(angle).toFloat() * radius,
                )
                if (index == 0 && angle == points.first().first) {
                    gear.moveTo(point.x, point.y)
                } else {
                    gear.lineTo(point.x, point.y)
                }
            }
        }
        gear.close()
        drawPath(path = gear, color = color, style = stroke)
        drawCircle(
            color = color,
            radius = size.minDimension * 0.14f,
            center = Offset(cx, cy),
            style = stroke,
        )
    }
}

@Composable
internal fun FiltersIcon(color: Color, modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val unit = size.minDimension / 24f
        listOf(15f, 8f, 14f).forEachIndexed { index, x ->
            val y = (5 + index * 7) * unit
            val center = Offset(x * unit, y)
            val gap = Offset(2 * unit, 0f)
            drawLine(color, Offset(unit, y), center - gap, 1.6f * unit)
            drawLine(color, center + gap, Offset(23 * unit, y), 1.6f * unit)
            drawCircle(
                color,
                2 * unit,
                center,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    1.5f * unit,
                ),
            )
        }
    }
}
