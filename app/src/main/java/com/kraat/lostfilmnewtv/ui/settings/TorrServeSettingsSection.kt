package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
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
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors

internal val SettingsUiState.needsCredentials: Boolean
    get() = TorrServeClient.MATRIX in installedClients ||
        showMatrixCredentials ||
        torrServeLogin.isNotEmpty() ||
        torrServePassword.isNotEmpty()

internal val SettingsUiState.showSpeedTest: Boolean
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
    val form = ServerForm(
        state,
        actions,
        expanded,
        railRequester,
        contentRequesters,
        onActionFocused,
    )
    var showPassword by remember(form.credentials) { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { showPassword = false }
    SettingsOptionGroup {
        form.Address()
        form.Credentials(onExpandedChange, showPassword) { showPassword = !showPassword }
        form.SaveActions { showPassword = false }
        form.ServerOptions()
    }
}

private class ServerForm(
    val state: SettingsUiState,
    val actions: SettingsActions,
    val expanded: Boolean,
    val railRequester: FocusRequester,
    val contentRequesters: Map<String, FocusRequester>,
    val onActionFocused: (SettingsFocusTarget) -> Unit,
) {
    fun requester(target: SettingsFocusTarget) = contentRequesters.getValue(target.toTag())
    val phone = SettingsFocusTarget.TorrServePhoneAddress
    val check = SettingsFocusTarget.TorrServeCheck
    val search = SettingsFocusTarget.TorrServeSearch
    val address = SettingsFocusTarget.TorrServeBaseUrl
    val configure = SettingsFocusTarget.TorrServeConfigure
    val login = SettingsFocusTarget.TorrServeLogin
    val password = SettingsFocusTarget.TorrServePassword
    val visibility = SettingsFocusTarget.TorrServePasswordVisibility
    val save = SettingsFocusTarget.TorrServeSave
    val cancel = SettingsFocusTarget.ServerCancel
    val history = SettingsFocusTarget.SaveTorrents
    val speed = SettingsFocusTarget.MatrixSpeed
    val reset = SettingsFocusTarget.TorrServeReset
    val credentials = expanded && state.needsCredentials
    val afterAddress = if (state.needsCredentials) configure else save
    val beforeSave = when {
        credentials -> visibility
        state.needsCredentials -> configure
        else -> address
    }

    fun Modifier.route(
        target: SettingsFocusTarget,
        previous: SettingsFocusTarget?,
        next: SettingsFocusTarget?,
    ) = focusRequester(requester(target)).focusProperties {
        left = railRequester
        up = previous?.let(::requester) ?: FocusRequester.Cancel
        down = next?.let(::requester) ?: FocusRequester.Cancel
    }

    fun Modifier.field(
        target: SettingsFocusTarget,
        previous: SettingsFocusTarget,
        next: SettingsFocusTarget,
    ) = focusRequester(requester(target)).onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (event.key) {
            Key.DirectionUp -> requester(previous).requestFocus()
            Key.DirectionDown -> requester(next).requestFocus()
            else -> false
        }
    }
}

