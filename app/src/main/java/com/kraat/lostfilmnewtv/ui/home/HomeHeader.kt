@file:OptIn(ExperimentalFoundationApi::class)

package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.R

internal val ExpandedMenuWidth = 174.dp
internal val CollapsedMenuWidth = 68.dp
internal val MenuButtonHeight = 32.dp
internal val MenuButtonContentPadding = 14.dp

@Suppress("CyclomaticComplexMethod")
@Composable
fun HomeHeader(
    selectedMode: HomeFeedMode?,
    availableModes: List<HomeFeedMode>,
    isAuthenticated: Boolean = true,
    onModeActivated: (HomeFeedMode) -> Unit,
    onHeaderInteraction: () -> Unit,
    onBackToContent: () -> Boolean,
    onSearchClick: () -> Unit,
    onScheduleClick: () -> Unit,
    onAccountClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onUpdateClick: () -> Unit,
    selectedNavItem: NavItem,
    onNavItemSelected: (NavItem) -> Unit,
    onNavItemLongClick: (NavItem) -> Unit = {},
    updateVersionText: String?,
    isUpdateDownloading: Boolean,
    updateDownloadProgress: Int?,
    modeFocusRequesters: Map<HomeFeedMode, FocusRequester>,
    searchFocusRequester: FocusRequester,
    scheduleFocusRequester: FocusRequester,
    accountFocusRequester: FocusRequester,
    updateFocusRequester: FocusRequester,
    settingsFocusRequester: FocusRequester,
    menuLabelsFocusRequester: FocusRequester,
    downTarget: FocusRequester?,
    showLabels: Boolean,
    onHomeMenuLabelsVisibilitySelected: (Boolean) -> Unit,
    isVisualFocusEnabled: Boolean = true,
    modifier: Modifier = Modifier,
    onContinue: (() -> Unit)? = null,
    continueRequester: FocusRequester? = null,
    modeSegmentsFocusable: Boolean = true,
    filtersRequester: FocusRequester = remember { FocusRequester() },
    onFiltersClick: () -> Unit = {},
    filtersOpen: Boolean = false,
    showSchedule: Boolean = true,
    showHistory: Boolean = true,
    showFilters: Boolean = true,
) {
    if (filtersOpen) return
    val resume = continueRequester.takeIf { onContinue != null }
    val visibleModes = remember(availableModes) {
        HomeFeedMode.entries.filter { it in availableModes }
    }
    val hasModeToggle = visibleModes.isNotEmpty()
    val hasUpdate = !updateVersionText.isNullOrBlank()
    val order = HomeMenuOrder(
        modes = if (modeSegmentsFocusable) {
            visibleModes.map(modeFocusRequesters::getValue)
        } else {
            emptyList()
        },
        resume = resume,
        schedule = scheduleFocusRequester,
        account = accountFocusRequester,
        search = searchFocusRequester,
        update = updateFocusRequester.takeIf { hasUpdate },
        filters = filtersRequester,
        settings = settingsFocusRequester,
        compact = menuLabelsFocusRequester,
        authenticated = isAuthenticated,
        showSchedule = showSchedule,
        showHistory = showHistory,
        showFilters = showFilters,
    )

    val updateActionLabel = when {
        isUpdateDownloading && updateDownloadProgress != null -> stringResource(
            R.string.home_update_download_progress,
            updateDownloadProgress,
        )
        isUpdateDownloading -> stringResource(R.string.home_update_downloading)
        else -> stringResource(R.string.home_update_action)
    }
    val updateStatusLabel = when {
        isUpdateDownloading && updateDownloadProgress != null -> stringResource(
            R.string.home_update_progress,
            updateDownloadProgress,
        )
        isUpdateDownloading -> stringResource(R.string.home_update_loading)
        else -> stringResource(R.string.home_update_available_short)
    }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .width(if (showLabels) ExpandedMenuWidth else CollapsedMenuWidth)
            .padding(horizontal = if (showLabels) 0.dp else 9.dp, vertical = 8.dp),
    ) {
        // Allow for the logo, two dividers and up to twelve buttons.
        val buttonSpacing = if (maxHeight < 508.dp) 2.dp else 4.dp
        Column(
            modifier = Modifier.fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(buttonSpacing),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HomeMenuLogo(showLabels = showLabels)
            if (hasModeToggle) {
                HomeHeaderModeSegmentedControl(
                    buttonSpacing = buttonSpacing,
                    currentMode = selectedMode,
                    availableModes = visibleModes,
                    modeFocusRequesters = modeFocusRequesters,
                    leftEdgeRequester = null,
                    rightEdgeRequester = downTarget,
                    order = order,
                    onModeClick = { mode ->
                        onHeaderInteraction()
                        onNavItemSelected(NavItem.HOME)
                        onModeActivated(mode)
                    },
                    onModeLongClick = { onNavItemLongClick(NavItem.HOME) },
                    onInteraction = onHeaderInteraction,
                    onBackClick = onBackToContent,
                    showLabels = showLabels,
                    isVisualFocusEnabled = isVisualFocusEnabled,
                    modeSegmentsFocusable = modeSegmentsFocusable,
                    modifier = Modifier.testTag("home-mode-control"),
                )
            } else {
                Spacer(modifier = Modifier.width(1.dp))
            }

            if (resume != null && onContinue != null) {
                HomeHeaderActionButton(
                    label = stringResource(R.string.resume_short),
                    subtitle = stringResource(R.string.resume_title),
                    leadingIcon = HeaderActionIcon.Resume,
                    onClick = onContinue,
                    isPrimary = selectedMode == null,
                    onInteraction = onHeaderInteraction,
                    onBackClick = onBackToContent,
                    isVisualFocusEnabled = isVisualFocusEnabled,
                    minWidth = if (showLabels) {
                        ExpandedMenuWidth - 36.dp
                    } else {
                        CollapsedMenuWidth -
                            20.dp
                    },
                    hideSubtitle = true,
                    showLabel = showLabels,
                    modifier = Modifier.fillMaxWidth().testTag("home-continue")
                        .focusRequester(resume).focusProperties {
                            up = order.up(resume)
                            down = order.down(resume)
                            right = downTarget ?: FocusRequester.Default
                            left = FocusRequester.Cancel
                        },
                )
            }
            if (showSchedule) {
                HomeHeaderActionButton(
                    label = stringResource(R.string.home_nav_schedule),
                    subtitle = stringResource(R.string.home_nav_schedule_subtitle),
                    leadingIcon = HeaderActionIcon.Calendar,
                    onClick = {
                        onNavItemSelected(NavItem.SCHEDULE)
                        onScheduleClick()
                    },
                    onLongClick = { onNavItemLongClick(NavItem.SCHEDULE) },
                    onInteraction = onHeaderInteraction,
                    onBackClick = onBackToContent,
                    isPrimary = selectedNavItem == NavItem.SCHEDULE,
                    isVisualFocusEnabled = isVisualFocusEnabled,
                    minWidth = if (showLabels) {
                        ExpandedMenuWidth - 36.dp
                    } else {
                        CollapsedMenuWidth - 20.dp
                    },
                    hideSubtitle = true,
                    showLabel = showLabels,
                    modifier = Modifier
                        .then(
                            if (showLabels) {
                                Modifier.fillMaxWidth()
                            } else {
                                Modifier.width(
                                    CollapsedMenuWidth - 20.dp,
                                )
                            },
                        )
                        .testTag("home-action-schedule")
                        .focusRequester(scheduleFocusRequester)
                        .focusProperties {
                            up = order.up(scheduleFocusRequester)
                            down = order.down(scheduleFocusRequester)
                            right = downTarget ?: FocusRequester.Default
                            left = FocusRequester.Cancel
                        },
                )
            }
            if (order.showAccount) {
                val accountItem = if (isAuthenticated) NavItem.HISTORY else NavItem.AUTH
                val openAccountItem = {
                    onNavItemSelected(accountItem)
                    onAccountClick()
                }
                HomeHeaderActionButton(
                    label = stringResource(
                        if (isAuthenticated) R.string.home_nav_history else R.string.action_sign_in,
                    ),
                    subtitle = stringResource(
                        if (isAuthenticated) {
                            R.string.home_nav_history_subtitle
                        } else {
                            R.string.details_sign_in_to_lostfilm
                        },
                    ),
                    leadingIcon = if (isAuthenticated) {
                        HeaderActionIcon.History
                    } else {
                        HeaderActionIcon.SignIn
                    },
                    onClick = openAccountItem,
                    onLongClick = {
                        if (isAuthenticated) onNavItemLongClick(accountItem) else openAccountItem()
                    },
                    onInteraction = onHeaderInteraction,
                    onBackClick = onBackToContent,
                    isPrimary = selectedNavItem == accountItem,
                    isVisualFocusEnabled = isVisualFocusEnabled,
                    minWidth = if (showLabels) {
                        ExpandedMenuWidth - 36.dp
                    } else {
                        CollapsedMenuWidth -
                            20.dp
                    },
                    hideSubtitle = true,
                    showLabel = showLabels,
                    modifier = Modifier
                        .then(
                            if (showLabels) {
                                Modifier.fillMaxWidth()
                            } else {
                                Modifier.width(
                                    CollapsedMenuWidth - 20.dp,
                                )
                            },
                        )
                        .testTag(if (isAuthenticated) "home-action-history" else "home-action-auth")
                        .focusRequester(accountFocusRequester)
                        .focusProperties {
                            up = order.up(accountFocusRequester)
                            down = order.down(accountFocusRequester)
                            right = downTarget ?: FocusRequester.Default
                            left = FocusRequester.Cancel
                        },
                )
            }
            MenuDivider(showLabels)
            HomeHeaderActionButton(
                label = stringResource(R.string.home_nav_search),
                subtitle = stringResource(R.string.home_nav_search_subtitle),
                leadingIcon = HeaderActionIcon.Search,
                onClick = {
                    onNavItemSelected(NavItem.SEARCH)
                    onSearchClick()
                },
                onLongClick = { onNavItemLongClick(NavItem.SEARCH) },
                onInteraction = onHeaderInteraction,
                onBackClick = onBackToContent,
                isPrimary = selectedNavItem == NavItem.SEARCH,
                isVisualFocusEnabled = isVisualFocusEnabled,
                minWidth = if (showLabels) {
                    ExpandedMenuWidth - 36.dp
                } else {
                    CollapsedMenuWidth - 20.dp
                },
                hideSubtitle = true,
                showLabel = showLabels,
                modifier = Modifier
                    .then(
                        if (showLabels) {
                            Modifier.fillMaxWidth()
                        } else {
                            Modifier.width(
                                CollapsedMenuWidth - 20.dp,
                            )
                        },
                    )
                    .testTag("home-action-search")
                    .focusRequester(searchFocusRequester)
                    .focusProperties {
                        up = order.up(searchFocusRequester)
                        down = order.down(searchFocusRequester)
                        left = FocusRequester.Cancel
                        right = downTarget ?: FocusRequester.Default
                    },
            )
            if (hasUpdate) {
                HomeHeaderActionButton(
                    label = updateActionLabel,
                    subtitle = updateVersionText.orEmpty(),
                    statusLabel = updateStatusLabel,
                    leadingIcon = HeaderActionIcon.Refresh,
                    onClick = {
                        onNavItemSelected(NavItem.UPDATE)
                        onUpdateClick()
                    },
                    onLongClick = { onNavItemLongClick(NavItem.UPDATE) },
                    onInteraction = onHeaderInteraction,
                    onBackClick = onBackToContent,
                    isPrimary = selectedNavItem == NavItem.UPDATE,
                    isVisualFocusEnabled = isVisualFocusEnabled,
                    minWidth = if (showLabels) {
                        ExpandedMenuWidth - 36.dp
                    } else {
                        CollapsedMenuWidth -
                            20.dp
                    },
                    hideSubtitle = true,
                    showLabel = showLabels,
                    modifier = Modifier
                        .then(
                            if (showLabels) {
                                Modifier.fillMaxWidth()
                            } else {
                                Modifier.width(
                                    CollapsedMenuWidth - 20.dp,
                                )
                            },
                        )
                        .testTag("home-action-update")
                        .focusRequester(updateFocusRequester)
                        .focusProperties {
                            up = order.up(updateFocusRequester)
                            down = order.down(updateFocusRequester)
                            left = FocusRequester.Cancel
                            right = downTarget ?: FocusRequester.Default
                        },
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            MenuDivider(showLabels)
            if (showFilters) {
                HomeHeaderActionButton(
                    label = stringResource(R.string.resume_filters),
                    subtitle = "",
                    leadingIcon = HeaderActionIcon.Filters,
                    onClick = onFiltersClick,
                    onInteraction = onHeaderInteraction,
                    onBackClick = onBackToContent,
                    isVisualFocusEnabled = isVisualFocusEnabled,
                    minWidth = if (showLabels) {
                        ExpandedMenuWidth - 36.dp
                    } else {
                        CollapsedMenuWidth - 20.dp
                    },
                    hideSubtitle = true,
                    showLabel = showLabels,
                    modifier = Modifier.fillMaxWidth()
                        .testTag("home-action-filters")
                        .focusRequester(filtersRequester)
                        .focusProperties {
                            up = order.up(filtersRequester)
                            down = order.down(filtersRequester)
                            left = FocusRequester.Cancel
                            right = downTarget ?: FocusRequester.Default
                        },
                )
            }
            HomeHeaderActionButton(
                label = stringResource(R.string.home_nav_settings),
                subtitle = stringResource(R.string.home_nav_settings_subtitle),
                leadingIcon = HeaderActionIcon.Settings,
                onClick = {
                    onNavItemSelected(NavItem.SETTINGS)
                    onSettingsClick()
                },
                onLongClick = { onNavItemLongClick(NavItem.SETTINGS) },
                onInteraction = onHeaderInteraction,
                onBackClick = onBackToContent,
                isPrimary = selectedNavItem == NavItem.SETTINGS,
                isVisualFocusEnabled = isVisualFocusEnabled,
                minWidth = if (showLabels) {
                    ExpandedMenuWidth - 36.dp
                } else {
                    CollapsedMenuWidth - 20.dp
                },
                hideSubtitle = true,
                showLabel = showLabels,
                modifier = Modifier
                    .then(
                        if (showLabels) {
                            Modifier.fillMaxWidth()
                        } else {
                            Modifier.width(
                                CollapsedMenuWidth - 20.dp,
                            )
                        },
                    )
                    .testTag("home-action-settings")
                    .focusRequester(settingsFocusRequester)
                    .focusProperties {
                        up = order.up(settingsFocusRequester)
                        down = order.down(settingsFocusRequester)
                        left = FocusRequester.Cancel
                        right = downTarget ?: FocusRequester.Default
                    },
            )
            HomeHeaderActionButton(
                label = stringResource(
                    if (showLabels) R.string.home_nav_collapse else R.string.home_nav_expand,
                ),
                subtitle = "",
                leadingIcon = if (showLabels) {
                    HeaderActionIcon.MenuCollapse
                } else {
                    HeaderActionIcon.MenuExpand
                },
                onClick = {
                    onHeaderInteraction()
                    onHomeMenuLabelsVisibilitySelected(!showLabels)
                },
                onLongClick = {},
                onInteraction = onHeaderInteraction,
                onBackClick = onBackToContent,
                isVisualFocusEnabled = isVisualFocusEnabled,
                minWidth = if (showLabels) {
                    ExpandedMenuWidth - 36.dp
                } else {
                    CollapsedMenuWidth - 20.dp
                },
                hideSubtitle = true,
                showLabel = showLabels,
                modifier = Modifier
                    .then(
                        if (showLabels) {
                            Modifier.fillMaxWidth()
                        } else {
                            Modifier.width(
                                CollapsedMenuWidth - 20.dp,
                            )
                        },
                    )
                    .testTag("home-action-menu-labels")
                    .focusRequester(menuLabelsFocusRequester)
                    .focusProperties {
                        down = order.down(menuLabelsFocusRequester)
                        up = order.up(menuLabelsFocusRequester)
                        right = downTarget ?: FocusRequester.Default
                        left = FocusRequester.Cancel
                    },
            )
        }
    }
}
