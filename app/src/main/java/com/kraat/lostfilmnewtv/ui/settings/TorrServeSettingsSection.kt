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
import androidx.compose.runtime.key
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
import com.kraat.lostfilmnewtv.platform.torrserve.MatrixSpeed
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClient
import com.kraat.lostfilmnewtv.platform.torrserve.parseServerAddress
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGold
import com.kraat.lostfilmnewtv.ui.theme.HomePanelSurface
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes

private val SettingsUiState.needsCredentials: Boolean
    get() = TorrServeClient.MATRIX in installedClients ||
        showMatrixCredentials ||
        torrServeLogin.isNotEmpty() ||
        torrServePassword.isNotEmpty()

private val SettingsUiState.showSpeedTest: Boolean
    get() = isTorrServeConnected && showMatrixCredentials

@Composable
internal fun TorrServeSettingsSection(
    state: SettingsUiState,
    actions: SettingsActions,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    railRequester: FocusRequester,
    contentRequesters: Map<String, FocusRequester>,
    onActionFocused: (SettingsFocusTarget) -> Unit,
) {
    val serverAddress =
        remember(state.torrServeBaseUrl) { parseServerAddress(state.torrServeBaseUrl) }
    val warnHttp = serverAddress?.externalHttp == true && !state.torrServeUpgradedToHttps
    val showCredentials = state.needsCredentials
    SettingsOptionsSection {
        SettingsGroupLabel("TorrServe · MatriX / SiLO", HomeAccentGold)
        val enterAddressText = stringResource(R.string.settings_torrserve_enter_address)
        SettingsOverviewCard(
            title = serverAddress?.baseUrl ?: enterAddressText,
            tag = "settings-torrserve-overview",
            modifier = Modifier.background(HomePanelSurface, LostFilmShapes.Medium).padding(8.dp),
        ) {
            ServerStatus(
                state,
                serverAddress?.baseUrl?.startsWith("https://") == true,
                warnHttp && !expanded,
            )
            val check = SettingsFocusTarget.TorrServeCheck
            val matrix = state.showSpeedTest
            val speed = SettingsFocusTarget.MatrixSpeed
            val history = SettingsFocusTarget.SaveTorrents
            val afterHistory = if (matrix) speed else check
            val clearPosition = SettingsFocusTarget.ClearPosition
            SettingsRowButton(
                title = stringResource(R.string.settings_save_torrents),
                description = stringResource(
                    if (state.saveTorrents) {
                        R.string.settings_save_torrents_enabled_desc
                    } else {
                        R.string.settings_save_torrents_disabled_desc
                    },
                ),
                value = "",
                toggle = true,
                isSelected = state.saveTorrents,
                onClick = actions.onToggleSaveTorrents,
                tag = history.toTag(),
                onFocused = { onActionFocused(history) },
                modifier = Modifier
                    .focusRequester(contentRequesters.getValue(history.toTag()))
                    .focusProperties {
                        left = railRequester
                        up = contentRequesters.getValue(clearPosition.toTag())
                        down = contentRequesters.getValue(afterHistory.toTag())
                    },
            )
            if (state.isTorrServeClientAvailable == false && !state.isTorrServeConnected) {
                SettingsOverviewValue(
                    text = stringResource(R.string.settings_torrserve_client_unavailable_value),
                )
            }
            if (!expanded && state.hasUnsavedTorrServeChanges) {
                SettingsOverviewValue(text = stringResource(R.string.settings_unsaved_changes))
            }
            if (matrix) {
                key(state.torrServeBaseUrl, state.torrServeLogin, state.torrServePassword) {
                    SpeedButton(
                        actions,
                        { onActionFocused(speed) },
                        Modifier.focusRequester(contentRequesters.getValue(speed.toTag()))
                            .focusProperties {
                                left = railRequester
                                up = contentRequesters.getValue(history.toTag())
                                down = contentRequesters.getValue(check.toTag())
                            },
                    )
                }
            }
            ServerButtons(
                if (matrix) speed else history,
                actions,
                expanded,
                onExpandedChange,
                railRequester,
                contentRequesters,
                onActionFocused,
            )
        }
        if (expanded) {
            ServerFields(
                state,
                actions,
                showCredentials,
                warnHttp,
                railRequester,
                contentRequesters,
                onActionFocused,
            )
        }
    }
}

