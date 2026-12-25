package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.Text
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.components.TvDialog
import com.kraat.lostfilmnewtv.ui.components.TvDialogPanel
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGoldGlow
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

@Composable
internal fun RemoteHelpDialog(onClose: () -> Unit) {
    TvDialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val close = remember { FocusRequester() }
        LaunchedEffect(Unit) { requestFocusWhenReady(close) }
        TvDialogPanel(
            title = stringResource(R.string.remote_help_title),
            width = 680.dp,
            padding = 14.dp,
        ) {
            val controls = listOf(
                stringResource(R.string.settings_title) to R.string.settings_help_nav,
                stringResource(R.string.settings_hint_edit) to R.string.settings_help_input,
                "↑ ↓" to R.string.remote_help_vertical,
                "← →" to R.string.remote_help_horizontal,
                "OK" to R.string.remote_help_select,
                stringResource(R.string.remote_help_hold_ok) to R.string.remote_help_menu,
                stringResource(R.string.remote_help_back) to R.string.remote_help_return,
                stringResource(R.string.remote_help_exit) to R.string.remote_help_quit,
                stringResource(R.string.remote_help_colors) to R.string.remote_help_shortcuts,
                "CH+ / CH−" to R.string.remote_help_channels,
            )
            val instructionStyle =
                LocalTextStyle.current.merge(LostFilmTypography.RemoteInstruction)
            controls.forEach { (button, action) ->
                Row {
                    Text(
                        button,
                        modifier = Modifier.width(175.dp),
                        color = HomeAccentGoldGlow,
                        style = instructionStyle,
                    )
                    Text(
                        stringResource(action),
                        color = TextPrimary,
                        style = instructionStyle,
                    )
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
