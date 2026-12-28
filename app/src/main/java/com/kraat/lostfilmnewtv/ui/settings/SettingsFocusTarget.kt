package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode
import com.kraat.lostfilmnewtv.updates.UpdateCheckMode

sealed class SettingsFocusTarget {
    data class PlaybackQuality(val quality: PlaybackQualityPreference) : SettingsFocusTarget()
    data object TorrServePhoneAddress : SettingsFocusTarget()
    data object TorrServeConfigure : SettingsFocusTarget()
    data object TorrServeLogin : SettingsFocusTarget()
    data object TorrServePassword : SettingsFocusTarget()
    data object TorrServePasswordVisibility : SettingsFocusTarget()
    data object TorrServeBaseUrl : SettingsFocusTarget()
    data object TorrServeSave : SettingsFocusTarget()
    data object AutoNext : SettingsFocusTarget()
    data object RememberPosition : SettingsFocusTarget()
    data object SyncPosition : SettingsFocusTarget()
    data object ClearPosition : SettingsFocusTarget()
    data object Readiness : SettingsFocusTarget()
    data object SaveTorrents : SettingsFocusTarget()
    data object MatrixSpeed : SettingsFocusTarget()
    data object TorrServeSearch : SettingsFocusTarget()
    data object TorrServeCheck : SettingsFocusTarget()
    data object TorrServeReset : SettingsFocusTarget()
    data object LostFilmPhoneAddress : SettingsFocusTarget()
    data object LostFilmHost : SettingsFocusTarget()
    data object LostFilmHostSave : SettingsFocusTarget()
    data object MirrorPicker : SettingsFocusTarget()
    data object LostFilmAutomaticMirror : SettingsFocusTarget()
    data object LostFilmHostCheck : SettingsFocusTarget()
    data object LostFilmHostReset : SettingsFocusTarget()
    data object HomeTabs : SettingsFocusTarget()
    data object HomeFavoritesView : SettingsFocusTarget()
    data object HintsToggle : SettingsFocusTarget()
    data object HomeMenuLabelsToggle : SettingsFocusTarget()
    data object HomeMenuAutoHideToggle : SettingsFocusTarget()
    data class UpdateChannel(val mode: UpdateCheckMode) : SettingsFocusTarget()
    data object CheckForUpdates : SettingsFocusTarget()
    data object InstallUpdate : SettingsFocusTarget()
    data object ChannelPicker : SettingsFocusTarget()
    data object CustomMirror : SettingsFocusTarget()
    data object ServerCancel : SettingsFocusTarget()
    data object MirrorCancel : SettingsFocusTarget()
    data object ThemePicker : SettingsFocusTarget()
    data class ChannelMode(val mode: AndroidTvChannelMode) : SettingsFocusTarget()
    data object WatchedMarking : SettingsFocusTarget()
    data object AccountAuth : SettingsFocusTarget()
    data object RemoteHelp : SettingsFocusTarget()
    data object ClearCache : SettingsFocusTarget()
    data object ClearAppData : SettingsFocusTarget()
    data object Diagnostics : SettingsFocusTarget()
    data object AboutGitHubLink : SettingsFocusTarget()
    data object AboutTelegramLink : SettingsFocusTarget()
}

