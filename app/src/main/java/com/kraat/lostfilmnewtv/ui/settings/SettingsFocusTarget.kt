package com.kraat.lostfilmnewtv.ui.settings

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
    data object SaveTorrents : SettingsFocusTarget()
    data object MatrixSpeed : SettingsFocusTarget()
    data object TorrServeCheck : SettingsFocusTarget()
    data object TorrServeReset : SettingsFocusTarget()
    data object LostFilmPhoneAddress : SettingsFocusTarget()
    data object LostFilmHost : SettingsFocusTarget()
    data object LostFilmHostSave : SettingsFocusTarget()
    data class LostFilmMirror(val url: String) : SettingsFocusTarget()
    data object LostFilmAutomaticMirror : SettingsFocusTarget()
    data object LostFilmHostCheck : SettingsFocusTarget()
    data object LostFilmHostReset : SettingsFocusTarget()
    data object HomeFavoritesToggle : SettingsFocusTarget()
    data object HomeFavoritesView : SettingsFocusTarget()
    data object HomeMoviesToggle : SettingsFocusTarget()
    data object HomeSeriesToggle : SettingsFocusTarget()
    data object HintsToggle : SettingsFocusTarget()
    data object HomeMenuLabelsToggle : SettingsFocusTarget()
    data class UpdateChannel(val mode: UpdateCheckMode) : SettingsFocusTarget()
    data object CheckForUpdates : SettingsFocusTarget()
    data object InstallUpdate : SettingsFocusTarget()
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
    SettingsFocusTarget.SaveTorrents -> "settings-save-torrents"
    SettingsFocusTarget.MatrixSpeed -> "settings-matrix-speed"
    SettingsFocusTarget.TorrServeCheck -> "settings-torrserve-check"
    SettingsFocusTarget.TorrServeReset -> "settings-torrserve-reset"
    SettingsFocusTarget.LostFilmPhoneAddress -> "settings-lostfilm-phone-address"
    SettingsFocusTarget.LostFilmHost -> "settings-lostfilm-host"
    SettingsFocusTarget.LostFilmHostSave -> "settings-lostfilm-host-save"
    is SettingsFocusTarget.LostFilmMirror -> "settings-lostfilm-mirror-${url.substringAfter("://")}"
    SettingsFocusTarget.LostFilmAutomaticMirror -> "settings-lostfilm-automatic-mirror"
    SettingsFocusTarget.LostFilmHostCheck -> "settings-lostfilm-host-check"
    SettingsFocusTarget.LostFilmHostReset -> "settings-lostfilm-host-reset"
    SettingsFocusTarget.HomeFavoritesToggle -> "settings-home-favorites-toggle"
    SettingsFocusTarget.HomeFavoritesView -> "settings-home-favorites-view"
    SettingsFocusTarget.HomeMoviesToggle -> "settings-home-movies-toggle"
    SettingsFocusTarget.HomeSeriesToggle -> "settings-home-series-toggle"
    SettingsFocusTarget.HintsToggle -> "settings-hints-toggle"
    SettingsFocusTarget.HomeMenuLabelsToggle -> "settings-home-menu-labels-toggle"
    is SettingsFocusTarget.UpdateChannel -> when (mode) {
        UpdateCheckMode.MANUAL -> "settings-update-mode-manual"
        UpdateCheckMode.QUIET_CHECK -> "settings-update-mode-quiet"
    }
    SettingsFocusTarget.CheckForUpdates -> "settings-action-check-updates"
    SettingsFocusTarget.InstallUpdate -> "settings-install-update"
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
