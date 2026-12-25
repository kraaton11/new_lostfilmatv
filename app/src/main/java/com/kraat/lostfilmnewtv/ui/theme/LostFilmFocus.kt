package com.kraat.lostfilmnewtv.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.dp

internal object LostFilmFocus {
    val Width = 2.dp
    const val ROW_SCALE = 1.015f
    const val ACTION_SCALE = 1.04f

    val Bouncy = spring<Float>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMedium,
    )
    val Steady = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium,
    )

    fun borderWidth(focused: Boolean) = if (focused) Width else PanelBorderWidth
}
