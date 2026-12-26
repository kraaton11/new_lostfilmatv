package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.ui.components.TvDialog
import com.kraat.lostfilmnewtv.ui.components.TvDialogPanel
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.theme.OptionSpacing

@Composable
internal fun LostFilmServerSettingsSection(
    expanded: Boolean,
    onExpand: (Boolean) -> Unit,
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
    var focusField by remember { mutableStateOf(false) }
    val custom = SettingsFocusTarget.CustomMirror
    val cancel = SettingsFocusTarget.MirrorCancel
    val field = SettingsFocusTarget.LostFilmHost
    val fieldRequester = contentRequesters.getValue(field.toTag())
    val phoneTarget = SettingsFocusTarget.LostFilmPhoneAddress
    val saveRequester = contentRequesters.getValue(SettingsFocusTarget.LostFilmHostSave.toTag())
    val saveVisibility = remember { BringIntoViewRequester() }
    var saveFocused by remember { mutableStateOf(false) }
    LaunchedEffect(saveFocused, lostFilmHostStatusText) {
        if (saveFocused) saveVisibility.bringIntoView()
    }
    LaunchedEffect(expanded, focusField) {
        if (expanded && focusField) {
            requestFocusWhenReady(fieldRequester)
            focusField = false
        }
    }
    LaunchedEffect(focusSaveAfterPhoneInput, expanded) {
        if (focusSaveAfterPhoneInput && expanded) {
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
        SettingsOptionGroup {
            MirrorPicker(
                activeLostFilmHost,
                railRequester,
                contentRequesters,
                onActionFocused,
                onSelectLostFilmMirror,
            )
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
            MirrorCheck(
                lostFilmHost,
                lostFilmHostStatusText,
                isCheckingLostFilmHost,
                onCheckLostFilmHostClick,
                railRequester,
                contentRequesters,
                onActionFocused,
            )
            SettingsRowButton(
                title = stringResource(R.string.settings_custom),
                value = if (expanded) "−" else "+",
                onClick = {
                    focusField = !expanded
                    onExpand(!expanded)
                },
                tag = custom.toTag(),
                onFocused = { onActionFocused(custom) },
                modifier = Modifier.focusRequester(contentRequesters.getValue(custom.toTag()))
                    .focusProperties { left = railRequester },
            )
            if (!expanded) return@SettingsOptionGroup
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
                rail = railRequester,
                value = lostFilmHost,
                onValueChange = onLostFilmHostChanged,
                label = stringResource(R.string.settings_mirror_custom_address_label),
                tag = SettingsFocusTarget.LostFilmHost.toTag(),
                onFocused = { onActionFocused(SettingsFocusTarget.LostFilmHost) },
                modifier = Modifier
                    .focusRequester(
                        contentRequesters.getValue(SettingsFocusTarget.LostFilmHost.toTag()),
                    )
                    .fieldArrows(contentRequesters.getValue(phoneTarget.toTag()), saveRequester),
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
                    description = lostFilmHostStatusText,
                    value = "",
                    onClick = onSaveLostFilmHostClick,
                    tag = SettingsFocusTarget.LostFilmHostSave.toTag(),
                    onFocused = { onActionFocused(SettingsFocusTarget.LostFilmHostSave) },
                    modifier = Modifier
                        .weight(1f)
                        .bringIntoViewRequester(saveVisibility)
                        .onFocusChanged { saveFocused = it.hasFocus }
                        .focusRequester(saveRequester)
                        .focusProperties {
                            left = railRequester
                            up =
                                contentRequesters.getValue(SettingsFocusTarget.LostFilmHost.toTag())
                            right = contentRequesters.getValue(cancel.toTag())
                        },
                )
                SettingsRowButton(
                    title = stringResource(R.string.settings_undo),
                    value = "",
                    onClick = { onLostFilmHostChanged(appliedLostFilmHost) },
                    tag = cancel.toTag(),
                    onFocused = { onActionFocused(cancel) },
                    modifier = Modifier.weight(1f)
                        .focusRequester(contentRequesters.getValue(cancel.toTag()))
                        .focusProperties {
                            left = saveRequester
                            up = fieldRequester
                        },
                )
            }
            SettingsRowButton(
                title = stringResource(R.string.settings_action_reset),
                description = stringResource(R.string.settings_mirror_reset_default),
                value = "",
                onClick = onResetLostFilmHostClick,
                tag = SettingsFocusTarget.LostFilmHostReset.toTag(),
                onFocused = { onActionFocused(SettingsFocusTarget.LostFilmHostReset) },
                modifier = Modifier.focusRequester(
                    contentRequesters.getValue(SettingsFocusTarget.LostFilmHostReset.toTag()),
                ).focusProperties {
                    left = railRequester
                    up = saveRequester
                    down = FocusRequester.Cancel
                },
            )
        }
    }
}

@Composable
private fun MirrorCheck(
    lostFilmHost: String,
    lostFilmHostStatusText: String?,
    isCheckingLostFilmHost: Boolean,
    onCheckLostFilmHostClick: () -> Unit,
    railRequester: FocusRequester,
    contentRequesters: Map<String, FocusRequester>,
    onActionFocused: (SettingsFocusTarget) -> Unit,
) {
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
}

private fun Modifier.fieldArrows(up: FocusRequester, down: FocusRequester) =
    onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (event.key) {
            Key.DirectionUp -> up.requestFocus()
            Key.DirectionDown -> down.requestFocus()
            else -> false
        }
    }

@Composable
private fun MirrorPicker(
    activeHost: String,
    railRequester: FocusRequester,
    contentRequesters: Map<String, FocusRequester>,
    onActionFocused: (SettingsFocusTarget) -> Unit,
    onSelect: (String) -> Unit,
) {
    val target = SettingsFocusTarget.MirrorPicker
    val requester = contentRequesters.getValue(target.toTag())
    var open by remember { mutableStateOf(false) }
    var restoreFocus by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (!open && restoreFocus) {
            requestFocusWhenReady(requester)
            restoreFocus = false
        }
    }
    SettingsRowButton(
        title = stringResource(R.string.settings_mirror_pick),
        value = activeHost.substringAfter("://").removePrefix("www."),
        onClick = { open = true },
        tag = target.toTag(),
        onFocused = { onActionFocused(target) },
        modifier = Modifier.focusRequester(requester).focusProperties { left = railRequester },
    )
    if (!open) return
    val close = {
        restoreFocus = true
        open = false
    }
    TvDialog(onDismissRequest = close) {
        val mirrors = LostFilmBaseUrl.selectableMirrors
        val initial = remember { activeHost.takeIf { it in mirrors } ?: mirrors.first() }
        val initialRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) { requestFocusWhenReady(initialRequester) }
        TvDialogPanel(
            title = stringResource(R.string.settings_mirror_pick),
            width = 420.dp,
            padding = 16.dp,
        ) {
            Column(
                modifier = Modifier.weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()).padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(OptionSpacing),
            ) {
                mirrors.forEach { url ->
                    val active = url == activeHost
                    val host = url.substringAfter("://")
                    SettingsRowButton(
                        title = host.removePrefix("www."),
                        value = if (active) stringResource(R.string.settings_mirror_active) else "",
                        radio = true,
                        isSelected = active,
                        onClick = {
                            close()
                            onSelect(url)
                        },
                        tag = "settings-lostfilm-mirror-$host",
                        modifier = if (url == initial) {
                            Modifier.focusRequester(initialRequester)
                        } else {
                            Modifier
                        },
                    )
                }
            }
        }
    }
}
