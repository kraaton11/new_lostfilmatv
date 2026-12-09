package com.kraat.lostfilmnewtv.ui.components

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors

internal enum class RemoteColorKey(val keyCode: Int, private val paletteIndex: Int) {
    Red(KeyEvent.KEYCODE_PROG_RED, 0),
    Green(KeyEvent.KEYCODE_PROG_GREEN, 1),
    Yellow(KeyEvent.KEYCODE_PROG_YELLOW, 2),
    Blue(KeyEvent.KEYCODE_PROG_BLUE, 3),
    ;

    val color: Color
        @Composable get() = LocalLostFilmColors.current.remoteKeyColors[paletteIndex]
}
