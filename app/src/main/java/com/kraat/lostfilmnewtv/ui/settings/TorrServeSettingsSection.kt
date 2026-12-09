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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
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
        SettingsOverviewCard(
            title = normalizeTorrServeBaseUrl(torrServeBaseUrl) ?: "Укажите адрес TorrServe",
            tag = "settings-torrserve-overview",
            modifier = Modifier.background(HomePanelSurface, LostFilmShapes.Medium).padding(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Canvas(Modifier.size(8.dp)) { drawCircle(statusColor) }
                val status = when {
                    isCheckingTorrServe -> "Проверяем подключение…"
                    torrServeStatusText != null -> torrServeStatusText
                    isTorrServeConnected -> "Подключён"
                    else -> "Адрес ещё не проверен"
                }
                SettingsOverviewValue(text = status)
            }
            if (isTorrServeClientAvailable == false) {
                SettingsOverviewValue(text = "Клиент TorrServe на ТВ недоступен")
            }
            if (!expanded && hasUnsavedTorrServeChanges) {
                SettingsOverviewValue(text = "Есть несохранённые изменения")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SettingsRowButton(
                    title = "Проверить",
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
                    title = "С телефона",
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
                    title = if (expanded) "Свернуть" else "Настроить",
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
                    label = "Адрес TorrServe",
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
                    label = "Логин",
                    tag = login.toTag(),
                    onFocused = { onActionFocused(login) },
                    modifier = fieldFocus(login, address, password),
                )
                SettingsTextField(
                    value = torrServePassword,
                    onValueChange = onTorrServePasswordChanged,
                    label = "Пароль",
                    tag = password.toTag(),
                    onFocused = { onActionFocused(password) },
                    modifier = fieldFocus(password, login, visibility),
                    isPassword = true,
                    showPassword = showPassword,
                )
                SettingsRowButton(
                    title = "Показывать пароль",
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
                    SettingsOverviewValue(text = "Есть несохранённые изменения")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsRowButton(
                        title = "Сохранить",
                        description = "Применить настройки и проверить подключение.",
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
                        title = "Сбросить",
                        description = "Вернуть настройки по умолчанию.",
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
            }
        }
    }
}
