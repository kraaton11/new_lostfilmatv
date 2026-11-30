package com.kraat.lostfilmnewtv.ui.components

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.kraat.lostfilmnewtv.MainActivity
import com.kraat.lostfilmnewtv.interceptKeyEvents

@Composable
internal fun TvDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit,
) {
    val activity = LocalActivity.current as? MainActivity
    Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(window, activity) {
            // Dialog windows receive remote key events before the Activity window does.
            val restoreCallback = if (window != null && activity != null) {
                window.interceptKeyEvents(activity::handleBackHold)
            } else {
                null
            }
            onDispose { restoreCallback?.invoke() }
        }
        content()
    }
}
