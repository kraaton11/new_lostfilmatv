package com.kraat.lostfilmnewtv.ui.components

import androidx.compose.ui.input.key.Key

/** Клавиши подтверждения на ТВ-пульте. */
internal fun Key.isTvActivationKey(): Boolean =
    this == Key.DirectionCenter || this == Key.Enter || this == Key.NumPadEnter
