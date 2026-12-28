package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.home.rememberHomeHints

@Composable
internal fun HomeScreenSettingsSection(
    isHomeFavoritesRailEnabled: Boolean,
    showFavoriteSeries: Boolean,
    isHomeMoviesEnabled: Boolean,
    isHomeSeriesEnabled: Boolean,
    isHomeMenuLabelsEnabled: Boolean,
    isHomeMenuAutoHideEnabled: Boolean,
    onFavoriteSeriesSelected: (Boolean) -> Unit,
    onHomeFavoritesRailVisibilitySelected: (Boolean) -> Unit,
    onHomeMoviesVisibilitySelected: (Boolean) -> Unit,
    onHomeSeriesVisibilitySelected: (Boolean) -> Unit,
    onHomeMenuLabelsVisibilitySelected: (Boolean) -> Unit,
    onToggleHomeMenuAutoHide: () -> Unit,
    railRequester: FocusRequester,
    contentRequesters: Map<String, FocusRequester>,
    onActionFocused: (SettingsFocusTarget) -> Unit,
) {
    SettingsOptionsSection {
        SettingsGroupLabel(stringResource(R.string.settings_home_title))
        val favorites = SettingsFocusTarget.HomeFavoritesToggle
        val view = SettingsFocusTarget.HomeFavoritesView
        val movies = SettingsFocusTarget.HomeMoviesToggle
        SettingsOptionGroup {
            SettingsRowButton(
                title = stringResource(R.string.settings_home_favorites_tab_title),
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
                                if (isHomeFavoritesRailEnabled) view.toTag() else movies.toTag(),
                            )
                    },
            )
            SettingsRowButton(
                title = stringResource(R.string.settings_home_favorites_view_title),
                enabled = isHomeFavoritesRailEnabled,
                description = if (!isHomeFavoritesRailEnabled) {
                    stringResource(R.string.settings_favorites_off)
                } else {
                    null
                },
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
                                if (isHomeFavoritesRailEnabled) view.toTag() else favorites.toTag(),
                            )
                        down =
                            contentRequesters.getValue(SettingsFocusTarget.HomeSeriesToggle.toTag())
                    },
            )
            SettingsRowButton(
                title = stringResource(R.string.settings_home_series_title),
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
            val autoHide = SettingsFocusTarget.HomeMenuAutoHideToggle
            SettingsGroupLabel(stringResource(R.string.settings_menu_group))
            SettingsRowButton(
                title = stringResource(R.string.settings_home_compact_menu_title),
                description = stringResource(R.string.settings_home_compact_menu_desc),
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
                        down = contentRequesters.getValue(autoHide.toTag())
                    },
            )
            SettingsRowButton(
                title = stringResource(R.string.settings_home_auto_hide_title),
                description = stringResource(R.string.settings_home_auto_hide_desc),
                value = "",
                toggle = true,
                onClick = onToggleHomeMenuAutoHide,
                isSelected = isHomeMenuAutoHideEnabled,
                tag = autoHide.toTag(),
                onFocused = { onActionFocused(autoHide) },
                modifier = Modifier
                    .focusRequester(contentRequesters.getValue(autoHide.toTag()))
                    .focusProperties {
                        left = railRequester
                        up = contentRequesters.getValue(
                            SettingsFocusTarget.HomeMenuLabelsToggle.toTag(),
                        )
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
                        up = contentRequesters.getValue(autoHide.toTag())
                        down = contentRequesters.getValue(SettingsFocusTarget.ChannelPicker.toTag())
                    },
            )
        }
    }
}
