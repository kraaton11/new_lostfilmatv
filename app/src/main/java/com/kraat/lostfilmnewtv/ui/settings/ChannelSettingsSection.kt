package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode
import com.kraat.lostfilmnewtv.ui.components.TvDialog
import com.kraat.lostfilmnewtv.ui.components.TvDialogPanel
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady

@Composable
internal fun ChannelSettingsSection(
    selectedChannelMode: AndroidTvChannelMode,
    onChannelModeSelected: (AndroidTvChannelMode) -> Unit,
    channelModes: List<AndroidTvChannelMode>,
    railRequester: FocusRequester,
    contentRequesters: Map<String, FocusRequester>,
    onActionFocused: (SettingsFocusTarget) -> Unit,
) {
    val picker = SettingsFocusTarget.ChannelPicker
    val requester = contentRequesters.getValue(picker.toTag())
    var open by remember { mutableStateOf(false) }
    SettingsGroupLabel(stringResource(R.string.settings_android_tv))
    SettingsRowButton(
        title = stringResource(R.string.settings_section_channel),
        value = selectedChannelMode.shortLabel(),
        tag = picker.toTag(),
        onClick = { open = true },
        onFocused = { onActionFocused(picker) },
        modifier = Modifier.focusRequester(requester).focusProperties {
            left = railRequester
            up = contentRequesters.getValue(SettingsFocusTarget.HintsToggle.toTag())
            down = FocusRequester.Cancel
        },
    )
    if (!open) return
    TvDialog(onDismissRequest = { open = false }) {
        LaunchedEffect(Unit) {
            requestFocusWhenReady(contentRequesters.getValue(selectedChannelMode.buttonTag()))
        }
        TvDialogPanel(title = stringResource(R.string.settings_section_channel)) {
            channelModes.forEachIndexed { index, mode ->
                SettingsRowButton(
                    title = mode.shortLabel(),
                    description = mode.description(),
                    value = "",
                    radio = true,
                    onClick = {
                        onChannelModeSelected(mode)
                        open = false
                    },
                    isSelected = mode == selectedChannelMode,
                    tag = mode.buttonTag(),
                    modifier = Modifier
                        .focusRequester(contentRequesters.getValue(mode.buttonTag()))
                        .focusProperties {
                            left = FocusRequester.Cancel
                            up = if (index > 0) {
                                contentRequesters.getValue(channelModes[index - 1].buttonTag())
                            } else {
                                FocusRequester.Cancel
                            }
                            down = if (index < channelModes.lastIndex) {
                                contentRequesters.getValue(channelModes[index + 1].buttonTag())
                            } else {
                                FocusRequester.Default
                            }
                        },
                )
            }
        }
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
