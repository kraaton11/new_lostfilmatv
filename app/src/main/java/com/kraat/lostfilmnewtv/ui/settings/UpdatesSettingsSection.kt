package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.updates.UpdateCheckMode

@Composable
internal fun UpdatesSectionContent(
    selectedUpdateMode: UpdateCheckMode,
    installedVersionText: String,
    latestVersionText: String?,
    statusText: String?,
    isCheckingForUpdates: Boolean,
    isDownloadingUpdate: Boolean,
    installDownloadProgress: Int?,
    installUrl: String?,
    updateModes: List<UpdateCheckMode>,
    onUpdateModeSelected: (UpdateCheckMode) -> Unit,
    onCheckForUpdatesClick: () -> Unit,
    onInstallUpdateClick: () -> Unit,
    railRequester: FocusRequester,
    contentRequesters: Map<String, FocusRequester>,
    onActionFocused: (SettingsFocusTarget) -> Unit,
) {
    val isInstallVisible by remember(installUrl) {
        derivedStateOf { !installUrl.isNullOrBlank() }
    }
    val isCheckEnabled by remember(isCheckingForUpdates) {
        derivedStateOf { !isCheckingForUpdates }
    }
    val isInstallEnabled by remember(isDownloadingUpdate) {
        derivedStateOf { !isDownloadingUpdate }
    }
    // Ресурсы и summaryLabel вычисляем безусловно: условные вызовы
    // stringResource создают группы, которые при смене статуса
    // сдвигают слоты последующих кнопок.
    val downloadingProgressText = installDownloadProgress?.let {
        stringResource(R.string.settings_updates_downloading, it)
    }
    val downloadingPlainText = stringResource(R.string.settings_updates_downloading_plain)
    val modeSummaryText = selectedUpdateMode.summaryLabel()
    val updateStatus = when {
        isDownloadingUpdate -> downloadingProgressText ?: downloadingPlainText
        else -> statusText ?: modeSummaryText
    }
    SettingsOverviewCard(
        title = stringResource(R.string.settings_updates_title),
        subtitle = stringResource(R.string.settings_updates_subtitle),
    ) {
        SettingsOverviewValue(
            text = stringResource(
                R.string.settings_updates_installed_version,
                installedVersionText,
            ),
        )
        SettingsOverviewValue(
            text = stringResource(
                R.string.settings_updates_latest_version,
                latestVersionText ?: "-",
            ),
        )
        SettingsOverviewValue(text = updateStatus)
    }
    Column(
        modifier = Modifier.focusGroup(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val orderedTags = buildList {
            updateModes.forEach { add(it.buttonTag()) }
            add(SettingsFocusTarget.CheckForUpdates.toTag())
            if (isInstallVisible) add(SettingsFocusTarget.InstallUpdate.toTag())
        }
        updateModes.forEach { mode ->
            val tag = mode.buttonTag()
            val focusTarget = SettingsFocusTarget.UpdateChannel(mode)
            val index = orderedTags.indexOf(tag)
            SettingsRowButton(
                title = mode.shortLabel(),
                description = mode.description(),
                value = "",
                radio = true,
                onClick = { onUpdateModeSelected(mode) },
                isSelected = mode == selectedUpdateMode,
                tag = tag,
                onFocused = { onActionFocused(focusTarget) },
                modifier = Modifier
                    .focusRequester(contentRequesters.getValue(tag))
                    .focusProperties {
                        left = railRequester
                        up = if (index > 0) {
                            contentRequesters.getValue(orderedTags[index - 1])
                        } else {
                            railRequester
                        }
                        down = if (index < orderedTags.lastIndex) {
                            contentRequesters.getValue(orderedTags[index + 1])
                        } else {
                            FocusRequester.Default
                        }
                    },
            )
        }
        val checkUpdatesTag = SettingsFocusTarget.CheckForUpdates.toTag()
        val checkUpdatesIndex = orderedTags.indexOf(checkUpdatesTag)
        SettingsRowButton(
            title = stringResource(R.string.update_check_action),
            description = stringResource(R.string.settings_updates_check_desc),
            value = if (isCheckingForUpdates) {
                stringResource(R.string.settings_updates_checking)
            } else {
                stringResource(R.string.settings_torrserve_check_title)
            },
            onClick = onCheckForUpdatesClick,
            enabled = isCheckEnabled,
            tag = checkUpdatesTag,
            onFocused = { onActionFocused(SettingsFocusTarget.CheckForUpdates) },
            modifier = Modifier
                .focusRequester(contentRequesters.getValue(checkUpdatesTag))
                .focusProperties {
                    left = railRequester
                    up = if (checkUpdatesIndex > 0) {
                        contentRequesters.getValue(orderedTags[checkUpdatesIndex - 1])
                    } else {
                        railRequester
                    }
                    down = if (checkUpdatesIndex < orderedTags.lastIndex) {
                        contentRequesters.getValue(orderedTags[checkUpdatesIndex + 1])
                    } else {
                        FocusRequester.Default
                    }
                },
        )
        if (isInstallVisible) {
            val installUpdateTag = SettingsFocusTarget.InstallUpdate.toTag()
            val installUpdateIndex = orderedTags.indexOf(installUpdateTag)
            SettingsRowButton(
                title = if (isDownloadingUpdate) {
                    stringResource(R.string.update_download_title)
                } else {
                    stringResource(R.string.update_download_action)
                },
                description = stringResource(R.string.settings_updates_install_desc),
                value = when {
                    isDownloadingUpdate && installDownloadProgress != null ->
                        "$installDownloadProgress%"
                    isDownloadingUpdate ->
                        stringResource(R.string.settings_updates_downloading_title)
                    else -> stringResource(R.string.update_install)
                },
                onClick = onInstallUpdateClick,
                enabled = isInstallEnabled,
                tag = installUpdateTag,
                onFocused = { onActionFocused(SettingsFocusTarget.InstallUpdate) },
                modifier = Modifier
                    .focusRequester(contentRequesters.getValue(installUpdateTag))
                    .focusProperties {
                        left = railRequester
                        up = if (installUpdateIndex > 0) {
                            contentRequesters.getValue(orderedTags[installUpdateIndex - 1])
                        } else {
                            railRequester
                        }
                        down = if (installUpdateIndex < orderedTags.lastIndex) {
                            contentRequesters.getValue(orderedTags[installUpdateIndex + 1])
                        } else {
                            FocusRequester.Default
                        }
                    },
            )
        }
    }
}

@Composable
private fun UpdateCheckMode.shortLabel(): String = when (this) {
    UpdateCheckMode.MANUAL -> stringResource(R.string.settings_updates_manual_mode)
    UpdateCheckMode.QUIET_CHECK -> stringResource(R.string.settings_updates_auto_mode)
}

@Composable
private fun UpdateCheckMode.description(): String = when (this) {
    UpdateCheckMode.MANUAL -> stringResource(R.string.settings_updates_manual_desc)
    UpdateCheckMode.QUIET_CHECK -> stringResource(R.string.settings_updates_auto_desc)
}

@Composable
private fun UpdateCheckMode.summaryLabel(): String = when (this) {
    UpdateCheckMode.MANUAL -> stringResource(R.string.settings_updates_manual_mode)
    UpdateCheckMode.QUIET_CHECK -> stringResource(R.string.settings_updates_auto_mode)
}

@Composable
internal fun UpdateCheckMode.shortSummary(): String = when (this) {
    UpdateCheckMode.MANUAL -> stringResource(R.string.settings_updates_manual_short)
    UpdateCheckMode.QUIET_CHECK -> stringResource(R.string.settings_updates_auto_short)
}

internal fun UpdateCheckMode.buttonTag(): String = SettingsFocusTarget.UpdateChannel(this).toTag()
