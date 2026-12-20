package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import kotlinx.coroutines.withTimeoutOrNull

internal suspend fun requestFocusWhenReady(
    requester: FocusRequester,
    isCurrent: () -> Boolean = { true },
): Boolean {
    var focusMoved = false
    withTimeoutOrNull(FOCUS_TIMEOUT_MS) {
        while (!focusMoved) {
            withFrameNanos { }
            if (!isCurrent()) return@withTimeoutOrNull
            focusMoved =
                runCatching { requester.requestFocus(FocusDirection.Enter) }.getOrDefault(false)
        }
    }
    return focusMoved
}

private const val FOCUS_TIMEOUT_MS = 1_000L
