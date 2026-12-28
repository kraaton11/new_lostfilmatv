package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.ui.theme.colors

@Composable
internal fun AppearanceSettingsSection(
    selectedTheme: AppTheme,
    onOpenThemes: () -> Unit,
    railRequester: FocusRequester,
    contentRequesters: Map<String, FocusRequester>,
    onActionFocused: (SettingsFocusTarget) -> Unit,
) {
    val target = SettingsFocusTarget.ThemePicker
    val requester = contentRequesters.getValue(target.toTag())
    SettingsOptionsSection {
        SettingsGroupLabel(stringResource(R.string.settings_design))
        SettingsRowButton(
            title = stringResource(R.string.settings_theme_pick_title),
            value = selectedTheme.label(),
            tag = target.toTag(),
            onClick = onOpenThemes,
            onFocused = { onActionFocused(target) },
            modifier = Modifier.focusRequester(requester).focusProperties {
                left = railRequester
                up = railRequester
                down = contentRequesters.getValue(SettingsFocusTarget.HomeTabs.toTag())
            },
        )
    }
}

@Composable
internal fun ThemePickerOverlay(
    selectedTheme: AppTheme,
    onThemeSelected: (AppTheme) -> Unit,
    onDismiss: () -> Unit,
) {
    // При 720p восемь тем помещаются с шагом 48 dp (42 dp + 6 dp между строками).
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 42.dp) {
        SettingsPickerOverlay(
            title = stringResource(R.string.settings_theme_picker_title),
            tag = "settings-theme-dialog",
            itemCount = AppTheme.entries.size,
            initialIndex = selectedTheme.ordinal,
            onDismiss = onDismiss,
        ) { index, modifier ->
            val theme = AppTheme.entries[index]
            SettingsRowButton(
                title = theme.label(),
                palette = theme,
                value = "",
                radio = true,
                isSelected = theme == selectedTheme,
                tag = "settings-theme-${theme.storageValue}",
                onClick = {
                    onDismiss()
                    onThemeSelected(theme)
                },
                modifier = modifier,
            )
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
