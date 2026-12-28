package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import com.kraat.lostfilmnewtv.playback.WatchedMarkingMode
import com.kraat.lostfilmnewtv.ui.components.LocalProgressActions
import com.kraat.lostfilmnewtv.ui.components.TvDialog
import com.kraat.lostfilmnewtv.ui.components.TvDialogPanel
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGold
import com.kraat.lostfilmnewtv.ui.theme.OptionSpacing
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

@Composable
internal fun PlaybackSettingsSection(
    rowFocus: SettingsRowFocus,
    rememberPosition: Boolean,
    syncPosition: Boolean,
    onToggleRememberPosition: () -> Unit,
    onToggleSyncPosition: () -> Unit,
    autoNext: Boolean,
    onToggleAutoNext: () -> Unit,
    selectedQuality: PlaybackQualityPreference,
    onQualitySelected: (PlaybackQualityPreference) -> Unit,
    selectedWatchedMarkingMode: WatchedMarkingMode,
    onWatchedMarkingModeSelected: (WatchedMarkingMode) -> Unit,
    qualityOptions: List<PlaybackQualityPreference>,
    railRequester: FocusRequester,
    contentRequesters: Map<String, FocusRequester>,
    onActionFocused: (SettingsFocusTarget) -> Unit,
) {
    val position = SettingsFocusTarget.RememberPosition
    val sync = SettingsFocusTarget.SyncPosition
    val readiness = SettingsFocusTarget.Readiness
    val clear = SettingsFocusTarget.ClearPosition
    var confirm by remember { mutableStateOf(false) }
    val progress = LocalProgressActions.current
    if (confirm) {
        ClearProgressDialog(
            onDismiss = { confirm = false },
            onConfirm = {
                confirm = false
                progress?.clear()
            },
        )
    }
    val next = SettingsFocusTarget.AutoNext
    val nextRequester = contentRequesters.getValue(next.toTag())
    val watched = SettingsFocusTarget.WatchedMarking
    val watchedRequester = contentRequesters.getValue(watched.toTag())

    SettingsOptionsSection {
        SettingsOptionGroup {
            SettingsGroupLabel(stringResource(R.string.settings_quality_title), HomeAccentGold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                qualityOptions.forEachIndexed { index, quality ->
                    val target = SettingsFocusTarget.PlaybackQuality(quality)
                    val requester = contentRequesters.getValue(target.toTag())
                    SettingsRowButton(
                        title = quality.shortLabel(),
                        value = "",
                        radio = true,
                        onClick = {
                            onQualitySelected(quality)
                            requester.requestFocus()
                        },
                        isSelected = quality == selectedQuality,
                        tag = target.toTag(),
                        onFocused = { onActionFocused(target) },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(requester)
                            .focusProperties {
                                left = qualityOptions.getOrNull(index - 1)?.let {
                                    contentRequesters.getValue(it.buttonTag())
                                } ?: railRequester
                                right = qualityOptions.getOrNull(index + 1)?.let {
                                    contentRequesters.getValue(it.buttonTag())
                                } ?: FocusRequester.Cancel
                                up = railRequester
                                down = watchedRequester
                            },
                    )
                }
            }
            SettingsGroupLabel(stringResource(R.string.settings_viewing), HomeAccentGold)
            val automatic = selectedWatchedMarkingMode == WatchedMarkingMode.AUTO
            SettingsRowButton(
                title = stringResource(R.string.settings_mark_short),
                value = "",
                toggle = true,
                isSelected = automatic,
                onClick = {
                    onWatchedMarkingModeSelected(
                        if (automatic) WatchedMarkingMode.DISABLED else WatchedMarkingMode.AUTO,
                    )
                },
                tag = watched.toTag(),
                onFocused = { onActionFocused(watched) },
                modifier = Modifier.focusRequester(watchedRequester).focusProperties {
                    left = railRequester
                    up = contentRequesters.getValue(
                        rowFocus.resolve(
                            SettingsFocusTarget.PlaybackQuality(selectedQuality),
                        ).toTag(),
                    )
                    down = nextRequester
                },
            )
            SettingsRowButton(
                title = stringResource(R.string.settings_auto_next),
                description = stringResource(R.string.settings_next_info),
                value = "",
                toggle = true,
                isSelected = autoNext,
                onClick = onToggleAutoNext,
                tag = next.toTag(),
                onFocused = { onActionFocused(next) },
                modifier = Modifier.focusRequester(nextRequester).focusProperties {
                    left = railRequester
                    up = watchedRequester
                    down = contentRequesters.getValue(position.toTag())
                },
            )
            SettingsGroupLabel(stringResource(R.string.settings_position_group))
            SettingsRowButton(
                title = stringResource(R.string.settings_position_short),
                value = "",
                toggle = true,
                isSelected = rememberPosition,
                onClick = onToggleRememberPosition,
                tag = position.toTag(),
                onFocused = { onActionFocused(position) },
                modifier = Modifier.focusRequester(
                    contentRequesters.getValue(position.toTag()),
                ).focusProperties {
                    left = railRequester
                    up = nextRequester
                    down =
                        contentRequesters.getValue(
                            if (rememberPosition) sync.toTag() else clear.toTag(),
                        )
                },
            )
            SettingsRowButton(
                title = stringResource(R.string.settings_sync_title),
                description = stringResource(
                    if (rememberPosition) {
                        R.string.settings_sync_info
                    } else {
                        R.string.settings_sync_off
                    },
                ),
                enabled = rememberPosition,
                value = "",
                toggle = true,
                isSelected = rememberPosition && syncPosition,
                onClick = onToggleSyncPosition,
                tag = sync.toTag(),
                onFocused = { onActionFocused(sync) },
                modifier = Modifier.focusRequester(
                    contentRequesters.getValue(sync.toTag()),
                ).focusProperties {
                    left = railRequester
                    up = contentRequesters.getValue(position.toTag())
                    down = contentRequesters.getValue(clear.toTag())
                },
            )
            SettingsRowButton(
                title = stringResource(R.string.settings_progress),
                value = "",
                onClick = { confirm = true },
                tag = clear.toTag(),
                onFocused = { onActionFocused(clear) },
                modifier = Modifier.focusRequester(
                    contentRequesters.getValue(clear.toTag()),
                ).focusProperties {
                    left = railRequester
                    up =
                        contentRequesters.getValue(
                            if (rememberPosition) sync.toTag() else position.toTag(),
                        )
                    down = contentRequesters.getValue(readiness.toTag())
                },
            )
            PlaybackReadiness(
                modifier = Modifier
                    .focusRequester(contentRequesters.getValue(readiness.toTag()))
                    .focusProperties {
                        left = railRequester
                        up = contentRequesters.getValue(clear.toTag())
                        down = FocusRequester.Cancel
                    },
                onFocused = { onActionFocused(readiness) },
            )
        }
    }
}

@Composable
internal fun PlaybackQualityPreference.shortLabel(): String = when (this) {
    PlaybackQualityPreference.Q1080 -> "1080p"
    PlaybackQualityPreference.Q720 -> "720p"
    PlaybackQualityPreference.Q480 -> "480p"
}

internal fun PlaybackQualityPreference.buttonTag(): String =
    SettingsFocusTarget.PlaybackQuality(this).toTag()

@Composable
internal fun ClearProgressDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    TvDialog(onDismissRequest = onDismiss, interceptBackHold = false) {
        TvDialogPanel(title = stringResource(R.string.resume_clear)) {
            Text(stringResource(R.string.resume_hint_rewind), color = TextPrimary)
            Text(stringResource(R.string.resume_confirm), color = TextPrimary)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(OptionSpacing, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(OptionSpacing),
            ) {
                Button(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                Button(onClick = onConfirm) { Text(stringResource(R.string.resume_clear)) }
            }
        }
    }
}
