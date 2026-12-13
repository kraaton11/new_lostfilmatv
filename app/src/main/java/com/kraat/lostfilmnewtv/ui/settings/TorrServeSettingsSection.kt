package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.playback.WatchedMarkingMode
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGold
import com.kraat.lostfilmnewtv.ui.theme.HomePanelSurface
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes

@Composable
internal fun TorrServeSettingsSection(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onStartPhoneAddressInput: () -> Unit,
    focusSaveAfterPhoneInput: Boolean,
    onPhoneAddressHandled: () -> Unit,
    railRequester: FocusRequester,
    isTorrServeConnected: Boolean,
    torrServeBaseUrl: String,
    torrServeLogin: String,
    torrServePassword: String,
    hasUnsavedTorrServeChanges: Boolean,
    isTorrServeClientAvailable: Boolean?,
    onTorrServeLoginChanged: (String) -> Unit,
    onTorrServePasswordChanged: (String) -> Unit,
    torrServeStatusText: String?,
    isCheckingTorrServe: Boolean,
    onTorrServeBaseUrlChanged: (String) -> Unit,
    onSaveTorrServeClick: () -> Unit,
    onResetTorrServeClick: () -> Unit,
    onCheckTorrServeClick: () -> Unit,
    siloServerBaseUrl: String = "",
    hasUnsavedSiloServerChanges: Boolean = false,
    isSiloServerConnected: Boolean = false,
    siloServerStatusText: String? = null,
    isCheckingSiloServer: Boolean = false,
    onSiloServerBaseUrlChanged: (String) -> Unit = {},
    onSaveSiloServerClick: () -> Unit = {},
    onResetSiloServerClick: () -> Unit = {},
    onCheckSiloServerClick: () -> Unit = {},
    contentRequesters: Map<String, FocusRequester>,
    onActionFocused: (SettingsFocusTarget) -> Unit,
) {
    fun requester(target: SettingsFocusTarget) = contentRequesters.getValue(target.toTag())

    val phone = SettingsFocusTarget.TorrServePhoneAddress
    val configure = SettingsFocusTarget.TorrServeConfigure
    val check = SettingsFocusTarget.TorrServeCheck
    val address = SettingsFocusTarget.TorrServeBaseUrl
    val login = SettingsFocusTarget.TorrServeLogin
    val password = SettingsFocusTarget.TorrServePassword
    val visibility = SettingsFocusTarget.TorrServePasswordVisibility
    val save = SettingsFocusTarget.TorrServeSave
    val reset = SettingsFocusTarget.TorrServeReset
    val siloAddress = SettingsFocusTarget.SiloServerBaseUrl
    val siloSave = SettingsFocusTarget.SiloServerSave
    val siloCheck = SettingsFocusTarget.SiloServerCheck
    val siloReset = SettingsFocusTarget.SiloServerReset
    val watched = SettingsFocusTarget.WatchedMarking(
        WatchedMarkingMode.entries.last(),
    )

    fun fieldFocus(
        target: SettingsFocusTarget,
        previous: SettingsFocusTarget,
        next: SettingsFocusTarget,
    ) = Modifier.focusRequester(requester(target)).onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (event.key) {
            Key.DirectionUp -> requester(previous).requestFocus()
            Key.DirectionDown -> requester(next).requestFocus()
            else -> false
        }
    }

    SettingsOptionsSection {
        SettingsGroupLabel("TorrServe", HomeAccentGold)
        val colors = LocalLostFilmColors.current
        val statusColor = when {
            isTorrServeConnected -> colors.statusSuccess
            !isCheckingTorrServe && torrServeStatusText != null -> colors.statusDanger
            else -> colors.textMuted
        }
        // Ресурс вычисляем безусловно: условный вызов stringResource создаёт
        // группу, которая при вводе адреса сдвигает слоты последующих элементов.
        val enterAddressText = stringResource(R.string.settings_torrserve_enter_address)
        SettingsOverviewCard(
            title =
            normalizeTorrServeBaseUrl(torrServeBaseUrl)
                ?: enterAddressText,
            tag = "settings-torrserve-overview",
            modifier = Modifier.background(HomePanelSurface, LostFilmShapes.Medium).padding(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Canvas(Modifier.size(8.dp)) { drawCircle(statusColor) }
                // Ресурсы вычисляем безусловно: условные вызовы stringResource
                // создают группы, которые при смене статуса сдвигают слоты кнопок.
                val checkingText = stringResource(R.string.settings_torrserve_checking)
                val connectedText = stringResource(R.string.settings_torrserve_connected)
                val uncheckedText = stringResource(R.string.settings_torrserve_address_unchecked)
                val status = when {
                    isCheckingTorrServe -> checkingText
                    torrServeStatusText != null -> torrServeStatusText
                    isTorrServeConnected -> connectedText
                    else -> uncheckedText
                }
                SettingsOverviewValue(text = status)
            }
            if (isTorrServeClientAvailable == false) {
                SettingsOverviewValue(
                    text = stringResource(R.string.settings_torrserve_client_unavailable_value),
                )
            }
            if (!expanded && hasUnsavedTorrServeChanges) {
                SettingsOverviewValue(text = stringResource(R.string.settings_unsaved_changes))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SettingsRowButton(
                    title = stringResource(R.string.settings_torrserve_check_title),
                    value = "",
                    onClick = onCheckTorrServeClick,
                    tag = check.toTag(),
                    onFocused = { onActionFocused(check) },
                    modifier = Modifier.weight(
                        1f,
                    ).focusRequester(requester(check)).focusProperties {
                        up = requester(watched)
                        down = if (expanded) requester(address) else FocusRequester.Cancel
                        left = railRequester
                        right = requester(phone)
                    },
                )
                SettingsRowButton(
                    title = stringResource(R.string.settings_torrserve_from_phone),
                    value = "",
                    onClick = onStartPhoneAddressInput,
                    tag = phone.toTag(),
                    onFocused = { onActionFocused(phone) },
                    modifier = Modifier.weight(
                        1f,
                    ).focusRequester(requester(phone)).focusProperties {
                        up = requester(watched)
                        down = if (expanded) requester(address) else FocusRequester.Cancel
                        left = requester(check)
                        right = requester(configure)
                    },
                )
                SettingsRowButton(
                    title = stringResource(
                        if (expanded) {
                            R.string.settings_torrserve_collapse
                        } else {
                            R.string.settings_torrserve_configure
                        },
                    ),
                    value = "",
                    onClick = {
                        requester(configure).requestFocus()
                        onExpandedChange(!expanded)
                    },
                    tag = configure.toTag(),
                    onFocused = { onActionFocused(configure) },
                    modifier = Modifier.weight(
                        1f,
                    ).focusRequester(requester(configure)).focusProperties {
                        up = requester(watched)
                        down = if (expanded) requester(address) else FocusRequester.Cancel
                        left = requester(phone)
                        right = FocusRequester.Cancel
                    },
                )
            }
        }
        if (expanded) {
            var showPassword by remember { mutableStateOf(false) }
            LifecycleEventEffect(Lifecycle.Event.ON_STOP) { showPassword = false }
            val addressVisibility = remember { BringIntoViewRequester() }
            val saveVisibility = remember { BringIntoViewRequester() }
            LaunchedEffect(focusSaveAfterPhoneInput) {
                if (focusSaveAfterPhoneInput) {
                    saveVisibility.bringIntoView()
                    requestFocusWhenReady(requester(save))
                    onPhoneAddressHandled()
                }
            }
            LaunchedEffect(addressVisibility) {
                if (!focusSaveAfterPhoneInput) addressVisibility.bringIntoView()
            }
            Column(
                modifier = Modifier.focusGroup(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SettingsTextField(
                    value = torrServeBaseUrl,
                    onValueChange = onTorrServeBaseUrlChanged,
                    label = stringResource(R.string.settings_torrserve_address_label),
                    tag = address.toTag(),
                    onFocused = { onActionFocused(address) },
                    modifier = fieldFocus(
                        address,
                        configure,
                        login,
                    ).bringIntoViewRequester(addressVisibility),
                )
                SettingsTextField(
                    value = torrServeLogin,
                    onValueChange = onTorrServeLoginChanged,
                    label = stringResource(R.string.settings_torrserve_login_label),
                    tag = login.toTag(),
                    onFocused = { onActionFocused(login) },
                    modifier = fieldFocus(login, address, password),
                )
                SettingsTextField(
                    value = torrServePassword,
                    onValueChange = onTorrServePasswordChanged,
                    label = stringResource(R.string.settings_torrserve_password_label),
                    tag = password.toTag(),
                    onFocused = { onActionFocused(password) },
                    modifier = fieldFocus(password, login, visibility),
                    isPassword = true,
                    showPassword = showPassword,
                )
                SettingsRowButton(
                    title = stringResource(R.string.settings_torrserve_show_password),
                    value = "",
                    toggle = true,
                    isSelected = showPassword,
                    onClick = { showPassword = !showPassword },
                    tag = visibility.toTag(),
                    onFocused = { onActionFocused(visibility) },
                    modifier = Modifier.focusRequester(requester(visibility)).focusProperties {
                        up = requester(password)
                        down = requester(save)
                        left = railRequester
                    },
                )
                if (hasUnsavedTorrServeChanges) {
                    SettingsOverviewValue(text = stringResource(R.string.settings_unsaved_changes))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsRowButton(
                        title = stringResource(R.string.settings_action_save),
                        description = stringResource(R.string.settings_torrserve_save_desc),
                        value = "",
                        onClick = {
                            showPassword = false
                            onSaveTorrServeClick()
                        },
                        tag = save.toTag(),
                        onFocused = { onActionFocused(save) },
                        modifier = Modifier.weight(1f).bringIntoViewRequester(saveVisibility)
                            .focusRequester(requester(save)).focusProperties {
                                up = requester(visibility)
                                left = railRequester
                                right = requester(reset)
                            },
                    )
                    SettingsRowButton(
                        title = stringResource(R.string.settings_action_reset),
                        description = stringResource(R.string.settings_torrserve_reset_desc),
                        value = "",
                        onClick = {
                            showPassword = false
                            onResetTorrServeClick()
                        },
                        tag = reset.toTag(),
                        onFocused = { onActionFocused(reset) },
                        modifier = Modifier.weight(
                            1f,
                        ).focusRequester(requester(reset)).focusProperties {
                            up = requester(visibility)
                            left = requester(save)
                        },
                    )
                }
                SettingsGroupLabel(
                    stringResource(R.string.settings_silo_server_title),
                    HomeAccentGold,
                )
                SettingsOverviewValue(text = stringResource(R.string.settings_silo_server_hint))
                val siloStatusColor = when {
                    isSiloServerConnected -> colors.statusSuccess
                    !isCheckingSiloServer && siloServerStatusText != null -> colors.statusDanger
                    else -> colors.textMuted
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Canvas(Modifier.size(8.dp)) { drawCircle(siloStatusColor) }
                    val siloStatus = when {
                        isCheckingSiloServer -> stringResource(R.string.settings_torrserve_checking)
                        siloServerStatusText != null -> siloServerStatusText
                        isSiloServerConnected -> stringResource(
                            R.string.settings_silo_server_connected,
                        )
                        siloServerBaseUrl.isBlank() -> stringResource(
                            R.string.settings_silo_server_not_set,
                        )
                        else -> stringResource(R.string.settings_torrserve_address_unchecked)
                    }
                    SettingsOverviewValue(text = siloStatus)
                }
                SettingsTextField(
                    value = siloServerBaseUrl,
                    onValueChange = onSiloServerBaseUrlChanged,
                    label = stringResource(R.string.settings_silo_server_address_label),
                    tag = siloAddress.toTag(),
                    onFocused = { onActionFocused(siloAddress) },
                    modifier = fieldFocus(siloAddress, reset, siloSave),
                )
                if (hasUnsavedSiloServerChanges) {
                    SettingsOverviewValue(text = stringResource(R.string.settings_unsaved_changes))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsRowButton(
                        title = stringResource(R.string.settings_action_save),
                        value = "",
                        onClick = onSaveSiloServerClick,
                        tag = siloSave.toTag(),
                        onFocused = { onActionFocused(siloSave) },
                        modifier = Modifier.weight(1f)
                            .focusRequester(requester(siloSave)).focusProperties {
                                up = requester(siloAddress)
                                left = railRequester
                                right = requester(siloCheck)
                            },
                    )
                    SettingsRowButton(
                        title = stringResource(R.string.settings_torrserve_check_title),
                        value = "",
                        onClick = onCheckSiloServerClick,
                        tag = siloCheck.toTag(),
                        onFocused = { onActionFocused(siloCheck) },
                        modifier = Modifier.weight(1f)
                            .focusRequester(requester(siloCheck)).focusProperties {
                                up = requester(siloAddress)
                                left = requester(siloSave)
                                right = requester(siloReset)
                            },
                    )
                    SettingsRowButton(
                        title = stringResource(R.string.settings_action_reset),
                        value = "",
                        onClick = onResetSiloServerClick,
                        tag = siloReset.toTag(),
                        onFocused = { onActionFocused(siloReset) },
                        modifier = Modifier.weight(1f)
                            .focusRequester(requester(siloReset)).focusProperties {
                                up = requester(siloAddress)
                                left = requester(siloCheck)
                            },
                    )
                }
            }
        }
    }
}
