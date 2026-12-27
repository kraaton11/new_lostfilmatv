package com.kraat.lostfilmnewtv.ui.home

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.ui.components.RemoteColorKey
import com.kraat.lostfilmnewtv.ui.components.TvMenuTitle
import com.kraat.lostfilmnewtv.ui.components.isTvActivationKey
import com.kraat.lostfilmnewtv.ui.components.tvPanelSurface
import com.kraat.lostfilmnewtv.ui.theme.DialogPadding
import com.kraat.lostfilmnewtv.ui.theme.HomeTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmFocus
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.OptionSpacing
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

/** Пункт контекстного меню карточки. [isHeader] — нефокусируемый заголовок группы. */
internal data class HomeCardMenuItem(
    val label: String,
    val isSelected: Boolean = false,
    val isHeader: Boolean = false,
    val enabled: Boolean = true,
    val shortcut: RemoteColorKey? = null,
    @DrawableRes val iconRes: Int? = null,
    val onClick: () -> Unit = {},
)

/** Модальное меню карточки: открывается долгим нажатием OK на постере. */
@Composable
internal fun HomeCardMenu(
    title: String,
    items: List<HomeCardMenuItem>,
    openedByLongPress: Boolean,
    modifier: Modifier = Modifier,
) {
    val firstRequester = remember { FocusRequester() }
    val firstFocusableIndex = items.indexOfFirst { !it.isHeader && it.enabled }
    val lastFocusableIndex = items.indexOfLast { !it.isHeader && it.enabled }
    LaunchedEffect(items.size) { requestFocusWhenReady(firstRequester) }
    var openingPress by remember { mutableStateOf(openedByLongPress) }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                val freshPress = event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0
                val option = items.firstOrNull { it.shortcut?.keyCode == event.nativeKeyEvent.keyCode }
                if (option != null) {
                    if (freshPress && option.enabled) option.onClick()
                    return@onPreviewKeyEvent true
                }
                // Автоповтор и отпускание открывающей кнопки OK не должны выбрать удаление.
                if (!openingPress || !event.key.isTvActivationKey()) return@onPreviewKeyEvent false
                if (freshPress || event.type == KeyEventType.KeyUp) openingPress = false
                !freshPress
            }
            .menuScrim(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 560.dp)
                .width(IntrinsicSize.Max)
                .heightIn(max = maxHeight * 0.9f)
                .testTag("home-card-menu")
                .menuSurface()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(OptionSpacing),
        ) {
            TvMenuTitle(title, maxLines = 2)
            items.forEachIndexed { index, item ->
                if (item.isHeader) {
                    Text(
                        text = item.label,
                        color = HomeTextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                } else {
                    var focused by remember(index) { mutableStateOf(false) }
                    Button(
                        onClick = item.onClick,
                        enabled = item.enabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home-card-menu-item:$index")
                            .menuItemBorder(focused)
                            .onFocusChanged { focused = it.isFocused }
                            .then(
                                if (index == firstFocusableIndex) {
                                    Modifier.focusRequester(firstRequester)
                                } else {
                                    Modifier
                                },
                            )
                            .focusProperties {
                                canFocus = item.enabled
                                left = FocusRequester.Cancel
                                right = FocusRequester.Cancel
                                if (index == firstFocusableIndex) up = FocusRequester.Cancel
                                if (index == lastFocusableIndex) down = FocusRequester.Cancel
                            },
                    ) {
                        item.iconRes?.let { res ->
                            Icon(painterResource(res), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                        }
                        item.shortcut?.let { key ->
                            Box(
                                Modifier.size(9.dp)
                                    .alpha(if (item.enabled) 1f else 0.45f)
                                    .background(key.color, CircleShape),
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            text = item.label + if (item.isSelected) " ✓" else "",
                            maxLines = 2,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun Modifier.menuItemBorder(focused: Boolean): Modifier = border(
    LostFilmFocus.Width,
    if (focused) TextPrimary else Color.Transparent,
    LostFilmShapes.ExtraLarge,
)

@Composable
internal fun Modifier.menuSurface(): Modifier =
    tvPanelSurface(gradient = true).padding(DialogPadding)

@Composable
internal fun Modifier.menuScrim(): Modifier =
    background(LocalLostFilmColors.current.scrim.copy(alpha = 0.7f))
