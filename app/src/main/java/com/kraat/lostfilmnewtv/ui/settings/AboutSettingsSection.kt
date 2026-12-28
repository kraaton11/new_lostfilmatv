package com.kraat.lostfilmnewtv.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.kraat.lostfilmnewtv.BuildConfig
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.components.TvErrorPanel

@Suppress("LongParameterList", "LongMethod")
@Composable
internal fun AboutSettingsSection(
    cacheClearState: CacheClearState,
    diagnosticsState: DiagnosticsState,
    onClearCache: () -> Unit,
    onClearAppData: () -> Boolean,
    onSendDiagnostics: () -> Unit,
    railRequester: FocusRequester,
    contentRequesters: Map<String, FocusRequester>,
    onActionFocused: (SettingsFocusTarget) -> Unit,
) {
    var showHelp by rememberSaveable { mutableStateOf(false) }
    if (showHelp) {
        RemoteHelpDialog(onClose = { showHelp = false })
    }
    var confirmReset by remember { mutableStateOf(false) }
    if (confirmReset) {
        ClearAppDataDialog(onConfirm = onClearAppData, onDismiss = { confirmReset = false })
    }
    SettingsOptionsSection {
        val context = LocalContext.current
        SettingsOverviewCard(
            subtitle = stringResource(R.string.settings_about_subtitle),
        ) {
            SettingsOverviewValue(
                text = stringResource(
                    R.string.settings_about_version,
                    BuildConfig.VERSION_NAME,
                    BuildConfig.VERSION_CODE,
                ),
            )
        }
        SettingsOptionGroup {
            val helpTag = SettingsFocusTarget.RemoteHelp.toTag()
            val clearCacheTag = SettingsFocusTarget.ClearCache.toTag()
            val resetTag = SettingsFocusTarget.ClearAppData.toTag()
            val diagnosticsTag = SettingsFocusTarget.Diagnostics.toTag()
            val gitHubTag = SettingsFocusTarget.AboutGitHubLink.toTag()
            val telegramTag = SettingsFocusTarget.AboutTelegramLink.toTag()
            SettingsRowButton(
                title = stringResource(R.string.remote_help_title),
                description = stringResource(R.string.remote_help_description),
                value = stringResource(R.string.action_open),
                onClick = { showHelp = true },
                tag = helpTag,
                onFocused = { onActionFocused(SettingsFocusTarget.RemoteHelp) },
                modifier = Modifier
                    .focusRequester(contentRequesters.getValue(helpTag))
                    .focusProperties {
                        left = railRequester
                        up = railRequester
                        down = contentRequesters.getValue(diagnosticsTag)
                    },
            )
            ActionError(
                diagnosticsState == DiagnosticsState.FAILED,
                R.string.settings_send_diagnostics_failed,
            )
            SettingsRowButton(
                title = stringResource(R.string.settings_send_diagnostics_title),
                description = when (diagnosticsState) {
                    DiagnosticsState.IDLE -> stringResource(
                        R.string.settings_send_diagnostics_idle_desc,
                    )
                    DiagnosticsState.COLLECTING -> stringResource(
                        R.string.settings_send_diagnostics_collecting,
                    )
                    DiagnosticsState.READY -> stringResource(
                        R.string.settings_send_diagnostics_ready_desc,
                    )
                    DiagnosticsState.FAILED -> null
                },
                value = stringResource(R.string.settings_send_diagnostics_action),
                onClick = onSendDiagnostics,
                tag = diagnosticsTag,
                onFocused = { onActionFocused(SettingsFocusTarget.Diagnostics) },
                modifier = Modifier
                    .focusRequester(contentRequesters.getValue(diagnosticsTag))
                    .focusProperties {
                        left = railRequester
                        up = contentRequesters.getValue(helpTag)
                        down = contentRequesters.getValue(gitHubTag)
                    },
            )
            SettingsGroupLabel(stringResource(R.string.settings_project_links))
            SettingsRowButton(
                title = stringResource(R.string.settings_about_source_code),
                description = stringResource(R.string.settings_about_repo_desc),
                value = stringResource(R.string.action_open),
                onClick = {
                    context.startActivity(
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://github.com/${BuildConfig.GITHUB_REPOSITORY}"),
                        ).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        },
                    )
                },
                tag = gitHubTag,
                onFocused = { onActionFocused(SettingsFocusTarget.AboutGitHubLink) },
                modifier = Modifier
                    .focusRequester(contentRequesters.getValue(gitHubTag))
                    .focusProperties {
                        left = railRequester
                        up = contentRequesters.getValue(diagnosticsTag)
                        down = contentRequesters.getValue(telegramTag)
                    },
            )
            SettingsRowButton(
                title = stringResource(R.string.settings_about_telegram),
                description = "t.me/lostfilmatv_new",
                value = stringResource(R.string.action_open),
                onClick = {
                    context.startActivity(
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://t.me/lostfilmatv_new"),
                        ).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        },
                    )
                },
                tag = telegramTag,
                onFocused = { onActionFocused(SettingsFocusTarget.AboutTelegramLink) },
                modifier = Modifier
                    .focusRequester(contentRequesters.getValue(telegramTag))
                    .focusProperties {
                        left = railRequester
                        up = contentRequesters.getValue(gitHubTag)
                        down = contentRequesters.getValue(clearCacheTag)
                    },
            )
            SettingsGroupLabel(stringResource(R.string.settings_maintenance))
            ActionError(
                cacheClearState == CacheClearState.FAILED,
                R.string.settings_clear_cache_failed,
            )
            SettingsRowButton(
                title = stringResource(R.string.settings_clear_cache_title),
                description = when (cacheClearState) {
                    CacheClearState.IDLE -> stringResource(R.string.settings_clear_cache_idle_desc)
                    CacheClearState.CLEARING -> stringResource(
                        R.string.settings_clear_cache_running,
                    )
                    CacheClearState.CLEARED -> stringResource(R.string.settings_clear_cache_done)
                    CacheClearState.FAILED -> null
                },
                value = "",
                onClick = onClearCache,
                tag = clearCacheTag,
                onFocused = { onActionFocused(SettingsFocusTarget.ClearCache) },
                modifier = Modifier
                    .focusRequester(contentRequesters.getValue(clearCacheTag))
                    .focusProperties {
                        left = railRequester
                        up = contentRequesters.getValue(telegramTag)
                        down = contentRequesters.getValue(resetTag)
                    },
            )
            SettingsRowButton(
                title = stringResource(R.string.settings_clear_app_data_title),
                description = stringResource(R.string.settings_clear_app_data_desc),
                value = "",
                onClick = { confirmReset = true },
                tag = resetTag,
                onFocused = { onActionFocused(SettingsFocusTarget.ClearAppData) },
                modifier = Modifier
                    .focusRequester(contentRequesters.getValue(resetTag))
                    .focusProperties {
                        left = railRequester
                        up = contentRequesters.getValue(clearCacheTag)
                        down = FocusRequester.Cancel
                    },
            )
        }
    }
}

@Composable
private fun ActionError(failed: Boolean, @StringRes message: Int) {
    if (failed) TvErrorPanel(stringResource(message))
}
