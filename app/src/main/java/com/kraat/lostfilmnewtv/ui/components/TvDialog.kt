package com.kraat.lostfilmnewtv.ui.components

import android.view.ViewTreeObserver
import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.kraat.lostfilmnewtv.MainActivity
import com.kraat.lostfilmnewtv.hideTvSystemBars
import com.kraat.lostfilmnewtv.interceptKeyEvents

@Composable
internal fun TvDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    interceptBackHold: Boolean = true,
    content: @Composable () -> Unit,
) {
    val activity = LocalActivity.current as? MainActivity
    Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(window, activity, interceptBackHold) {
            val removeListener = window?.keepFullscreen()
            // Dialog windows receive remote key events before the Activity window does.
            val restoreCallback = if (interceptBackHold && window != null && activity != null) {
                window.interceptKeyEvents(activity::handleBackHold)
            } else {
                null
            }
            onDispose {
                removeListener?.invoke()
                restoreCallback?.invoke()
            }
        }
        content()
    }
}

private fun Window.keepFullscreen(): () -> Unit {
    hideTvSystemBars()
    val listener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
        if (hasFocus) hideTvSystemBars()
    }
    decorView.viewTreeObserver.addOnWindowFocusChangeListener(listener)
    return {
        val observer = decorView.viewTreeObserver
        if (observer.isAlive) observer.removeOnWindowFocusChangeListener(listener)
    }
}
