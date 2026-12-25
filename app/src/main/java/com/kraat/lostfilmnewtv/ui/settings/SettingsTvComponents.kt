package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.ui.components.tvTextFieldColors
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGold
import com.kraat.lostfilmnewtv.ui.theme.HomePanelSurface
import com.kraat.lostfilmnewtv.ui.theme.HomeTextMuted
import com.kraat.lostfilmnewtv.ui.theme.HomeTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LabelSpacing
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmFocus
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.OptionSpacing
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary
import com.kraat.lostfilmnewtv.ui.theme.optionDescription
import com.kraat.lostfilmnewtv.ui.theme.optionSurface

private val OptionHorizontalPadding = 12.dp
private val MenuButtonPadding = PaddingValues(horizontal = OptionHorizontalPadding, vertical = 3.dp)
private val RowButtonPadding = PaddingValues(horizontal = OptionHorizontalPadding, vertical = 4.dp)

@Composable
internal fun SettingsIcon(iconPath: String, color: Color, iconSize: Dp) {
    val path = remember(iconPath) { PathParser().parsePathString(iconPath).toPath() }
    Canvas(Modifier.size(iconSize)) {
        scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) {
            drawPath(path, color, style = Stroke(1.8f))
        }
    }
}

@Composable
fun SettingsTvButton(
    text: String,
    iconPath: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    enabled: Boolean = true,
    summary: String? = null,
    tag: String? = null,
    summaryTag: String? = null,
    onFocused: (() -> Unit)? = null,
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused && enabled) 1.01f else 1f,
        animationSpec = LostFilmFocus.Steady,
        label = "buttonScale",
    )

    val colors = LocalLostFilmColors.current
    val textColor = when {
        !enabled -> HomeTextMuted
        isFocused -> colors.onAccent
        isSelected -> colors.accent
        else -> TextPrimary
    }
    val summaryColor = colors.optionDescription(isFocused)
    val shape = LostFilmShapes.Medium

    Button(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        contentPadding = MenuButtonPadding,
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.optionSurface(isFocused, Color.Transparent),
            disabledContainerColor = Color.Transparent,
            disabledContentColor = textColor,
        ),
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocused?.invoke()
            }
            .focusProperties { canFocus = enabled }
            .semantics { selected = isSelected }
            .then(if (tag != null) Modifier.testTag(tag) else Modifier),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val marker = if (isSelected && !isFocused) colors.accent else Color.Transparent
            Spacer(Modifier.size(4.dp, 34.dp).background(marker, LostFilmShapes.Pill))
            SettingsIcon(iconPath, textColor, 22.dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 2.dp),
                verticalArrangement = Arrangement.spacedBy(LabelSpacing),
                horizontalAlignment = Alignment.Start,
            ) {
                Text(
                    text = text,
                    color = textColor,
                    style = LocalTextStyle.current.merge(LostFilmTypography.OptionTitle),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (summary != null) {
                    Text(
                        text = summary,
                        color = summaryColor,
                        style = LocalTextStyle.current.merge(LostFilmTypography.MenuSummary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (summaryTag !=
                            null
                        ) {
                            Modifier.testTag(summaryTag)
                        } else {
                            Modifier
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsOverviewCard(
    title: String? = null,
    subtitle: String? = null,
    tag: String = "settings-overview-card",
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(tag)
            .focusable(false)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(LabelSpacing)) {
            if (title != null) {
                Text(
                    text = title,
                    color = TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            subtitle?.let {
                Text(
                    text = it,
                    color = HomeTextMuted,
                    fontSize = 14.sp,
                )
            }
        }
        content()
    }
}

@Composable
fun SettingsOverviewValue(text: String, color: Color = HomeTextSecondary) {
    Text(
        text = text,
        color = color,
        fontSize = 15.sp,
    )
}

@Composable
fun SettingsRowButton(
    title: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    palette: AppTheme? = null,
    radio: Boolean = false,
    toggle: Boolean = false,
    tag: String? = null,
    isSelected: Boolean = false,
    enabled: Boolean = true,
    onFocused: (() -> Unit)? = null,
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused && enabled) LostFilmFocus.ROW_SCALE else 1f,
        animationSpec = LostFilmFocus.Steady,
        label = "settingsRowScale",
    )
    val shape = LostFilmShapes.Medium
    val colors = LocalLostFilmColors.current
    val textColor = if (isFocused) colors.onAccent else TextPrimary
    val secondary = colors.optionDescription(isFocused)
    val valueColor = if (isFocused) colors.onAccent else HomeAccentGold

    Button(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        contentPadding = RowButtonPadding,
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.optionSurface(isFocused, colors.panelSurfaceStrong),
            disabledContainerColor = HomePanelSurface.copy(alpha = 0.58f),
            disabledContentColor = HomeTextMuted,
        ),
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .border(1.dp, if (isFocused) Color.Transparent else colors.panelBorder, shape)
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocused?.invoke()
            }
            .focusProperties { canFocus = enabled }
            .semantics { selected = isSelected }
            .then(if (tag != null) Modifier.testTag(tag) else Modifier),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val optionAccent = if (isSelected) valueColor else secondary.copy(alpha = 0.65f)
            if (radio) {
                Canvas(Modifier.size(20.dp)) {
                    drawCircle(
                        color = optionAccent,
                        radius = size.minDimension / 2 - 1.dp.toPx(),
                        style = Stroke(2.dp.toPx()),
                    )
                    if (isSelected) drawCircle(optionAccent, radius = 4.5.dp.toPx())
                }
                Spacer(Modifier.width(10.dp))
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(LabelSpacing),
            ) {
                Text(
                    text = title,
                    color = if (enabled) textColor else HomeTextMuted,
                    style = LocalTextStyle.current.merge(LostFilmTypography.OptionTitle),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (description != null) {
                    Text(
                        text = description,
                        color = secondary,
                        style = LocalTextStyle.current.merge(LostFilmTypography.OptionDescription),
                    )
                }
            }
            ThemeSwatches(palette, secondary)
            RowValue(toggle, isFocused, isSelected, optionAccent, value, valueColor)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    tag: String? = null,
    isPassword: Boolean = false,
    nextField: FocusRequester? = null,
    isLogin: Boolean = false,
    rail: FocusRequester? = null,
    showPassword: Boolean = false,
    onFocused: (() -> Unit)? = null,
) {
    // Перемещение фокуса пультом не должно начинать сеанс ввода.
    var editing by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val interactions = remember { MutableInteractionSource() }
    val imeVisible = WindowInsets.isImeVisible
    var hadKeyboard by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible, editing) {
        if (editing && hadKeyboard && !imeVisible) editing = false
        hadKeyboard = editing && imeVisible
    }
    fun startEditing() {
        if (editing) keyboard?.show() else editing = true
    }
    LaunchedEffect(interactions, keyboard) {
        interactions.interactions.collect {
            if (it is PressInteraction.Release) startEditing()
        }
    }
    OutlinedTextField(
        readOnly = !editing,
        interactionSource = interactions,
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        visualTransformation = if (isPassword &&
            !showPassword
        ) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        keyboardOptions = fieldOptions(isPassword, isLogin, nextField),
        keyboardActions = KeyboardActions(
            onNext = {
                editing = false
                nextField?.requestFocus()
            },
            onDone = {
                keyboard?.hide()
                editing = false
            },
        ),
        label = { Text(text = label) },
        colors = tvTextFieldColors(),
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged {
                if (it.isFocused) onFocused?.invoke() else editing = false
            }
            .fieldKeys(editing, rail, ::startEditing)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier),
    )
}

@Composable
internal fun SettingsOptionGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.focusGroup(),
        verticalArrangement = Arrangement.spacedBy(OptionSpacing),
        content = content,
    )
}

