package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.data.parser.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady

@Composable
internal fun LostFilmServerSettingsSection(
    appliedLostFilmHost: String,
    onStartPhoneAddressInput: () -> Unit,
    focusSaveAfterPhoneInput: Boolean,
    onPhoneAddressHandled: () -> Unit,
    railRequester: FocusRequester,
    lostFilmHost: String,
    lostFilmHostStatusText: String?,
    activeLostFilmHost: String,
    isCheckingLostFilmHost: Boolean,
    isLostFilmAutomaticMirror: Boolean,
    onCheckLostFilmHostClick: () -> Unit,
    onSelectLostFilmMirror: (String) -> Unit,
    onToggleLostFilmAutomaticMirror: () -> Unit,
    onLostFilmHostChanged: (String) -> Unit,
    onSaveLostFilmHostClick: () -> Unit,
    onResetLostFilmHostClick: () -> Unit,
    contentRequesters: Map<String, FocusRequester>,
    onActionFocused: (SettingsFocusTarget) -> Unit,
) {
    val phoneTarget = SettingsFocusTarget.LostFilmPhoneAddress
    val saveRequester = contentRequesters.getValue(SettingsFocusTarget.LostFilmHostSave.toTag())
    val saveVisibility = remember { BringIntoViewRequester() }
    LaunchedEffect(focusSaveAfterPhoneInput) {
        if (focusSaveAfterPhoneInput) {
            saveVisibility.bringIntoView()
            requestFocusWhenReady(saveRequester)
            onPhoneAddressHandled()
        }
    }
    SettingsOptionsSection {
        SettingsOverviewCard(
            title = "Зеркало LostFilm",
            subtitle = "Активный сервер: ${activeLostFilmHost.substringAfter("://")}",
        )
        Column(modifier = Modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LostFilmBaseUrl.selectableMirrors.forEach { url ->
                val target = SettingsFocusTarget.LostFilmMirror(url)
                SettingsRowButton(
                    title = url.substringAfter("://").removePrefix("www."),
                    value = if (url == activeLostFilmHost) "Активен" else "",
                    radio = true,
                    isSelected = url == activeLostFilmHost,
                    onClick = { onSelectLostFilmMirror(url) },
                    tag = target.toTag(),
                    onFocused = { onActionFocused(target) },
                    modifier = Modifier.focusRequester(contentRequesters.getValue(target.toTag()))
                        .focusProperties { left = railRequester },
                )
            }
            val automaticTarget = SettingsFocusTarget.LostFilmAutomaticMirror
            SettingsRowButton(
                title = "Автопереключение",
                description = "При сбое загрузки публичных страниц проверить другой сервер.",
                value = if (isLostFilmAutomaticMirror) "Включено" else "Выключено",
                toggle = true,
                isSelected = isLostFilmAutomaticMirror,
                onClick = onToggleLostFilmAutomaticMirror,
                tag = automaticTarget.toTag(),
                onFocused = { onActionFocused(automaticTarget) },
                modifier = Modifier.focusRequester(
                    contentRequesters.getValue(automaticTarget.toTag()),
                )
                    .focusProperties { left = railRequester },
            )
            val checkTarget = SettingsFocusTarget.LostFilmHostCheck
            val checkAddress = normalizeLostFilmHost(
                lostFilmHost,
            )?.substringAfter("://")?.substringAfterLast('@')
            val checkStatus =
                lostFilmHostStatusText ?: if (checkAddress != null && !isCheckingLostFilmHost) {
                    "Адрес ещё не проверен"
                } else {
                    null
                }
            SettingsRowButton(
                title = "Проверить доступность",
                description = listOfNotNull(checkAddress, checkStatus)
                    .joinToString(" · ").ifBlank { null },
                value = if (isCheckingLostFilmHost) "Проверяем…" else "",
                onClick = onCheckLostFilmHostClick,
                tag = checkTarget.toTag(),
                onFocused = { onActionFocused(checkTarget) },
                modifier = Modifier.focusRequester(contentRequesters.getValue(checkTarget.toTag()))
                    .focusProperties { left = railRequester },
            )
            SettingsRowButton(
                title = "Ввести адрес с телефона",
                value = "",
                onClick = onStartPhoneAddressInput,
                tag = phoneTarget.toTag(),
                onFocused = { onActionFocused(phoneTarget) },
                modifier = Modifier.focusRequester(contentRequesters.getValue(phoneTarget.toTag()))
                    .focusProperties { left = railRequester },
            )
            SettingsTextField(
                value = lostFilmHost,
                onValueChange = onLostFilmHostChanged,
                label = "Свой адрес",
                tag = SettingsFocusTarget.LostFilmHost.toTag(),
                onFocused = { onActionFocused(SettingsFocusTarget.LostFilmHost) },
                modifier = Modifier
                    .focusRequester(
                        contentRequesters.getValue(SettingsFocusTarget.LostFilmHost.toTag()),
                    )
                    .onPreviewKeyEvent { event ->
                        val target = when (event.key) {
                            Key.DirectionUp -> phoneTarget
                            Key.DirectionDown -> SettingsFocusTarget.LostFilmHostSave
                            else -> null
                        }
                        if (target != null && event.type == KeyEventType.KeyDown) {
                            contentRequesters.getValue(target.toTag()).requestFocus()
                        } else {
                            false
                        }
                    },
            )
            if (lostFilmHost != appliedLostFilmHost &&
                (normalizeLostFilmHost(lostFilmHost) ?: lostFilmHost.trim()) != appliedLostFilmHost
            ) {
                SettingsOverviewValue(text = "Адрес изменён. Сохраните, чтобы применить.")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SettingsRowButton(
                    title = "Сохранить",
                    description = "Применить указанный адрес хоста.",
                    value = "",
                    onClick = onSaveLostFilmHostClick,
                    tag = SettingsFocusTarget.LostFilmHostSave.toTag(),
                    onFocused = { onActionFocused(SettingsFocusTarget.LostFilmHostSave) },
                    modifier = Modifier
                        .weight(1f)
                        .bringIntoViewRequester(saveVisibility)
                        .focusRequester(saveRequester)
                        .focusProperties {
                            left = railRequester
                            up =
                                contentRequesters.getValue(SettingsFocusTarget.LostFilmHost.toTag())
                            down =
                                contentRequesters.getValue(SettingsFocusTarget.AccountAuth.toTag())
                        },
                )
                SettingsRowButton(
                    title = "Сбросить",
                    description = "Вернуть адрес по умолчанию (lostfilm.today).",
                    value = "",
                    onClick = onResetLostFilmHostClick,
                    tag = SettingsFocusTarget.LostFilmHostReset.toTag(),
                    onFocused = { onActionFocused(SettingsFocusTarget.LostFilmHostReset) },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(
                            contentRequesters.getValue(
                                SettingsFocusTarget.LostFilmHostReset.toTag(),
                            ),
                        )
                        .focusProperties {
                            left =
                                contentRequesters.getValue(
                                    SettingsFocusTarget.LostFilmHostSave.toTag(),
                                )
                            up =
                                contentRequesters.getValue(SettingsFocusTarget.LostFilmHost.toTag())
                            down =
                                contentRequesters.getValue(SettingsFocusTarget.AccountAuth.toTag())
                        },
                )
            }
        }
    }
}