@Composable
private fun ServerForm.Address() {
    val serverAddress =
        remember(state.torrServeBaseUrl) { parseServerAddress(state.torrServeBaseUrl) }
    val warnHttp = serverAddress?.externalHttp == true && !state.torrServeUpgradedToHttps
    val saved = state.savedServerAddress.ifBlank { serverAddress?.baseUrl.orEmpty() }
    val overview = remember { BringIntoViewRequester() }
    var checking by remember { mutableStateOf(false) }
    LaunchedEffect(checking, state.torrServeStatusText) {
        if (checking) overview.bringIntoView()
    }
    Row(
        Modifier.bringIntoViewRequester(overview).testTag("settings-torrserve-overview"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ServerStatus(state, serverAddress?.baseUrl?.startsWith("https://") == true)
        if (saved.isNotBlank() && !state.hasUnsavedTorrServeChanges) {
            SettingsOverviewValue(saved)
        }
    }
    if (saved.isNotBlank() && state.hasUnsavedTorrServeChanges) {
        SettingsOverviewValue(stringResource(R.string.settings_saved_address, saved))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsRowButton(
            stringResource(R.string.settings_torrserve_from_phone),
            "",
            actions.onStartPhoneAddressInput,
            Modifier.weight(1f).route(phone, null, address),
            tag = phone.toTag(),
            onFocused = { onActionFocused(phone) },
        )
        SettingsRowButton(
            stringResource(R.string.settings_torrserve_check_title),
            "",
            actions.onCheckTorrServeClick,
            Modifier.weight(1f).onFocusChanged { checking = it.hasFocus }.focusProperties {
                left = requester(phone)
                right = requester(search)
            }.route(check, null, address),
            tag = check.toTag(),
            onFocused = { onActionFocused(check) },
        )
        SearchButton(Modifier.weight(1f))
    }
    // После раскрытия формы Android должен получить новое действие IME (Next вместо Done).
    key(expanded) {
        SettingsTextField(
            value = state.torrServeBaseUrl,
            onValueChange = actions.onTorrServeBaseUrlChanged,
            label = stringResource(R.string.settings_torrserve_address_label),
            tag = address.toTag(),
            rail = railRequester,
            nextField = if (credentials) requester(login) else null,
            onFocused = { onActionFocused(address) },
            modifier = Modifier.field(address, phone, afterAddress),
        )
    }
    if (warnHttp) {
        SettingsOverviewValue(stringResource(R.string.torr_http_warning), HomeAccentGold)
    }
}

@Composable
private fun ServerForm.SearchButton(modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(false) }
    SettingsRowButton(
        stringResource(R.string.torr_search),
        "",
        { open = true },
        modifier.focusProperties {
            left = requester(check)
            right = FocusRequester.Cancel
        }.route(search, null, address),
        tag = search.toTag(),
        onFocused = { onActionFocused(search) },
    )
    if (open) {
        TorrServeSearchDialog(actions, dismiss = { open = false }) {
            actions.onSelectTorrServe(it)
            open = false
            selected = true
        }
    }
    LaunchedEffect(selected) {
        if (selected) {
            requestFocusWhenReady(requester(save))
            selected = false
        }
    }
}

@Composable
private fun ServerForm.Credentials(
    onExpandedChange: (Boolean) -> Unit,
    showPassword: Boolean,
    toggle: () -> Unit,
) {
    var focusLogin by remember { mutableStateOf(false) }
    val received = state.phoneAddressSection == SettingsSection.TORRSERVE &&
        state.phoneAddressInput == PhoneAddressInput.Received
    LaunchedEffect(received, focusLogin) {
        if (received) {
            requestFocusWhenReady(requester(save))
            actions.onClosePhoneAddressInput()
        } else if (focusLogin && credentials) {
            requestFocusWhenReady(requester(login))
        }
        focusLogin = false
    }
    if (state.needsCredentials) {
        SettingsRowButton(
            stringResource(R.string.settings_credentials),
            if (expanded) "−" else "+",
            {
                focusLogin = !expanded
                onExpandedChange(!expanded)
            },
            Modifier.route(configure, address, if (expanded) login else save),
            tag = configure.toTag(),
            onFocused = { onActionFocused(configure) },
        )
    }
    if (credentials) {
        SettingsTextField(
            value = state.torrServeLogin,
            onValueChange = actions.onTorrServeLoginChanged,
            label = stringResource(R.string.settings_torrserve_login_label),
            tag = login.toTag(),
            rail = railRequester,
            isLogin = true,
            nextField = requester(password),
            onFocused = { onActionFocused(login) },
            modifier = Modifier.field(login, configure, password),
        )
        SettingsTextField(
            value = state.torrServePassword,
            onValueChange = actions.onTorrServePasswordChanged,
            label = stringResource(R.string.settings_torrserve_password_label),
            tag = password.toTag(),
            rail = railRequester,
            onFocused = { onActionFocused(password) },
            modifier = Modifier.field(password, login, visibility),
            isPassword = true,
            showPassword = showPassword,
        )
        SettingsRowButton(
            stringResource(R.string.settings_torrserve_show_password),
            "",
            toggle,
            Modifier.route(visibility, password, save),
            toggle = true,
            isSelected = showPassword,
            tag = visibility.toTag(),
            onFocused = { onActionFocused(visibility) },
        )
    }
}

