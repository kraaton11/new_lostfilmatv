@file:OptIn(ExperimentalFoundationApi::class)

package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGold
import com.kraat.lostfilmnewtv.ui.theme.HomePanelBorder
import com.kraat.lostfilmnewtv.ui.theme.HomeTextMuted
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmFocus
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.logoBitmap

private const val MENU_ICON_SCALE = 1.15f

@Composable
private fun menuForeground(expanded: Boolean, focused: Boolean, active: Boolean): Color {
    val colors = LocalLostFilmColors.current
    return when {
        focused -> colors.onAccent
        !expanded -> if (active) colors.accentGlow else colors.textMuted
        active -> colors.accent
        else -> colors.textPrimary.copy(alpha = 0.90f)
    }
}

@Composable
private fun Modifier.menuFocus(focused: Boolean): Modifier =
    if (focused) background(HomeAccentGold, LostFilmShapes.Small) else this

private fun menuIconScale(expanded: Boolean, focused: Boolean) =
    if (expanded || focused) MENU_ICON_SCALE else 1f

@Composable
internal fun HomeMenuLogo(showLabels: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .padding(start = if (showLabels) MenuButtonContentPadding else 0.dp),
        contentAlignment = if (showLabels) Alignment.CenterStart else Alignment.Center,
    ) {
        if (showLabels) {
            Box(Modifier.width(96.dp)) { LostFilmWordmark() }
        } else {
            val colors = LocalLostFilmColors.current
            Image(
                bitmap = logoBitmap(),
                contentDescription = null,
                colorFilter = if (colors.isAmoled) ColorFilter.tint(colors.accent) else null,
                modifier = Modifier.size(34.dp),
            )
        }
    }
}

@Composable
internal fun MenuDivider(expanded: Boolean) {
    if (expanded) {
        Box(Modifier.height(10.dp))
        return
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 2.dp)
            .height(1.dp)
            .background(HomePanelBorder.copy(alpha = 0.55f)),
    )
}

@Composable
internal fun HomeHeaderModeSegmentedControl(
    buttonSpacing: androidx.compose.ui.unit.Dp,
    currentMode: HomeFeedMode?,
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
    modeSegmentsFocusable: Boolean = true,
    modifier: Modifier = Modifier,
) {
    var focusedMode by remember { mutableStateOf<HomeFeedMode?>(null) }

    Column(
        modifier = modifier
            .then(if (showLabels) Modifier.fillMaxWidth() else Modifier.width(46.dp)),
        verticalArrangement = Arrangement.spacedBy(buttonSpacing),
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
                isFocused = focusedMode == mode,
                onFocusChange = { isFocused ->
                    if (isFocused) {
                        focusedMode = mode
                    } else if (focusedMode == mode) {
                        focusedMode = null
                    }
                },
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
                canTakeFocus = modeSegmentsFocusable,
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

@Suppress("CyclomaticComplexMethod")
@Composable
internal fun HomeModeSegmentButton(
    mode: HomeFeedMode,
    label: String,
    selected: Boolean,
    isFocused: Boolean = false,
    onFocusChange: (Boolean) -> Unit = {},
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
    canTakeFocus: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val showFocusedStyle = isFocused && isVisualFocusEnabled
    val scale by animateFloatAsState(
        targetValue = if (showFocusedStyle) LostFilmFocus.ACTION_SCALE else 1f,
        animationSpec = LostFilmFocus.Bouncy,
        label = "homeModeSegmentScale",
    )
    val contentColor = menuForeground(showLabel, showFocusedStyle, selected)
    Box(
        modifier = modifier
            .height(MenuButtonHeight)
            .semantics {
                this.selected = selected
                if (!showLabel) contentDescription = label
            }
            .testTag(if (selected) "home-mode-toggle" else "home-mode-${mode.storageValue}")
            .focusRequester(focusRequester)
            .focusProperties {
                // Возврат в меню по Back работает и после ввода мышью.
                canFocus = canTakeFocus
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
                    if (event.type == KeyEventType.KeyDown &&
                        event.nativeKeyEvent.repeatCount == 0
                    ) {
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
            .menuFocus(showFocusedStyle)
            .onFocusChanged {
                onFocusChange(it.isFocused)
                if (it.isFocused) onInteraction()
            }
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
            Box(Modifier.scale(menuIconScale(showLabel, showFocusedStyle))) {
                HeaderModeIcon(mode = mode, color = contentColor)
            }
            if (showLabel) {
                Text(
                    text = label,
                    color = contentColor,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

internal enum class HeaderActionIcon {
    Resume,
    Search,
    Calendar,
    History,
    SignIn,
    Refresh,
    Filters,
    Settings,
    MenuCollapse,
    MenuExpand,
}

@Composable
internal fun HomeHeaderActionButton(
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
        targetValue = if (showFocusedStyle) LostFilmFocus.ACTION_SCALE else 1f,
        animationSpec = LostFilmFocus.Bouncy,
        label = "homeActionScale",
    )

    val textColor = menuForeground(showLabel, showFocusedStyle, isPrimary)
    val subtitleColor = if (isPrimary ||
        showFocusedStyle
    ) {
        HomeAccentGold.copy(alpha = 0.80f)
    } else {
        HomeTextMuted
    }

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
                            if (event.type == KeyEventType.KeyDown &&
                                event.nativeKeyEvent.repeatCount == 0
                            ) {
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
            .semantics { if (!showLabel) contentDescription = label }
            .widthIn(min = minWidth)
            .graphicsLayer {
                scaleY = scale
            }
            .menuFocus(showFocusedStyle)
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
                Box(Modifier.scale(menuIconScale(showLabel, showFocusedStyle))) {
                    HeaderVectorIcon(icon = icon, color = textColor)
                }
            }
            if (showLabel) {
                Text(
                    text = label,
                    color = textColor,
                    fontSize = if (compact) 14.sp else 16.sp,
                    fontWeight = FontWeight.SemiBold,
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
internal fun HomeFeedMode.segmentLabel(): String = when (this) {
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
