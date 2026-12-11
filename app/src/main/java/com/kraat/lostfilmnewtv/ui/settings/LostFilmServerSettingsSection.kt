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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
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
            title = stringResource(R.string.settings_mirror_title),
            subtitle = stringResource(
                R.string.settings_mirror_active_server,
                activeLostFilmHost.substringAfter("://"),
            ),
        )
        Column(modifier = Modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LostFilmBaseUrl.selectableMirrors.forEach { url ->
                val target = SettingsFocusTarget.LostFilmMirror(url)
                val mirrorStateText = stringResource(
                    if (url == activeLostFilmHost) {
                        R.string.settings_mirror_active
                    } else {
                        R.string.settings_empty_value
                    },
                )
                SettingsRowButton(
                    title = url.substringAfter("://").removePrefix("www."),
                    value = mirrorStateText,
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
                title = stringResource(R.string.settings_mirror_auto_title),
                description = stringResource(R.string.settings_mirror_auto_desc),
                value = stringResource(
                    if (isLostFilmAutomaticMirror) {
                        R.string.settings_mirror_enabled
                    } else {
                        R.string.settings_mirror_disabled
                    },
                ),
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
            // Ресурс вычисляем безусловно: условный вызов stringResource создаёт
            // группу, которая при смене статуса сдвигает слоты последующих кнопок.
            val uncheckedAddressText = stringResource(R.string.settings_torrserve_address_unchecked)
            val checkStatus =
                lostFilmHostStatusText ?: if (checkAddress != null && !isCheckingLostFilmHost) {
                    uncheckedAddressText
                } else {
                    null
                }
            SettingsRowButton(
                title = stringResource(R.string.settings_mirror_check_title),
                description = listOfNotNull(checkAddress, checkStatus)
                    .joinToString(" · ").ifBlank { null },
                value = stringResource(
                    if (isCheckingLostFilmHost) {
                        R.string.settings_mirror_checking_short
                    } else {
                        R.string.settings_empty_value
                    },
                ),
                onClick = onCheckLostFilmHostClick,
                tag = checkTarget.toTag(),
                onFocused = { onActionFocused(checkTarget) },
                modifier = Modifier.focusRequester(contentRequesters.getValue(checkTarget.toTag()))
                    .focusProperties { left = railRequester },
            )
            SettingsRowButton(
                title = stringResource(R.string.settings_torrserve_input_by_phone),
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
                label = stringResource(R.string.settings_mirror_custom_address_label),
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
                SettingsOverviewValue(
                    text = stringResource(R.string.settings_mirror_changed_unsaved),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SettingsRowButton(
                    title = stringResource(R.string.settings_action_save),
                    description = stringResource(R.string.settings_mirror_save_desc),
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
                    title = stringResource(R.string.settings_action_reset),
                    description = stringResource(R.string.settings_mirror_reset_default),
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
