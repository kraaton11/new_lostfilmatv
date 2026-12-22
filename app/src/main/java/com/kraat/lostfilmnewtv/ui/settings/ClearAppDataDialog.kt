package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.components.TvDialog
import com.kraat.lostfilmnewtv.ui.components.tvPanelSurface
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

@Composable
internal fun ClearAppDataDialog(onConfirm: () -> Boolean, onDismiss: () -> Unit) {
    TvDialog(onDismissRequest = onDismiss) {
        val cancel = remember { FocusRequester() }
        var failed by remember { mutableStateOf(false) }
        LaunchedEffect(failed) { requestFocusWhenReady(cancel) }
        Column(
            modifier = Modifier.width(400.dp).tvPanelSurface(gradient = true).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.settings_clear_app_data_title),
                color = TextPrimary,
                style = LostFilmTypography.PanelTitle,
            )
            Text(
                stringResource(
                    if (failed) {
                        R.string.settings_clear_app_data_failed
                    } else {
                        R.string.settings_clear_app_data_warning
                    },
                ),
                color = TextPrimary,
            )
            SettingsRowButton(
                title = stringResource(
                    if (failed) R.string.action_close else R.string.action_cancel,
                ),
                value = "",
                onClick = onDismiss,
                tag = "clear-app-data-cancel",
                modifier = Modifier.focusRequester(cancel),
            )
            if (!failed) {
                SettingsRowButton(
                    title = stringResource(R.string.settings_clear_app_data_confirm),
                    value = "",
                    onClick = {
                        if (onConfirm()) onDismiss() else failed = true
                    },
                    tag = "clear-app-data-confirm",
                )
            }
        }
    }
}
