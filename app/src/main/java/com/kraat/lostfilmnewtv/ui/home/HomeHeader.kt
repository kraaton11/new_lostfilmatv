@file:OptIn(ExperimentalFoundationApi::class)

package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGold
import com.kraat.lostfilmnewtv.ui.theme.HomePanelSurfaceStrong
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes

internal val ExpandedMenuWidth = 174.dp
internal val CollapsedMenuWidth = 68.dp
internal val MenuButtonHeight = 32.dp
internal val MenuButtonContentPadding = 14.dp
private val MenuShape = LostFilmShapes.ExtraLarge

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
    onHistoryClick: () -> Unit,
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
    historyFocusRequester: FocusRequester,
    updateFocusRequester: FocusRequester,
    settingsFocusRequester: FocusRequester,
    menuLabelsFocusRequester: FocusRequester,
    downTarget: FocusRequester?,
    showLabels: Boolean,
    menuLabelsEnabled: Boolean = showLabels,
    onHomeMenuLabelsVisibilitySelected: (Boolean) -> Unit,
    isVisualFocusEnabled: Boolean = true,
    modifier: Modifier = Modifier,
    onContinue: (() -> Unit)? = null,
    continueRequester: FocusRequester? = null,
) {
    val resume = continueRequester.takeIf { onContinue != null }
    val visibleModes = remember(availableModes) {
        buildList {
            add(HomeFeedMode.AllNew)
            add(HomeFeedMode.Favorites)
            add(HomeFeedMode.Movies)
            add(HomeFeedMode.Series)
        }.filter { mode -> mode in availableModes }
    }
    val hasModeToggle = visibleModes.isNotEmpty()
    val firstModeRequester = if (hasModeToggle) modeFocusRequesters[visibleModes.first()] else null
    val lastModeRequester = if (hasModeToggle) modeFocusRequesters[visibleModes.last()] else null
    val hasUpdate = !updateVersionText.isNullOrBlank()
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
            .then(
                if (showLabels) {
                    Modifier.width(
                        ExpandedMenuWidth,
                    )
                } else {
                    Modifier.width(CollapsedMenuWidth)
                },
            )
            .shadow(
                elevation = 22.dp,
                shape = MenuShape,
                spotColor = Color.Black.copy(alpha = 0.82f),
                ambientColor = Color.Black.copy(alpha = 0.76f),
            )
            .background(
                brush = Brush.verticalGradient(
                    0f to LocalLostFilmColors.current.headerSurfaceTop.copy(alpha = 0.902f),
                    0.52f to HomePanelSurfaceStrong.copy(alpha = 0.90f),
                    1f to LocalLostFilmColors.current.headerSurfaceEnd.copy(alpha = 0.949f),
                ),
                shape = MenuShape,
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    0f to LocalLostFilmColors.current.highlight.copy(alpha = 0.12f),
                    0.58f to LocalLostFilmColors.current.highlight.copy(alpha = 0.04f),
                    1f to HomeAccentGold.copy(alpha = 0.16f),
                ),
                shape = MenuShape,
            )
            .padding(horizontal = if (showLabels) 10.dp else 9.dp, vertical = 8.dp),
    ) {
        // Allow for the logo, two dividers and up to eleven buttons.
        val buttonSpacing = if (maxHeight < 462.dp) 2.dp else 4.dp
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
                    nextDownRequester = resume ?: scheduleFocusRequester,
                    upEdgeRequester = menuLabelsFocusRequester,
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
                            up = lastModeRequester ?: searchFocusRequester
                            down = scheduleFocusRequester
                            right = downTarget ?: FocusRequester.Default
                            left = FocusRequester.Cancel
                        },
                )
            }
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
                        up = resume ?: lastModeRequester ?: searchFocusRequester
                        down = if (isAuthenticated) historyFocusRequester else searchFocusRequester
                        right = downTarget ?: FocusRequester.Default
                        left = FocusRequester.Cancel
                    },
            )
            if (isAuthenticated) {
                HomeHeaderActionButton(
                    label = stringResource(R.string.home_nav_history),
                    subtitle = stringResource(R.string.home_nav_history_subtitle),
                    leadingIcon = HeaderActionIcon.History,
                    onClick = {
                        onNavItemSelected(NavItem.HISTORY)
                        onHistoryClick()
                    },
                    onLongClick = { onNavItemLongClick(NavItem.HISTORY) },
                    onInteraction = onHeaderInteraction,
                    onBackClick = onBackToContent,
                    isPrimary = selectedNavItem == NavItem.HISTORY,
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
                        .testTag("home-action-history")
                        .focusRequester(historyFocusRequester)
                        .focusProperties {
                            up = scheduleFocusRequester
                            down = searchFocusRequester
                            right = downTarget ?: FocusRequester.Default
                            left = FocusRequester.Cancel
                        },
                )
            }
            MenuDivider()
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
                        up = if (isAuthenticated) historyFocusRequester else scheduleFocusRequester
                        down = if (hasUpdate) updateFocusRequester else settingsFocusRequester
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
                            up = searchFocusRequester
                            down = settingsFocusRequester
                            left = FocusRequester.Cancel
                            right = downTarget ?: FocusRequester.Default
                        },
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            MenuDivider()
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
                        up = if (hasUpdate) updateFocusRequester else searchFocusRequester
                        down = menuLabelsFocusRequester
                        left = FocusRequester.Cancel
                        right = downTarget ?: FocusRequester.Default
                    },
            )
            HomeHeaderActionButton(
                label = stringResource(
                    if (menuLabelsEnabled) R.string.home_nav_collapse else R.string.home_nav_expand,
                ),
                subtitle = "",
                leadingIcon = if (menuLabelsEnabled) {
                    HeaderActionIcon.MenuCollapse
                } else {
                    HeaderActionIcon.MenuExpand
                },
                onClick = {
                    onHeaderInteraction()
                    onHomeMenuLabelsVisibilitySelected(!menuLabelsEnabled)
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
                        down = firstModeRequester ?: scheduleFocusRequester
                        up = settingsFocusRequester
                        right = downTarget ?: FocusRequester.Default
                        left = FocusRequester.Cancel
                    },
            )
        }
    }
}
