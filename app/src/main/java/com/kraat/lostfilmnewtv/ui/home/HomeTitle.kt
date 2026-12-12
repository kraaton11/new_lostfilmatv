package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal fun Modifier.loopingTitle(): Modifier = basicMarquee(
    iterations = Int.MAX_VALUE,
    initialDelayMillis = 2_000,
    repeatDelayMillis = 0,
    spacing = MarqueeSpacing(32.dp),
)
