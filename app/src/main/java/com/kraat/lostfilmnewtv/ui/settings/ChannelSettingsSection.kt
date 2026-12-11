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
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode

@Composable
internal fun ChannelSettingsSection(
    selectedChannelMode: AndroidTvChannelMode,
    onChannelModeSelected: (AndroidTvChannelMode) -> Unit,
    channelModes: List<AndroidTvChannelMode>,
    railRequester: FocusRequester,
    contentRequesters: Map<String, FocusRequester>,
    onActionFocused: (SettingsFocusTarget) -> Unit,
) {
    SettingsOptionsSection {
        SettingsOverviewCard(
            title = "Android TV",
            subtitle = stringResource(R.string.settings_channel_subtitle),
        ) {
            SettingsOverviewValue(
                text = stringResource(
                    R.string.settings_channel_current_prefix,
                    selectedChannelMode.label(),
                ),
            )
        }
        Column(modifier = Modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            channelModes.forEachIndexed { index, mode ->
                SettingsRowButton(
                    title = mode.shortLabel(),
                    description = mode.description(),
                    value = "",
                    radio = true,
                    onClick = {
                        onChannelModeSelected(mode)
                        contentRequesters.getValue(mode.buttonTag()).requestFocus()
                    },
                    isSelected = mode == selectedChannelMode,
                    tag = mode.buttonTag(),
                    onFocused = { onActionFocused(SettingsFocusTarget.ChannelMode(mode)) },
                    modifier = Modifier
                        .focusRequester(contentRequesters.getValue(mode.buttonTag()))
                        .focusProperties {
                            left = railRequester
                            up = if (index > 0) {
                                contentRequesters.getValue(channelModes[index - 1].buttonTag())
                            } else {
                                railRequester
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

@Composable
private fun AndroidTvChannelMode.label(): String = when (this) {
    AndroidTvChannelMode.ALL_NEW -> stringResource(R.string.settings_channel_all_new)
    AndroidTvChannelMode.UNWATCHED -> stringResource(R.string.settings_channel_unwatched_only)
    AndroidTvChannelMode.DISABLED -> stringResource(R.string.settings_channel_disabled)
}

internal fun AndroidTvChannelMode.buttonTag(): String =
    SettingsFocusTarget.ChannelMode(this).toTag()