@Composable
private fun ServerStatus(state: SettingsUiState, secure: Boolean, warnHttp: Boolean) {
    val colors = LocalLostFilmColors.current
    val statusColor = when {
        state.isTorrServeConnected -> colors.statusSuccess
        !state.isCheckingTorrServe && state.torrServeStatusText != null -> colors.statusDanger
        else -> colors.textMuted
    }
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
            state.isCheckingTorrServe -> checkingText
            state.torrServeStatusText != null -> state.torrServeStatusText
            state.isTorrServeConnected -> connectedText
            else -> uncheckedText
        }
        SettingsOverviewValue(text = status)
        if (state.isTorrServeConnected && state.torrServeUpgradedToHttps) {
            SettingsOverviewValue(stringResource(R.string.torr_https_upgrade), colors.statusSuccess)
        } else if (state.isTorrServeConnected && secure) {
            SettingsOverviewValue(
                stringResource(R.string.torr_https_connected),
                colors.statusSuccess,
            )
        } else if (warnHttp) {
            SettingsOverviewValue(stringResource(R.string.torr_http_short), HomeAccentGold)
        }
    }
}

@Composable
private fun SpeedButton(actions: SettingsActions, focused: () -> Unit, modifier: Modifier) {
    var running by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var speed by remember { mutableStateOf<MatrixSpeed?>(null) }
    LaunchedEffect(running) {
        if (running) {
            speed = actions.measureSpeed()
            failed = speed == null
            running = false
        }
    }
    SettingsRowButton(
        title = stringResource(R.string.matrix_speed),
        value = when {
            running -> stringResource(R.string.torr_checking)
            failed -> stringResource(R.string.torr_check_failed)
            else -> speed?.let {
                stringResource(R.string.matrix_result, it.latencyMs, it.megabitsPerSecond)
            }.orEmpty()
        },
        onClick = { running = true },
        tag = SettingsFocusTarget.MatrixSpeed.toTag(),
        onFocused = focused,
        modifier = modifier,
    )
}

@Composable
private fun ServerButtons(
    history: SettingsFocusTarget,
    actions: SettingsActions,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    railRequester: FocusRequester,
    contentRequesters: Map<String, FocusRequester>,
    onActionFocused: (SettingsFocusTarget) -> Unit,
) {
    fun requester(target: SettingsFocusTarget) = contentRequesters.getValue(target.toTag())

    val phone = SettingsFocusTarget.TorrServePhoneAddress
    val configure = SettingsFocusTarget.TorrServeConfigure
    val check = SettingsFocusTarget.TorrServeCheck
    val address = SettingsFocusTarget.TorrServeBaseUrl

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SettingsRowButton(
            title = stringResource(R.string.settings_torrserve_check_title),
            value = "",
            onClick = actions.onCheckTorrServeClick,
            tag = check.toTag(),
            onFocused = { onActionFocused(check) },
            modifier = Modifier.weight(
                1f,
            ).focusRequester(requester(check)).focusProperties {
                up = requester(history)
                down = if (expanded) requester(address) else FocusRequester.Cancel
                left = railRequester
                right = requester(phone)
            },
        )
        SettingsRowButton(
            title = stringResource(R.string.settings_torrserve_from_phone),
            value = "",
            onClick = actions.onStartPhoneAddressInput,
            tag = phone.toTag(),
            onFocused = { onActionFocused(phone) },
            modifier = Modifier.weight(
                1f,
            ).focusRequester(requester(phone)).focusProperties {
                up = requester(history)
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
                up = requester(history)
                down = if (expanded) requester(address) else FocusRequester.Cancel
                left = requester(phone)
                right = FocusRequester.Cancel
            },
        )
    }
}

