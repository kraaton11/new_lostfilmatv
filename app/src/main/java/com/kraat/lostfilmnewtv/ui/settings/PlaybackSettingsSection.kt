package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import com.kraat.lostfilmnewtv.playback.WatchedMarkingMode
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGold

@Composable
internal fun PlaybackSettingsSection(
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
    var lastFocusedQuality by remember { mutableStateOf<PlaybackQualityPreference?>(null) }
    val next = SettingsFocusTarget.AutoNext
    val nextRequester = contentRequesters.getValue(next.toTag())
    val watched = SettingsFocusTarget.WatchedMarking
    val watchedRequester = contentRequesters.getValue(watched.toTag())

    SettingsOptionsSection {
        Column(modifier = Modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SettingsGroupLabel(stringResource(R.string.settings_quality_title), HomeAccentGold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                qualityOptions.forEachIndexed { index, quality ->
                    val target = SettingsFocusTarget.PlaybackQuality(quality)
                    val requester = contentRequesters.getValue(target.toTag())
                    SettingsRowButton(
                        title = quality.shortLabel(),
                        description = quality.description(),
                        value = "",
                        radio = true,
                        onClick = {
                            onQualitySelected(quality)
                            requester.requestFocus()
                        },
                        isSelected = quality == selectedQuality,
                        tag = target.toTag(),
                        onFocused = {
                            lastFocusedQuality = quality
                            onActionFocused(target)
                        },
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
            val automatic = selectedWatchedMarkingMode == WatchedMarkingMode.AUTO
            SettingsRowButton(
                title = stringResource(R.string.settings_marking_auto),
                description = stringResource(
                    if (automatic) {
                        R.string.settings_marking_auto_desc
                    } else {
                        R.string.settings_marking_disabled_desc
                    },
                ),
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
                        (lastFocusedQuality ?: selectedQuality).buttonTag(),
                    )
                    down = nextRequester
                },
            )
            SettingsRowButton(
                title = stringResource(R.string.settings_auto_next),
                description = stringResource(R.string.settings_auto_next_desc),
                value = "",
                toggle = true,
                isSelected = autoNext,
                onClick = onToggleAutoNext,
                tag = next.toTag(),
                onFocused = { onActionFocused(next) },
                modifier = Modifier.focusRequester(nextRequester).focusProperties {
                    left = railRequester
                    up = watchedRequester
                    down = contentRequesters.getValue(SettingsFocusTarget.SaveTorrents.toTag())
                },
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

@Composable
private fun PlaybackQualityPreference.description(): String = when (this) {
    PlaybackQualityPreference.Q1080 -> stringResource(R.string.settings_quality_maximum)
    PlaybackQualityPreference.Q720 -> stringResource(R.string.settings_quality_balanced)
    PlaybackQualityPreference.Q480 -> stringResource(R.string.settings_quality_economy)
}

internal fun PlaybackQualityPreference.buttonTag(): String =
    SettingsFocusTarget.PlaybackQuality(this).toTag()
