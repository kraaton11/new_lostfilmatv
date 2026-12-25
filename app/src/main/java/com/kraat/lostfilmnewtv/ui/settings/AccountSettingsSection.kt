package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import com.kraat.lostfilmnewtv.R

@Composable
internal fun AccountSettingsSection(
    isAuthenticated: Boolean,
    onAuthClick: () -> Unit,
    accountSummary: String,
    railRequester: FocusRequester,
    contentRequesters: Map<String, FocusRequester>,
    onActionFocused: (SettingsFocusTarget) -> Unit,
) {
    var confirm by remember { mutableStateOf(false) }
    if (confirm) {
        SettingsConfirmation(
            stringResource(R.string.settings_sign_out_prompt),
            stringResource(R.string.auth_sign_out),
            { confirm = false },
            onAuthClick,
        )
    }
    SettingsOptionsSection {
        SettingsGroupLabel(stringResource(R.string.settings_account_title))
        SettingsOptionGroup {
            SettingsRowButton(
                title = stringResource(R.string.settings_account_status_prefix, accountSummary),
                value = stringResource(
                    if (isAuthenticated) R.string.auth_sign_out else R.string.action_sign_in,
                ),
                onClick = { if (isAuthenticated) confirm = true else onAuthClick() },
                tag = SettingsFocusTarget.AccountAuth.toTag(),
                onFocused = { onActionFocused(SettingsFocusTarget.AccountAuth) },
                modifier = Modifier
                    .focusRequester(
                        contentRequesters.getValue(SettingsFocusTarget.AccountAuth.toTag()),
                    )
                    .focusProperties {
                        left = railRequester
                        up = FocusRequester.Cancel
                        down = FocusRequester.Default
                    },
            )
        }
    }
}
