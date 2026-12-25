package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.components.TvDialog
import com.kraat.lostfilmnewtv.ui.components.TvDialogPanel
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.ui.theme.OptionSpacing
import com.kraat.lostfilmnewtv.ui.theme.colors

@Composable
internal fun AppearanceSettingsSection(
    selectedTheme: AppTheme,
    onThemeSelected: (AppTheme) -> Unit,
    railRequester: FocusRequester,
    contentRequesters: Map<String, FocusRequester>,
    onActionFocused: (SettingsFocusTarget) -> Unit,
) {
    val target = SettingsFocusTarget.ThemePicker
    val requester = contentRequesters.getValue(target.toTag())
    var isPickerOpen by rememberSaveable { mutableStateOf(false) }
    var restoreFocus by remember { mutableStateOf(false) }

    LaunchedEffect(isPickerOpen) {
        if (!isPickerOpen && restoreFocus) {
            requestFocusWhenReady(requester)
            restoreFocus = false
        }
    }

    SettingsOptionsSection {
        SettingsGroupLabel(stringResource(R.string.settings_design))
        SettingsRowButton(
            title = stringResource(R.string.settings_theme_pick_title),
            value = selectedTheme.label(),
            tag = target.toTag(),
            onClick = { isPickerOpen = true },
            onFocused = { onActionFocused(target) },
            modifier = Modifier.focusRequester(requester).focusProperties {
                left = railRequester
                up = railRequester
                down = contentRequesters.getValue(SettingsFocusTarget.HomeFavoritesToggle.toTag())
            },
        )
    }

    if (isPickerOpen) {
        val closePicker = {
            restoreFocus = true
            isPickerOpen = false
        }
        ThemePickerDialog(
            selectedTheme = selectedTheme,
            onDismiss = closePicker,
            onThemeSelected = { theme ->
                closePicker()
                onThemeSelected(theme)
            },
        )
    }
}

@Composable
private fun ThemePickerDialog(
    selectedTheme: AppTheme,
    onDismiss: () -> Unit,
    onThemeSelected: (AppTheme) -> Unit,
) {
    TvDialog(onDismissRequest = onDismiss) {
        val requesters = remember { AppTheme.entries.associateWith { FocusRequester() } }
        LaunchedEffect(selectedTheme) {
            requestFocusWhenReady(requesters.getValue(selectedTheme))
        }

        TvDialogPanel(
            title = stringResource(R.string.settings_theme_picker_title),
            modifier = Modifier.testTag("settings-theme-dialog"),
            width = 420.dp,
            padding = 16.dp,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(OptionSpacing),
            ) {
                AppTheme.entries.forEachIndexed { index, theme ->
                    SettingsRowButton(
                        title = theme.label(),
                        palette = theme,
                        value = "",
                        radio = true,
                        isSelected = theme == selectedTheme,
                        tag = "settings-theme-${theme.storageValue}",
                        onClick = { onThemeSelected(theme) },
                        modifier = Modifier.focusRequester(
                            requesters.getValue(theme),
                        ).focusProperties {
                            up = AppTheme.entries.getOrNull(index - 1)
                                ?.let(requesters::getValue) ?: FocusRequester.Cancel
                            down = AppTheme.entries.getOrNull(index + 1)
                                ?.let(requesters::getValue) ?: FocusRequester.Cancel
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun AppTheme.label(): String = when (this) {
    AppTheme.CLASSIC -> stringResource(R.string.settings_theme_golden_hour)
    AppTheme.AMOLED -> "AMOLED"
    AppTheme.BLUE -> stringResource(R.string.settings_theme_blue)
    AppTheme.NEON -> "Neon"
    AppTheme.GRAPHITE -> stringResource(R.string.settings_theme_graphite)
    AppTheme.EMERALD -> stringResource(R.string.settings_theme_emerald)
    AppTheme.RED_VELVET -> stringResource(R.string.settings_theme_red_velvet)
    AppTheme.PORCELAIN -> stringResource(R.string.settings_theme_porcelain)
}

@Composable
internal fun ThemeSwatches(palette: AppTheme?, secondary: Color) {
    if (palette != null) {
        val sample = palette.colors()
        listOf(
            sample.backgroundPrimary,
            sample.backgroundSurface,
            sample.accent,
            sample.textPrimary,
        )
            .forEach { color ->
                Canvas(Modifier.size(20.dp)) {
                    drawCircle(color, 8.dp.toPx())
                    drawCircle(secondary, 8.dp.toPx(), style = Stroke(1.dp.toPx()))
                }
            }
    }
}
