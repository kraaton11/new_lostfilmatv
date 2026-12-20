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
import com.kraat.lostfilmnewtv.ui.home.rememberHomeHints

@Composable
internal fun HomeScreenSettingsSection(
    isHomeFavoritesRailEnabled: Boolean,
    showFavoriteSeries: Boolean,
    isHomeMoviesEnabled: Boolean,
    isHomeSeriesEnabled: Boolean,
    isHomeMenuLabelsEnabled: Boolean,
    onFavoriteSeriesSelected: (Boolean) -> Unit,
    onHomeFavoritesRailVisibilitySelected: (Boolean) -> Unit,
    onHomeMoviesVisibilitySelected: (Boolean) -> Unit,
    onHomeSeriesVisibilitySelected: (Boolean) -> Unit,
    onHomeMenuLabelsVisibilitySelected: (Boolean) -> Unit,
    railRequester: FocusRequester,
    contentRequesters: Map<String, FocusRequester>,
    onActionFocused: (SettingsFocusTarget) -> Unit,
) {
    SettingsOptionsSection {
        SettingsOverviewCard(
            title = stringResource(R.string.settings_home_title),
            subtitle = stringResource(R.string.settings_home_subtitle),
        )
        Column(modifier = Modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SettingsRowButton(
                title = stringResource(R.string.settings_home_favorites_tab_title),
                description = stringResource(R.string.settings_home_favorites_tab_desc),
                value = "",
                toggle = true,
                onClick = {
                    onHomeFavoritesRailVisibilitySelected(!isHomeFavoritesRailEnabled)
                    contentRequesters.getValue(
                        SettingsFocusTarget.HomeFavoritesToggle.toTag(),
                    ).requestFocus()
                },
                isSelected = isHomeFavoritesRailEnabled,
                tag = SettingsFocusTarget.HomeFavoritesToggle.toTag(),
                onFocused = { onActionFocused(SettingsFocusTarget.HomeFavoritesToggle) },
                modifier = Modifier
                    .focusRequester(
                        contentRequesters.getValue(SettingsFocusTarget.HomeFavoritesToggle.toTag()),
                    )
                    .focusProperties {
                        left = railRequester
                        up = contentRequesters.getValue(SettingsFocusTarget.ThemePicker.toTag())
                        down =
                            contentRequesters.getValue(
                                SettingsFocusTarget.HomeFavoritesView.toTag(),
                            )
                    },
            )
            SettingsRowButton(
                title = stringResource(R.string.settings_home_favorites_view_title),
                description = stringResource(R.string.settings_home_favorites_view_desc),
                value = stringResource(
                    if (showFavoriteSeries) {
                        R.string.home_favorites_by_series
                    } else {
                        R.string.home_favorites_by_episode
                    },
                ),
                onClick = { onFavoriteSeriesSelected(!showFavoriteSeries) },
                tag = SettingsFocusTarget.HomeFavoritesView.toTag(),
                onFocused = { onActionFocused(SettingsFocusTarget.HomeFavoritesView) },
                modifier = Modifier
                    .focusRequester(
                        contentRequesters.getValue(SettingsFocusTarget.HomeFavoritesView.toTag()),
                    )
                    .focusProperties {
                        left = railRequester
                        up =
                            contentRequesters.getValue(
                                SettingsFocusTarget.HomeFavoritesToggle.toTag(),
                            )
                        down =
                            contentRequesters.getValue(SettingsFocusTarget.HomeMoviesToggle.toTag())
                    },
            )
            SettingsRowButton(
                title = stringResource(R.string.settings_home_movies_title),
                description = stringResource(R.string.settings_home_movies_desc),
                value = "",
                toggle = true,
                onClick = {
                    onHomeMoviesVisibilitySelected(!isHomeMoviesEnabled)
                    contentRequesters.getValue(
                        SettingsFocusTarget.HomeMoviesToggle.toTag(),
                    ).requestFocus()
                },
                isSelected = isHomeMoviesEnabled,
                tag = SettingsFocusTarget.HomeMoviesToggle.toTag(),
                onFocused = { onActionFocused(SettingsFocusTarget.HomeMoviesToggle) },
                modifier = Modifier
                    .focusRequester(
                        contentRequesters.getValue(SettingsFocusTarget.HomeMoviesToggle.toTag()),
                    )
                    .focusProperties {
                        left = railRequester
                        up =
                            contentRequesters.getValue(
                                SettingsFocusTarget.HomeFavoritesView.toTag(),
                            )
                        down =
                            contentRequesters.getValue(SettingsFocusTarget.HomeSeriesToggle.toTag())
                    },
            )
            SettingsRowButton(
                title = stringResource(R.string.settings_home_series_title),
                description = stringResource(R.string.settings_home_series_desc),
                value = "",
                toggle = true,
                onClick = {
                    onHomeSeriesVisibilitySelected(!isHomeSeriesEnabled)
                    contentRequesters.getValue(
                        SettingsFocusTarget.HomeSeriesToggle.toTag(),
                    ).requestFocus()
                },
                isSelected = isHomeSeriesEnabled,
                tag = SettingsFocusTarget.HomeSeriesToggle.toTag(),
                onFocused = { onActionFocused(SettingsFocusTarget.HomeSeriesToggle) },
                modifier = Modifier
                    .focusRequester(
                        contentRequesters.getValue(SettingsFocusTarget.HomeSeriesToggle.toTag()),
                    )
                    .focusProperties {
                        left = railRequester
                        up =
                            contentRequesters.getValue(SettingsFocusTarget.HomeMoviesToggle.toTag())
                        down =
                            contentRequesters.getValue(
                                SettingsFocusTarget.HomeMenuLabelsToggle.toTag(),
                            )
                    },
            )
            SettingsRowButton(
                title = stringResource(R.string.settings_home_auto_collapse_title),
                description = stringResource(R.string.settings_home_auto_collapse_desc),
                value = "",
                toggle = true,
                onClick = {
                    onHomeMenuLabelsVisibilitySelected(!isHomeMenuLabelsEnabled)
                    contentRequesters.getValue(
                        SettingsFocusTarget.HomeMenuLabelsToggle.toTag(),
                    ).requestFocus()
                },
                isSelected = !isHomeMenuLabelsEnabled,
                tag = SettingsFocusTarget.HomeMenuLabelsToggle.toTag(),
                onFocused = { onActionFocused(SettingsFocusTarget.HomeMenuLabelsToggle) },
                modifier = Modifier
                    .focusRequester(
                        contentRequesters.getValue(
                            SettingsFocusTarget.HomeMenuLabelsToggle.toTag(),
                        ),
                    )
                    .focusProperties {
                        left = railRequester
                        up =
                            contentRequesters.getValue(SettingsFocusTarget.HomeSeriesToggle.toTag())
                        down = contentRequesters.getValue(SettingsFocusTarget.HintsToggle.toTag())
                    },
            )
            val hints = rememberHomeHints()
            val toggle = SettingsFocusTarget.HintsToggle
            SettingsRowButton(
                title = stringResource(R.string.settings_hints_toggle),
                description = stringResource(R.string.settings_hints_desc),
                value = "",
                toggle = true,
                onClick = hints::toggle,
                isSelected = hints.enabled,
                tag = toggle.toTag(),
                onFocused = { onActionFocused(toggle) },
                modifier = Modifier
                    .focusRequester(contentRequesters.getValue(toggle.toTag()))
                    .focusProperties {
                        left = railRequester
                        up = contentRequesters.getValue(
                            SettingsFocusTarget.HomeMenuLabelsToggle.toTag(),
                        )
                        down = FocusRequester.Default
                    },
            )
        }
    }
}