@Composable
private fun RowValue(
    toggle: Boolean,
    isFocused: Boolean,
    isSelected: Boolean,
    optionAccent: Color,
    value: String,
    valueColor: Color,
) {
    if (toggle) {
        Spacer(Modifier.width(16.dp))
        val thumbColor = if (isFocused) HomeAccentGold else HomePanelSurface
        Canvas(Modifier.size(46.dp, 24.dp)) {
            drawRoundRect(
                color = optionAccent,
                cornerRadius = CornerRadius(size.height / 2),
            )
            val thumbX = if (isSelected) size.width - size.height / 2 else size.height / 2
            drawCircle(
                thumbColor,
                radius = 9.dp.toPx(),
                center = Offset(
                    thumbX,
                    size.height / 2,
                ),
            )
        }
    } else if (value.isNotBlank()) {
        Spacer(Modifier.width(18.dp))
        Text(
            text = value,
            color = valueColor,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun Modifier.fieldKeys(editing: Boolean, rail: FocusRequester?, startEditing: () -> Unit) =
    onPreviewKeyEvent { event ->
        when (event.key) {
            Key.DirectionLeft -> !editing && rail?.requestFocus() == true
            Key.DirectionRight -> !editing
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                if (event.type == KeyEventType.KeyUp) startEditing()
                true
            }
            else -> false
        }
    }

private fun fieldOptions(isPassword: Boolean, isLogin: Boolean, nextField: FocusRequester?) =
    KeyboardOptions(
        keyboardType = when {
            isPassword -> KeyboardType.Password
            isLogin -> KeyboardType.Text
            else -> KeyboardType.Uri
        },
        autoCorrectEnabled = false,
        imeAction = if (nextField == null) ImeAction.Done else ImeAction.Next,
    )
