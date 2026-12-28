package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode

@Composable
internal fun ChannelSettingsSection(
    selectedChannelMode: AndroidTvChannelMode,
    onOpenChannelModes: () -> Unit,
    railRequester: FocusRequester,
    contentRequesters: Map<String, FocusRequester>,
    onActionFocused: (SettingsFocusTarget) -> Unit,
) {
    val picker = SettingsFocusTarget.ChannelPicker
    val requester = contentRequesters.getValue(picker.toTag())
    SettingsGroupLabel(stringResource(R.string.settings_android_tv))
    SettingsRowButton(
        title = stringResource(R.string.settings_section_channel),
        value = selectedChannelMode.shortLabel(),
        tag = picker.toTag(),
        onClick = onOpenChannelModes,
        onFocused = { onActionFocused(picker) },
        modifier = Modifier.focusRequester(requester).focusProperties {
            left = railRequester
            up = contentRequesters.getValue(SettingsFocusTarget.HintsToggle.toTag())
            down = FocusRequester.Cancel
        },
    )
}

@Composable
internal fun ChannelPickerOverlay(
    selectedChannelMode: AndroidTvChannelMode,
    onChannelModeSelected: (AndroidTvChannelMode) -> Unit,
    onDismiss: () -> Unit,
) {
    SettingsPickerOverlay(
        title = stringResource(R.string.settings_section_channel),
        tag = "settings-channel-dialog",
        itemCount = AndroidTvChannelMode.entries.size,
        initialIndex = selectedChannelMode.ordinal,
        onDismiss = onDismiss,
    ) { index, modifier ->
        val mode = AndroidTvChannelMode.entries[index]
        SettingsRowButton(
            title = mode.shortLabel(),
            description = mode.description(),
            value = "",
            radio = true,
            isSelected = mode == selectedChannelMode,
            tag = mode.buttonTag(),
            onClick = {
                onDismiss()
                onChannelModeSelected(mode)
            },
            modifier = modifier,
        )
    }
}

@Composable
internal fun AndroidTvChannelMode.shortLabel(): String = when (this) {
    AndroidTvChannelMode.ALL_NEW -> stringResource(R.string.settings_channel_all_new)
    AndroidTvChannelMode.UNWATCHED -> stringResource(R.string.settings_channel_unwatched_only)
    AndroidTvChannelMode.DISABLED -> stringResource(R.string.settings_channel_disabled)
}

@Composable
private fun AndroidTvChannelMode.description(): String = when (this) {
    AndroidTvChannelMode.ALL_NEW -> stringResource(R.string.settings_channel_all_new_desc)
    AndroidTvChannelMode.UNWATCHED -> stringResource(R.string.settings_channel_unwatched_desc)
    AndroidTvChannelMode.DISABLED -> stringResource(R.string.settings_channel_disabled_desc)
}

internal fun AndroidTvChannelMode.buttonTag(): String =
    SettingsFocusTarget.ChannelMode(this).toTag()
