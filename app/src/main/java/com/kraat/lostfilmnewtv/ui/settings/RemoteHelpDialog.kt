package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.components.TvDialog
import com.kraat.lostfilmnewtv.ui.components.tvPanelSurface
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGoldGlow
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

@Composable
internal fun RemoteHelpDialog(onClose: () -> Unit) {
    TvDialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val close = remember { FocusRequester() }
        LaunchedEffect(Unit) { requestFocusWhenReady(close) }
        Column(
            modifier = Modifier.width(680.dp).tvPanelSurface(gradient = true).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.remote_help_title),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
            )
            val controls = listOf(
                "↑ ↓" to R.string.remote_help_vertical,
                "← →" to R.string.remote_help_horizontal,
                "OK" to R.string.remote_help_select,
                stringResource(R.string.remote_help_hold_ok) to R.string.remote_help_menu,
                stringResource(R.string.remote_help_back) to R.string.remote_help_return,
                stringResource(R.string.remote_help_exit) to R.string.remote_help_quit,
                stringResource(R.string.remote_help_colors) to R.string.remote_help_shortcuts,
                "CH+ / CH−" to R.string.remote_help_channels,
            )
            controls.forEach { (button, action) ->
                Row {
                    Text(
                        button,
                        modifier = Modifier.width(175.dp),
                        color = HomeAccentGoldGlow,
                        fontSize = 15.sp,
                    )
                    Text(stringResource(action), color = TextPrimary, fontSize = 15.sp)
                }
            }
            SettingsRowButton(
                title = stringResource(R.string.action_close),
                value = "",
                onClick = onClose,
                tag = "remote-help-close",
                modifier = Modifier.focusRequester(close),
            )
        }
    }
}