@Composable
private fun ServerForm.SaveActions(hidePassword: () -> Unit) {
    var saving by remember { mutableStateOf(false) }
    val saveArea = remember { BringIntoViewRequester() }
    LaunchedEffect(saving, state.torrServeStatusText, state.savingServer) {
        if (saving) saveArea.bringIntoView()
    }
    if (state.hasUnsavedTorrServeChanges) {
        SettingsOverviewValue(stringResource(R.string.settings_unsaved_changes))
    }
    Row(
        Modifier.bringIntoViewRequester(saveArea),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SettingsRowButton(
            title = stringResource(R.string.settings_action_save),
            description = when {
                state.savingServer -> stringResource(R.string.settings_saving)
                saving -> state.serverWriteError ?: state.torrServeStatusText
                else -> null
            },
            value = "",
            onClick = {
                hidePassword()
                saving = true
                actions.onSaveTorrServeClick()
            },
            tag = save.toTag(),
            onFocused = { onActionFocused(save) },
            modifier = Modifier.weight(1f)
                .onFocusChanged { if (!it.hasFocus) saving = false }
                .route(save, beforeSave, history),
        )
        SettingsRowButton(
            stringResource(R.string.settings_undo),
            "",
            {
                hidePassword()
                actions.onCancelServer()
            },
            Modifier.weight(1f).focusProperties {
                left = requester(save)
            }.route(cancel, beforeSave, history),
            tag = cancel.toTag(),
            onFocused = { onActionFocused(cancel) },
        )
    }
}

@Composable
private fun ServerForm.ServerOptions() {
    var confirm by remember { mutableStateOf(false) }
    if (confirm) {
        SettingsConfirmation(
            stringResource(R.string.settings_reset_prompt),
            stringResource(R.string.settings_action_reset),
            { confirm = false },
            actions.onResetTorrServeClick,
        )
    }
    SettingsRowButton(
        stringResource(R.string.settings_save_torrents),
        "",
        actions.onToggleSaveTorrents,
        Modifier.route(history, save, if (state.showSpeedTest) speed else reset),
        toggle = true,
        isSelected = state.saveTorrents,
        tag = history.toTag(),
        onFocused = { onActionFocused(history) },
    )
    if (state.showSpeedTest) {
        key(state.torrServeBaseUrl, state.torrServeLogin, state.torrServePassword) {
            SpeedButton(actions, { onActionFocused(speed) }, Modifier.route(speed, history, reset))
        }
    }
    if (state.isTorrServeClientAvailable == false && !state.isTorrServeConnected) {
        SettingsOverviewValue(stringResource(R.string.settings_torrserve_client_unavailable_value))
    }
    PlaybackReadiness()
    SettingsRowButton(
        stringResource(R.string.settings_reset_server),
        "",
        { confirm = true },
        Modifier.route(reset, if (state.showSpeedTest) speed else history, null),
        tag = reset.toTag(),
        onFocused = { onActionFocused(reset) },
    )
}

@Composable
private fun ServerStatus(state: SettingsUiState, secure: Boolean) {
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
        SettingsOverviewValue(
            if (state.hasUnsavedTorrServeChanges) {
                stringResource(R.string.settings_draft_check, status)
            } else {
                status
            },
        )
        if (state.isTorrServeConnected && state.torrServeUpgradedToHttps) {
            SettingsOverviewValue(stringResource(R.string.torr_https_upgrade), colors.statusSuccess)
        } else if (state.isTorrServeConnected && secure) {
            SettingsOverviewValue(
                stringResource(R.string.torr_https_connected),
                colors.statusSuccess,
            )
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
internal fun SettingsUiState.serverSummary(): String {
    val address = savedServerAddress.substringAfter("://")
    return when {
        hasUnsavedTorrServeChanges -> stringResource(R.string.settings_unsaved_changes)
        isCheckingTorrServe -> stringResource(R.string.torr_checking)
        showSpeedTest -> stringResource(R.string.torr_matrix_connected)
        isTorrServeConnected -> stringResource(R.string.settings_torrserve_connected)
        torrServeStatusText != null -> stringResource(R.string.torr_check_failed)
        else -> address.ifBlank { stringResource(R.string.settings_torrserve_address_unchecked) }
    }
}