fun SettingsFocusTarget.toTag(): String = when (this) {
    is SettingsFocusTarget.PlaybackQuality -> "settings-quality-${quality.storageValue}"
    SettingsFocusTarget.TorrServePhoneAddress -> "settings-torrserve-phone-address"
    SettingsFocusTarget.TorrServeConfigure -> "settings-torrserve-configure"
    SettingsFocusTarget.TorrServeLogin -> "settings-torrserve-login"
    SettingsFocusTarget.TorrServePassword -> "settings-torrserve-password"
    SettingsFocusTarget.TorrServePasswordVisibility -> "settings-torrserve-password-visibility"
    SettingsFocusTarget.TorrServeBaseUrl -> "settings-torrserve-base-url"
    SettingsFocusTarget.TorrServeSave -> "settings-torrserve-save"
    SettingsFocusTarget.AutoNext -> "settings-auto-next"
    SettingsFocusTarget.RememberPosition -> "settings-remember-position"
    SettingsFocusTarget.SyncPosition -> "settings-sync-position"
    SettingsFocusTarget.ClearPosition -> "settings-clear-position"
    SettingsFocusTarget.Readiness -> "settings-readiness"
    SettingsFocusTarget.SaveTorrents -> "settings-save-torrents"
    SettingsFocusTarget.MatrixSpeed -> "settings-matrix-speed"
    SettingsFocusTarget.TorrServeSearch -> "settings-torrserve-search"
    SettingsFocusTarget.TorrServeCheck -> "settings-torrserve-check"
    SettingsFocusTarget.TorrServeReset -> "settings-torrserve-reset"
    SettingsFocusTarget.LostFilmPhoneAddress -> "settings-lostfilm-phone-address"
    SettingsFocusTarget.LostFilmHost -> "settings-lostfilm-host"
    SettingsFocusTarget.LostFilmHostSave -> "settings-lostfilm-host-save"
    SettingsFocusTarget.MirrorPicker -> "settings-mirror-picker"
    SettingsFocusTarget.LostFilmAutomaticMirror -> "settings-lostfilm-automatic-mirror"
    SettingsFocusTarget.LostFilmHostCheck -> "settings-lostfilm-host-check"
    SettingsFocusTarget.LostFilmHostReset -> "settings-lostfilm-host-reset"
    SettingsFocusTarget.HomeTabs -> "settings-home-tabs"
    SettingsFocusTarget.HomeFavoritesView -> "settings-home-favorites-view"
    SettingsFocusTarget.HintsToggle -> "settings-hints-toggle"
    SettingsFocusTarget.HomeMenuLabelsToggle -> "settings-home-menu-labels-toggle"
    SettingsFocusTarget.HomeMenuAutoHideToggle -> "settings-home-menu-auto-hide-toggle"
    is SettingsFocusTarget.UpdateChannel -> when (mode) {
        UpdateCheckMode.MANUAL -> "settings-update-mode-manual"
        UpdateCheckMode.QUIET_CHECK -> "settings-update-mode-quiet"
    }
    SettingsFocusTarget.CheckForUpdates -> "settings-action-check-updates"
    SettingsFocusTarget.InstallUpdate -> "settings-install-update"
    SettingsFocusTarget.ChannelPicker -> "settings-channel-picker"
    SettingsFocusTarget.CustomMirror -> "settings-custom-mirror"
    SettingsFocusTarget.ServerCancel -> "settings-server-cancel"
    SettingsFocusTarget.MirrorCancel -> "settings-mirror-cancel"
    SettingsFocusTarget.ThemePicker -> "settings-theme-picker"
    is SettingsFocusTarget.ChannelMode -> when (mode) {
        AndroidTvChannelMode.ALL_NEW -> "settings-tv-channel-all-new"
        AndroidTvChannelMode.UNWATCHED -> "settings-tv-channel-unwatched"
        AndroidTvChannelMode.DISABLED -> "settings-tv-channel-disabled"
    }
    SettingsFocusTarget.WatchedMarking -> "settings-watched-marking"
    SettingsFocusTarget.AccountAuth -> "settings-account-auth-action"
    SettingsFocusTarget.RemoteHelp -> "settings-remote-help"
    SettingsFocusTarget.ClearCache -> "settings-clear-cache"
    SettingsFocusTarget.ClearAppData -> "settings-clear-app-data"
    SettingsFocusTarget.Diagnostics -> "settings-diagnostics"
    SettingsFocusTarget.AboutGitHubLink -> "settings-about-github-link"
    SettingsFocusTarget.AboutTelegramLink -> "settings-about-telegram-link"
}

internal fun SettingsFocusTarget.replacement(
    state: SettingsUiState,
    expanded: Boolean,
): SettingsFocusTarget? = when (this) {
    SettingsFocusTarget.MatrixSpeed ->
        SettingsFocusTarget.SaveTorrents.takeUnless { state.showSpeedTest }
    SettingsFocusTarget.TorrServeLogin,
    SettingsFocusTarget.TorrServePassword,
    SettingsFocusTarget.TorrServePasswordVisibility,
    -> when {
        !state.needsCredentials -> SettingsFocusTarget.TorrServeBaseUrl
        !expanded -> SettingsFocusTarget.TorrServeConfigure
        else -> null
    }
    SettingsFocusTarget.TorrServeConfigure ->
        SettingsFocusTarget.TorrServeBaseUrl.takeUnless { state.needsCredentials }
    SettingsFocusTarget.HomeFavoritesView ->
        SettingsFocusTarget.HomeTabs.takeUnless { state.isHomeFavoritesRailEnabled }
    SettingsFocusTarget.SyncPosition ->
        SettingsFocusTarget.RememberPosition.takeUnless { state.rememberPosition }
    SettingsFocusTarget.CheckForUpdates,
    SettingsFocusTarget.InstallUpdate,
    -> state.updateFallback(this)
    else -> null
}

