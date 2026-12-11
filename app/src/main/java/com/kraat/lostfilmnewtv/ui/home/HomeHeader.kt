@file:OptIn(ExperimentalFoundationApi::class)

package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.theme.FocusBackground
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGold
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGoldGlow
import com.kraat.lostfilmnewtv.ui.theme.HomePanelBorder
import com.kraat.lostfilmnewtv.ui.theme.HomePanelSurfaceStrong
import com.kraat.lostfilmnewtv.ui.theme.HomeTextMuted
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes

internal val ExpandedMenuWidth = 174.dp
internal val CollapsedMenuWidth = 68.dp
private val MenuButtonHeight = 35.dp
private val MenuButtonContentPadding = 14.dp
private val MenuShape = LostFilmShapes.ExtraLarge
private val MenuButtonShape = LostFilmShapes.Medium

@Composable
fun HomeHeader(
    selectedMode: HomeFeedMode,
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
) {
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
    val initialFocusRequester = firstModeRequester ?: searchFocusRequester

    LaunchedEffect(Unit) {
        initialFocusRequester.requestFocus()
    }

    Box(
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
        Column(
            modifier = Modifier.fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HomeMenuLogo(showLabels = showLabels)
            if (hasModeToggle) {
                HomeHeaderModeSegmentedControl(
                    currentMode = selectedMode,
                    availableModes = visibleModes,
                    modeFocusRequesters = modeFocusRequesters,
                    leftEdgeRequester = null,
                    rightEdgeRequester = downTarget,
                    nextDownRequester = scheduleFocusRequester,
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
                minWidth = if (showLabels) ExpandedMenuWidth - 36.dp else CollapsedMenuWidth - 20.dp,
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
                        up = lastModeRequester ?: searchFocusRequester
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
                minWidth = if (showLabels) ExpandedMenuWidth - 36.dp else CollapsedMenuWidth - 20.dp,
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
                minWidth = if (showLabels) ExpandedMenuWidth - 36.dp else CollapsedMenuWidth - 20.dp,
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
                leadingIcon = if (menuLabelsEnabled) HeaderActionIcon.MenuCollapse else HeaderActionIcon.MenuExpand,
                onClick = {
                    onHeaderInteraction()
                    onHomeMenuLabelsVisibilitySelected(!menuLabelsEnabled)
                },
                onLongClick = {},
                onInteraction = onHeaderInteraction,
                onBackClick = onBackToContent,
                isVisualFocusEnabled = isVisualFocusEnabled,
                minWidth = if (showLabels) ExpandedMenuWidth - 36.dp else CollapsedMenuWidth - 20.dp,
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

@Composable
private fun HomeMenuLogo(showLabels: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .padding(horizontal = if (showLabels) 12.dp else 0.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (showLabels) {
            LostFilmWordmark()
        } else {
            Image(
                painter = painterResource(id = R.drawable.ic_lf_logo),
                contentDescription = null,
                modifier = Modifier.size(34.dp),
            )
        }
    }
}

@Composable
private fun MenuDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .height(1.dp)
            .background(HomePanelBorder.copy(alpha = 0.55f)),
    )
}

@Composable
private fun HomeHeaderModeSegmentedControl(
    currentMode: HomeFeedMode,
    availableModes: List<HomeFeedMode>,
    modeFocusRequesters: Map<HomeFeedMode, FocusRequester>,
    leftEdgeRequester: FocusRequester?,
    rightEdgeRequester: FocusRequester?,
    nextDownRequester: FocusRequester,
    upEdgeRequester: FocusRequester?,
    onModeClick: (HomeFeedMode) -> Unit,
    onModeLongClick: (HomeFeedMode) -> Unit,
    onInteraction: () -> Unit,
    onBackClick: () -> Boolean,
    showLabels: Boolean,
    isVisualFocusEnabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val shape = MenuButtonShape

    Column(
        modifier = modifier
            .then(if (showLabels) Modifier.fillMaxWidth() else Modifier.width(46.dp)),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        availableModes.forEachIndexed { index, mode ->
            val requester = modeFocusRequesters.getValue(mode)
            val leftRequester = leftEdgeRequester
            val downRequester = if (index == availableModes.lastIndex) {
                nextDownRequester
            } else {
                modeFocusRequesters[availableModes[index + 1]]
            }
            HomeModeSegmentButton(
                mode = mode,
                label = mode.segmentLabel(),
                selected = currentMode == mode,
                focusRequester = requester,
                leftRequester = leftRequester,
                rightRequester = rightEdgeRequester,
                downTarget = downRequester,
                upTarget = if (index ==
                    0
                ) {
                    upEdgeRequester
                } else {
                    modeFocusRequesters[availableModes[index - 1]]
                },
                onClick = { onModeClick(mode) },
                onLongClick = { onModeLongClick(mode) },
                onInteraction = onInteraction,
                onBackClick = onBackClick,
                showLabel = showLabels,
                isVisualFocusEnabled = isVisualFocusEnabled,
                modifier = if (showLabels) {
                    Modifier.fillMaxWidth()
                } else {
                    Modifier.width(
                        CollapsedMenuWidth - 20.dp,
                    )
                },
            )
        }
    }
}

@Composable
private fun HomeModeSegmentButton(
    mode: HomeFeedMode,
    label: String,
    selected: Boolean,
    focusRequester: FocusRequester,
    leftRequester: FocusRequester?,
    rightRequester: FocusRequester?,
    downTarget: FocusRequester?,
    upTarget: FocusRequester?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onInteraction: () -> Unit,
    onBackClick: () -> Boolean,
    showLabel: Boolean,
    isVisualFocusEnabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val showFocusedStyle = isFocused && isVisualFocusEnabled
    val scale by animateFloatAsState(
        targetValue = if (showFocusedStyle) 1.04f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "homeModeSegmentScale",
    )
    val shape = MenuButtonShape
    val active = selected || showFocusedStyle
    val contentColor = if (active) HomeAccentGoldGlow else HomeTextMuted
    Box(
        modifier = modifier
            .height(MenuButtonHeight)
            .testTag(if (selected) "home-mode-toggle" else "home-mode-${mode.storageValue}")
            .focusRequester(focusRequester)
            .focusProperties {
                left = leftRequester ?: FocusRequester.Cancel
                rightRequester?.let { right = it }
                upTarget?.let { up = it }
                downTarget?.let { down = it }
            }
            .onPreviewKeyEvent { event ->
                if (event.key == Key.DirectionRight && event.type == KeyEventType.KeyDown) {
                    onInteraction()
                    return@onPreviewKeyEvent onBackClick()
                }
                if (event.key.isHeaderActivationKey()) {
                    if (event.type == KeyEventType.KeyDown) {
                        onInteraction()
                        onClick()
                    }
                    return@onPreviewKeyEvent true
                }
                if (event.type == KeyEventType.KeyDown && event.key.isHeaderInteractionKey()) {
                    onInteraction()
                }
                false
            }
            .graphicsLayer {
                scaleY = scale
            }
            .background(
                brush = Brush.verticalGradient(
                    0f to FocusBackground.copy(alpha = if (active) 0.78f else 0.28f),
                    1f to HomePanelSurfaceStrong.copy(alpha = if (active) 0.92f else 0.48f),
                ),
                shape = shape,
            )
            .border(
                width = 1.dp,
                color = if (active) {
                    HomeAccentGold.copy(
                        alpha = 0.84f,
                    )
                } else {
                    HomePanelBorder.copy(alpha = 0.10f)
                },
                shape = shape,
            )
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onInteraction()
            }
            .focusable()
            .combinedClickable(
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .then(if (showLabel) Modifier.fillMaxWidth() else Modifier)
                .padding(horizontal = if (showLabel) MenuButtonContentPadding else 0.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeaderModeIcon(mode = mode, color = contentColor)
            if (showLabel) {
                Text(
                    text = label,
                    color = contentColor,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

internal enum class HeaderActionIcon {
    Search,
    Calendar,
    History,
    Refresh,
    Settings,
    MenuCollapse,
    MenuExpand,
}

@Composable
private fun HomeHeaderActionButton(
    label: String,
    subtitle: String,
    statusLabel: String? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onInteraction: () -> Unit = {},
    onBackClick: () -> Boolean = { false },
    modifier: Modifier = Modifier,
    isPrimary: Boolean = false,
    observeKeyInteractions: Boolean = true,
    minWidth: androidx.compose.ui.unit.Dp = 156.dp,
    compact: Boolean = false,
    hideSubtitle: Boolean = false,
    leadingIcon: HeaderActionIcon? = null,
    showLabel: Boolean = true,
    isVisualFocusEnabled: Boolean = true,
) {
    var isFocused by remember { mutableStateOf(false) }
    val showFocusedStyle = isFocused && isVisualFocusEnabled
    val scale by animateFloatAsState(
        targetValue = if (showFocusedStyle) 1.04f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "homeActionScale",
    )

    val borderColor = when {
        isPrimary || showFocusedStyle -> HomeAccentGold.copy(alpha = 0.86f)
        else -> HomePanelBorder.copy(alpha = 0.10f)
    }
    val textColor = if (isPrimary || showFocusedStyle) HomeAccentGoldGlow else HomeTextMuted
    val subtitleColor = if (isPrimary ||
        showFocusedStyle
    ) {
        HomeAccentGold.copy(alpha = 0.80f)
    } else {
        HomeTextMuted
    }
    val shape = MenuButtonShape

    Box(
        modifier = modifier
            .then(
                if (observeKeyInteractions) {
                    Modifier.onPreviewKeyEvent { event ->
                        if (event.key == Key.DirectionRight && event.type == KeyEventType.KeyDown) {
                            onInteraction()
                            return@onPreviewKeyEvent onBackClick()
                        }
                        if (event.key.isHeaderActivationKey()) {
                            if (event.type == KeyEventType.KeyDown) {
                                onInteraction()
                                onClick()
                            }
                            return@onPreviewKeyEvent true
                        }
                        if (event.type == KeyEventType.KeyDown &&
                            event.key.isHeaderInteractionKey()
                        ) {
                            onInteraction()
                        }
                        false
                    }
                } else {
                    Modifier
                },
            )
            .height(if (compact) 38.dp else MenuButtonHeight)
            .widthIn(min = minWidth)
            .graphicsLayer {
                scaleY = scale
            }
            .background(
                brush = Brush.verticalGradient(
                    0f to
                        FocusBackground.copy(
                            alpha = if (isPrimary ||
                                showFocusedStyle
                            ) {
                                0.76f
                            } else {
                                0.24f
                            },
                        ),
                    1f to
                        HomePanelSurfaceStrong.copy(
                            alpha = if (isPrimary ||
                                showFocusedStyle
                            ) {
                                0.90f
                            } else {
                                0.46f
                            },
                        ),
                ),
                shape = shape,
            )
            .border(1.dp, borderColor, shape)
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) {
                    onInteraction()
                }
            }
            .focusable()
            .combinedClickable(
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(
                start = if (showLabel) MenuButtonContentPadding else 0.dp,
                end = if (showLabel) 8.dp else 0.dp,
                top = 3.dp,
                bottom = 3.dp,
            ),
        contentAlignment = if (showLabel) Alignment.CenterStart else Alignment.Center,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leadingIcon?.let { icon ->
                HeaderVectorIcon(icon = icon, color = textColor)
            }
            if (showLabel) {
                Text(
                    text = label,
                    color = textColor,
                    fontSize = if (compact) 14.sp else 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (showLabel) {
                statusLabel?.let { status ->
                    Text(
                        text = status,
                        modifier = Modifier
                            .size(1.dp)
                            .alpha(0f),
                        color = subtitleColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (showLabel) {
                Text(
                    text = subtitle,
                    modifier = if (hideSubtitle) {
                        Modifier
                            .size(1.dp)
                            .alpha(0f)
                    } else {
                        Modifier
                    },
                    color = subtitleColor,
                    fontSize = if (compact) 8.sp else 11.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun HomeFeedMode.segmentLabel(): String = when (this) {
    HomeFeedMode.AllNew -> stringResource(R.string.home_mode_new)
    HomeFeedMode.Favorites -> stringResource(R.string.home_mode_favorites)
    HomeFeedMode.Movies -> stringResource(R.string.home_mode_movies)
    HomeFeedMode.Series -> stringResource(R.string.home_mode_series)
}

private fun Key.isHeaderInteractionKey(): Boolean = when (this) {
    Key.DirectionUp,
    Key.DirectionDown,
    Key.DirectionLeft,
    Key.DirectionRight,
    Key.DirectionCenter,
    Key.Enter,
    Key.NumPadEnter,
    -> true

    else -> false
}

private fun Key.isHeaderActivationKey(): Boolean = when (this) {
    Key.DirectionCenter,
    Key.Enter,
    Key.NumPadEnter,
    -> true

    else -> false
}