private val SettingsUiState.receivedTorrServeAddress: Boolean
    get() = phoneAddressSection == SettingsSection.PLAYBACK &&
        phoneAddressInput == PhoneAddressInput.Received

@Composable
private fun ServerFields(
    state: SettingsUiState,
    actions: SettingsActions,
    showCredentials: Boolean,
    warnHttp: Boolean,
    railRequester: FocusRequester,
    contentRequesters: Map<String, FocusRequester>,
    onActionFocused: (SettingsFocusTarget) -> Unit,
) {
    fun requester(target: SettingsFocusTarget) = contentRequesters.getValue(target.toTag())

    val configure = SettingsFocusTarget.TorrServeConfigure
    val address = SettingsFocusTarget.TorrServeBaseUrl
    val login = SettingsFocusTarget.TorrServeLogin
    val password = SettingsFocusTarget.TorrServePassword
    val visibility = SettingsFocusTarget.TorrServePasswordVisibility
    val save = SettingsFocusTarget.TorrServeSave
    val reset = SettingsFocusTarget.TorrServeReset
    val lastField = if (showCredentials) visibility else address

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

    val focusSaveAfterPhoneInput = state.receivedTorrServeAddress
    var showPassword by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { showPassword = false }
    val addressVisibility = remember { BringIntoViewRequester() }
    val saveVisibility = remember { BringIntoViewRequester() }
    LaunchedEffect(focusSaveAfterPhoneInput) {
        if (focusSaveAfterPhoneInput) {
            saveVisibility.bringIntoView()
            requestFocusWhenReady(requester(save))
            actions.onClosePhoneAddressInput()
        }
    }
    LaunchedEffect(addressVisibility, warnHttp) {
        if (!focusSaveAfterPhoneInput) addressVisibility.bringIntoView()
    }
    Column(
        modifier = Modifier.focusGroup(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(
            modifier = Modifier.bringIntoViewRequester(addressVisibility),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SettingsTextField(
                value = state.torrServeBaseUrl,
                onValueChange = actions.onTorrServeBaseUrlChanged,
                label = stringResource(R.string.settings_torrserve_address_label),
                tag = address.toTag(),
                onFocused = { onActionFocused(address) },
                modifier = fieldFocus(
                    address,
                    configure,
                    if (showCredentials) login else save,
                ),
            )
            if (warnHttp) {
                SettingsOverviewValue(stringResource(R.string.torr_http_warning), HomeAccentGold)
            }
        }
        if (showCredentials) {
            SettingsTextField(
                value = state.torrServeLogin,
                onValueChange = actions.onTorrServeLoginChanged,
                label = stringResource(R.string.settings_torrserve_login_label),
                tag = login.toTag(),
                onFocused = { onActionFocused(login) },
                modifier = fieldFocus(login, address, password),
            )
            SettingsTextField(
                value = state.torrServePassword,
                onValueChange = actions.onTorrServePasswordChanged,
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
        }
        if (state.hasUnsavedTorrServeChanges) {
            SettingsOverviewValue(text = stringResource(R.string.settings_unsaved_changes))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SettingsRowButton(
                title = stringResource(R.string.settings_action_save),
                description = stringResource(R.string.settings_torrserve_save_desc),
                value = "",
                onClick = {
                    showPassword = false
                    actions.onSaveTorrServeClick()
                },
                tag = save.toTag(),
                onFocused = { onActionFocused(save) },
                modifier = Modifier.weight(1f).bringIntoViewRequester(saveVisibility)
                    .focusRequester(requester(save)).focusProperties {
                        up = requester(lastField)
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
                    actions.onResetTorrServeClick()
                },
                tag = reset.toTag(),
                onFocused = { onActionFocused(reset) },
                modifier = Modifier.weight(
                    1f,
                ).focusRequester(requester(reset)).focusProperties {
                    up = requester(lastField)
                    left = requester(save)
                },
            )
        }
    }
}