private fun SettingsUiState.updateFallback(target: SettingsFocusTarget): SettingsFocusTarget? {
    val check = SettingsFocusTarget.CheckForUpdates
    val install = SettingsFocusTarget.InstallUpdate
    val canInstall = !installUrl.isNullOrBlank() && !isDownloadingUpdate
    return when {
        target == check && !isCheckingForUpdates -> null
        target == install && canInstall -> null
        !isCheckingForUpdates -> check
        canInstall -> install
        else -> SettingsFocusTarget.UpdateChannel(UpdateCheckMode.MANUAL)
    }
}

internal enum class SettingsRow { QUALITY, SERVER, SERVER_SAVE, MIRROR_SAVE }

internal val SettingsFocusTarget.row: SettingsRow?
    get() = when (this) {
        is SettingsFocusTarget.PlaybackQuality -> SettingsRow.QUALITY
        SettingsFocusTarget.TorrServePhoneAddress,
        SettingsFocusTarget.TorrServeCheck,
        SettingsFocusTarget.TorrServeSearch,
        -> SettingsRow.SERVER
        SettingsFocusTarget.TorrServeSave,
        SettingsFocusTarget.ServerCancel,
        -> SettingsRow.SERVER_SAVE
        SettingsFocusTarget.LostFilmHostSave,
        SettingsFocusTarget.MirrorCancel,
        -> SettingsRow.MIRROR_SAVE
        else -> null
    }

// Read at key dispatch, even when several moves arrive before the next composition.
internal class SettingsRowFocus {
    private val last = mutableMapOf<SettingsRow, SettingsFocusTarget>()

    fun record(target: SettingsFocusTarget) {
        target.row?.let { last[it] = target }
    }

    fun resolve(default: SettingsFocusTarget): SettingsFocusTarget = last[default.row] ?: default
}

// Home opens Settings on key down. Ignore a release that started on another screen.
@Composable
internal fun Modifier.openSectionOnConfirm(onLeft: () -> Unit, open: () -> Unit): Modifier {
    var pressed by remember { mutableStateOf<Key?>(null) }
    return onFocusChanged { if (!it.hasFocus) pressed = null }.onPreviewKeyEvent { event ->
        when (event.key) {
            Key.DirectionLeft -> {
                if (event.type == KeyEventType.KeyDown) onLeft()
                true
            }
            Key.DirectionRight -> {
                if (event.type == KeyEventType.KeyDown) open()
                true
            }
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                if (event.type == KeyEventType.KeyDown) {
                    if (event.nativeKeyEvent.repeatCount == 0) pressed = event.key
                } else {
                    if (pressed == event.key && !event.nativeKeyEvent.isCanceled) open()
                    pressed = null
                }
                true
            }
            else -> false
        }
    }
}

internal fun SettingsSection.targetContentTag(
    state: SettingsUiState,
    torrServeExpanded: Boolean,
    isAuthenticated: Boolean,
    activeLostFilmHost: String,
    rememberedActionBySection: Map<String, SettingsFocusTarget>,
): SettingsFocusTarget {
    val remembered = rememberedActionBySection[name]
    if (remembered != null) return remembered.replacement(state, torrServeExpanded) ?: remembered
    return when (this) {
        SettingsSection.PLAYBACK -> SettingsFocusTarget.PlaybackQuality(state.playbackQuality)
        SettingsSection.INTERFACE -> SettingsFocusTarget.ThemePicker
        SettingsSection.TORRSERVE -> SettingsFocusTarget.TorrServePhoneAddress
        SettingsSection.UPDATES -> SettingsFocusTarget.UpdateChannel(state.updateMode)
        SettingsSection.SOURCE -> {
            val host = activeLostFilmHost.ifBlank { LostFilmBaseUrl.DEFAULT }
            if (!isAuthenticated) {
                SettingsFocusTarget.AccountAuth
            } else if (host in LostFilmBaseUrl.selectableMirrors) {
                SettingsFocusTarget.MirrorPicker
            } else {
                SettingsFocusTarget.CustomMirror
            }
        }
        SettingsSection.ABOUT -> SettingsFocusTarget.RemoteHelp
    }
}
