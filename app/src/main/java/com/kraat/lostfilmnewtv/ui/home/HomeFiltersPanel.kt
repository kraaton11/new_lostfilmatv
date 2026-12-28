package com.kraat.lostfilmnewtv.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.components.isTvActivationKey
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors

@Composable
internal fun HomeFiltersPanel(
    filters: HomeFilters,
    modes: List<HomeFeedMode?>,
    initialMode: HomeFeedMode?,
    onClosed: () -> Unit,
) {
    if (modes.isEmpty()) {
        LaunchedEffect(Unit) { onClosed() }
        return
    }
    var section by remember { mutableStateOf(initialMode) }
    val mode = if (section in modes) section else modes.first()
    val left = remember(modes) { modes.associateWith { FocusRequester() } }
    val firstChoice = remember { FocusRequester() }
    var inOptions by remember { mutableStateOf(true) }
    var initialFocusPending by remember { mutableStateOf(true) }
    var openingPress by remember { mutableStateOf(true) }
    var closing by remember { mutableStateOf(false) }
    fun back() {
        if (inOptions) left.getValue(mode).requestFocus() else closing = true
    }

    BackHandler { if (!closing) back() }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(closing) {
        progress.animateTo(if (closing) 0f else 1f, tween(200))
        if (closing) onClosed()
    }
    // При удалении раздела автофокус может успеть перейти в левую колонку.
    val restoreOptions = inOptions
    LaunchedEffect(mode) {
        if (section !in modes) section = mode
        if (restoreOptions) requestFocusWhenReady(firstChoice)
    }
    val colors = LocalLostFilmColors.current
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier.fillMaxSize()
            .testTag("home-filters-scrim")
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusGroup()
            .graphicsLayer { alpha = progress.value }
            .background(Color.Black.copy(alpha = 0.55f))
            // Вне панели целью касания должен быть фон затемнения, а не лента под ним.
            .pointerInput(Unit) {}
            .padding(horizontal = 22.dp, vertical = 18.dp)
            .onPreviewKeyEvent { event ->
                handleFilterKey(event, closing, openingPress, ::back) { openingPress = false }
            },
    ) {
        Column(
            Modifier.fillMaxHeight().fillMaxWidth(0.6f)
                .graphicsLayer { translationX = (progress.value - 1f) * size.width * 0.25f }
                .background(colors.backgroundSurface, shape)
                .border(1.dp, colors.panelBorder, shape).padding(16.dp),
        ) {
            Row(
                Modifier.padding(start = 8.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                FiltersIcon(colors.accent, Modifier.size(30.dp))
                Text(
                    stringResource(R.string.resume_filters),
                    color = colors.textPrimary,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                FilterSections(
                    modes,
                    mode,
                    left,
                    firstChoice,
                    initialFocusPending,
                    Modifier.weight(0.44f),
                ) {
                    section = it
                    inOptions = false
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(colors.panelBorder))
                key(mode) {
                    FilterChoices(
                        filters.groups(mode),
                        firstChoice,
                        left.getValue(mode),
                        Modifier.weight(0.56f),
                        inOptions,
                    ) {
                        initialFocusPending = false
                        inOptions = true
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterSections(
    modes: List<HomeFeedMode?>,
    mode: HomeFeedMode?,
    left: Map<HomeFeedMode?, FocusRequester>,
    firstChoice: FocusRequester,
    initialFocusPending: Boolean,
    modifier: Modifier,
    onFocused: (HomeFeedMode?) -> Unit,
) {
    val colors = LocalLostFilmColors.current
    Column(
        modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        modes.forEachIndexed { index, item ->
            val active = mode == item
            val tint = if (active) colors.accent else colors.textPrimary
            PanelRow(
                Modifier.testTag("filter-section-$item")
                    .focusRequester(left.getValue(item))
                    .focusProperties {
                        canFocus = !initialFocusPending
                        right = firstChoice
                        this.left = FocusRequester.Cancel
                        if (index == 0) up = FocusRequester.Cancel
                        if (index == modes.lastIndex) down = FocusRequester.Cancel
                    }.onFocusChanged {
                        if (it.isFocused) {
                            onFocused(item)
                        }
                    }.height(38.dp)
                    .background(
                        if (active) colors.textSecondary.copy(alpha = 0.22f) else Color.Transparent,
                        RoundedCornerShape(8.dp),
                    ),
                active,
                onClick = {
                    onFocused(item)
                    firstChoice.requestFocus()
                },
            ) {
                if (item == null) {
                    HeaderVectorIcon(HeaderActionIcon.Resume, tint)
                } else {
                    HeaderModeIcon(item, tint)
                }
                Text(
                    item?.segmentLabel() ?: stringResource(R.string.resume_short),
                    Modifier.weight(1f),
                    color = tint,
                    fontSize = 16.sp,
                )
                if (active) Text("›", color = tint, fontSize = 24.sp)
            }
        }
    }
}

@Composable
private fun FilterChoices(
    groups: Map<Int, List<FilterOption>>,
    firstChoice: FocusRequester,
    section: FocusRequester,
    modifier: Modifier,
    inOptions: Boolean,
    onFocus: () -> Unit,
) {
    val colors = LocalLostFilmColors.current
    val first = groups.values.first()
    val target = first.firstOrNull { it.selected } ?: first.first()
    val labels = groups.values.flatten().map { it.label }
    val requesters = remember(labels) { labels.associateWith { FocusRequester() } }
    var focusedLabel by remember { mutableStateOf<Int?>(null) }
    var focusedIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(labels, inOptions) {
        if (inOptions && focusedLabel != null && focusedLabel !in labels) {
            val nearest = labels[focusedIndex.coerceAtMost(labels.lastIndex)]
            requestFocusWhenReady(requesters.getValue(nearest)) { focusedLabel !in labels }
        }
    }
    Column(modifier.verticalScroll(rememberScrollState())) {
        groups.forEach { (title, options) ->
            Text(
                stringResource(title).uppercase(),
                Modifier.padding(
                    start = 10.dp,
                    top = if (options ===
                        first
                    ) {
                        0.dp
                    } else {
                        12.dp
                    },
                    bottom = 4.dp,
                ),
                color = colors.textMuted,
                fontSize = 13.sp,
                letterSpacing = 1.5.sp,
                fontWeight = FontWeight.Bold,
            )
            options.forEach { option ->
                val tint = if (option.selected) colors.accent else colors.textPrimary
                PanelRow(
                    Modifier.testTag("filter-choice-${option.label}")
                        .focusRequester(requesters.getValue(option.label))
                        .then(
                            if (option ===
                                target
                            ) {
                                Modifier.focusRequester(firstChoice)
                            } else {
                                Modifier
                            },
                        )
                        .focusProperties {
                            canFocus = true
                            left = section
                            right = FocusRequester.Cancel
                            if (option === first.first()) up = FocusRequester.Cancel
                            if (option === groups.values.last().last()) down = FocusRequester.Cancel
                        }.onFocusChanged {
                            if (it.isFocused) {
                                focusedLabel = option.label
                                focusedIndex = labels.indexOf(option.label)
                                onFocus()
                            }
                        }.heightIn(min = 31.dp),
                    option.selected,
                    option.select,
                ) {
                    Box(
                        Modifier.size(16.dp).border(1.dp, tint, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (option.selected) Box(Modifier.size(9.dp).background(tint, CircleShape))
                    }
                    Text(stringResource(option.label), color = colors.textPrimary, fontSize = 16.sp)
                }
            }
        }
    }
}

@Composable
private fun PanelRow(
    modifier: Modifier,
    checked: Boolean,
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val border = if (focused) LocalLostFilmColors.current.accent else Color.Transparent
    Row(
        modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
            .semantics { selected = checked }
            .border(2.dp, border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

private fun handleFilterKey(
    event: KeyEvent,
    closing: Boolean,
    openingPress: Boolean,
    back: () -> Unit,
    releaseOpeningPress: () -> Unit,
): Boolean = when {
    closing -> true
    event.key == Key.Back -> {
        if (event.type == KeyEventType.KeyUp) back()
        true
    }
    openingPress && event.key.isTvActivationKey() -> {
        val fresh = event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0
        if (fresh || event.type == KeyEventType.KeyUp) releaseOpeningPress()
        !fresh
    }
    else -> false
}
