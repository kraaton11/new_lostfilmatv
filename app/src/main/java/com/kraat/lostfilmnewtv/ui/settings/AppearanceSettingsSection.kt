package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.kraat.lostfilmnewtv.ui.components.TvDialog
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.theme.AppTheme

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
        SettingsRowButton(
            title = "Выбрать тему",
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

        Column(
            modifier = Modifier
                .width(420.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
                .testTag("settings-theme-dialog")
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "Выбор темы",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AppTheme.entries.forEachIndexed { index, theme ->
                    SettingsRowButton(
                        title = theme.label(),
                        value = "",
                        radio = true,
                        isSelected = theme == selectedTheme,
                        tag = "settings-theme-${theme.storageValue}",
                        onClick = { onThemeSelected(theme) },
                        modifier = Modifier.focusRequester(requesters.getValue(theme)).focusProperties {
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

internal fun AppTheme.label(): String = when (this) {
    AppTheme.CLASSIC -> "Золотой час"
    AppTheme.AMOLED -> "AMOLED"
    AppTheme.BLUE -> "Синяя"
    AppTheme.NEON -> "Neon"
    AppTheme.GRAPHITE -> "Графит"
    AppTheme.EMERALD -> "Изумруд"
    AppTheme.RED_VELVET -> "Красный бархат"
    AppTheme.PORCELAIN -> "Фарфор"
}
