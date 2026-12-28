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
    state: SettingsUiState,
    actions: SettingsActions,
    onOpenTabs: () -> Unit,
    railRequester: FocusRequester,
    contentRequesters: Map<String, FocusRequester>,
    onActionFocused: (SettingsFocusTarget) -> Unit,
) {
    val tabs = homeTabs(state, actions)
    val target = SettingsFocusTarget.HomeTabs
    val requester = contentRequesters.getValue(target.toTag())
    val view = SettingsFocusTarget.HomeFavoritesView
    val compact = SettingsFocusTarget.HomeMenuLabelsToggle
    val isHomeFavoritesRailEnabled = state.isHomeFavoritesRailEnabled
    SettingsOptionsSection {
        SettingsGroupLabel(stringResource(R.string.settings_home_group))
        SettingsOptionGroup {
            SettingsRowButton(
                title = stringResource(R.string.settings_home_title),
                value = stringResource(
                    R.string.settings_tabs_count,
                    tabs.count { it.enabled },
                    tabs.size,
                ),
                tag = target.toTag(),
                onClick = onOpenTabs,
                onFocused = { onActionFocused(target) },
                modifier = Modifier.focusRequester(requester).focusProperties {
                    left = railRequester
                    up = contentRequesters.getValue(SettingsFocusTarget.ThemePicker.toTag())
                    down = contentRequesters.getValue(
                        if (isHomeFavoritesRailEnabled) view.toTag() else compact.toTag(),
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
                    if (state.showFavoriteSeries) {
                        R.string.home_favorites_by_series
                    } else {
                        R.string.home_favorites_by_episode
                    },
                ),
                onClick = { actions.onFavoriteSeriesSelected(!state.showFavoriteSeries) },
                tag = SettingsFocusTarget.HomeFavoritesView.toTag(),
                onFocused = { onActionFocused(SettingsFocusTarget.HomeFavoritesView) },
                modifier = Modifier
                    .focusRequester(
                        contentRequesters.getValue(SettingsFocusTarget.HomeFavoritesView.toTag()),
                    )
                    .focusProperties {
                        left = railRequester
                        up = requester
                        down = contentRequesters.getValue(compact.toTag())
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
                    actions.onHomeMenuLabelsVisibilitySelected(!state.isHomeMenuLabelsEnabled)
                    contentRequesters.getValue(
                        SettingsFocusTarget.HomeMenuLabelsToggle.toTag(),
                    ).requestFocus()
                },
                isSelected = !state.isHomeMenuLabelsEnabled,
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
                        up = if (isHomeFavoritesRailEnabled) {
                            contentRequesters.getValue(view.toTag())
                        } else {
                            requester
                        }
                        down = contentRequesters.getValue(autoHide.toTag())
                    },
            )
            SettingsRowButton(
                title = stringResource(R.string.settings_home_auto_hide_title),
                description = stringResource(R.string.settings_home_auto_hide_desc),
                value = "",
                toggle = true,
                onClick = actions.onToggleHomeMenuAutoHide,
                isSelected = state.isHomeMenuAutoHideEnabled,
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

private class HomeTab(
    val title: Int,
    val tag: String,
    val enabled: Boolean,
    val select: (Boolean) -> Unit,
)

private fun homeTabs(state: SettingsUiState, actions: SettingsActions): List<HomeTab> =
    listOf(
        HomeTab(
            R.string.settings_home_favorites_tab_title,
            "settings-home-favorites-toggle",
            state.isHomeFavoritesRailEnabled,
            actions.onHomeFavoritesRailVisibilitySelected,
        ),
        HomeTab(
            R.string.settings_home_movies_title,
            "settings-home-movies-toggle",
            state.isHomeMoviesEnabled,
            actions.onHomeMoviesVisibilitySelected,
        ),
        HomeTab(
            R.string.settings_home_series_title,
            "settings-home-series-toggle",
            state.isHomeSeriesEnabled,
            actions.onHomeSeriesVisibilitySelected,
        ),
        HomeTab(
            R.string.home_nav_schedule,
            "settings-home-schedule-toggle",
            state.isHomeScheduleEnabled,
            actions.onHomeScheduleVisibilitySelected,
        ),
        HomeTab(
            R.string.home_nav_history,
            "settings-home-history-toggle",
            state.isHomeHistoryEnabled,
            actions.onHomeHistoryVisibilitySelected,
        ),
        HomeTab(
            R.string.resume_filters,
            "settings-home-filters-toggle",
            state.isHomeFiltersEnabled,
            actions.onHomeFiltersVisibilitySelected,
        ),
    )

@Composable
internal fun HomeTabsOverlay(
    state: SettingsUiState,
    actions: SettingsActions,
    onDismiss: () -> Unit,
) {
    val tabs = homeTabs(state, actions)
    SettingsPickerOverlay(
        title = stringResource(R.string.settings_tabs_dialog),
        tag = "settings-tabs-dialog",
        itemCount = tabs.size,
        initialIndex = 0,
        onDismiss = onDismiss,
    ) { index, modifier ->
        val tab = tabs[index]
        SettingsRowButton(
            title = stringResource(tab.title),
            value = "",
            toggle = true,
            isSelected = tab.enabled,
            tag = tab.tag,
            onClick = { tab.select(!tab.enabled) },
            modifier = modifier,
        )
    }
}
