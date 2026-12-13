package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
    SettingsOptionsSection {
        SettingsOverviewCard(
            title = stringResource(R.string.settings_account_title),
            subtitle = stringResource(R.string.settings_account_subtitle),
        ) {
            SettingsOverviewValue(
                text = stringResource(R.string.settings_account_status_prefix, accountSummary),
            )
        }
        Column(modifier = Modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SettingsRowButton(
                title = stringResource(R.string.settings_account_row_title),
                description = stringResource(
                    if (isAuthenticated) {
                        R.string.settings_account_sign_out_desc
                    } else {
                        R.string.settings_account_sign_in_desc
                    },
                ),
                value = stringResource(
                    if (isAuthenticated) R.string.auth_sign_out else R.string.action_sign_in,
                ),
                onClick = onAuthClick,
                tag = SettingsFocusTarget.AccountAuth.toTag(),
                onFocused = { onActionFocused(SettingsFocusTarget.AccountAuth) },
                modifier = Modifier
                    .focusRequester(
                        contentRequesters.getValue(SettingsFocusTarget.AccountAuth.toTag()),
                    )
                    .focusProperties {
                        left = railRequester
                        up =
                            contentRequesters.getValue(SettingsFocusTarget.LostFilmHostSave.toTag())
                        down = FocusRequester.Default
                    },
            )
        }
    }
}
