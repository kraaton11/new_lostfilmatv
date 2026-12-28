package com.kraat.lostfilmnewtv.ui.settings

import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClient
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import com.kraat.lostfilmnewtv.playback.WatchedMarkingMode
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.updates.SavedAppUpdate
import com.kraat.lostfilmnewtv.updates.UpdateCheckMode

data class SettingsUiState(
    val currentSection: SettingsSection = SettingsSection.PLAYBACK,
    val isLoading: Boolean = false,
    val playbackQuality: PlaybackQualityPreference = PlaybackQualityPreference.Q1080,
    val updateMode: UpdateCheckMode = UpdateCheckMode.QUIET_CHECK,
    val channelMode: AndroidTvChannelMode = AndroidTvChannelMode.ALL_NEW,
    val isHomeFavoritesRailEnabled: Boolean = true,
    val showFavoriteSeries: Boolean = false,
    val isHomeMoviesEnabled: Boolean = true,
    val isHomeSeriesEnabled: Boolean = true,
    val isHomeScheduleEnabled: Boolean = true,
    val isHomeHistoryEnabled: Boolean = true,
    val isHomeFiltersEnabled: Boolean = true,
    val isHomeMenuLabelsEnabled: Boolean = true,
    val isHomeMenuAutoHideEnabled: Boolean = false,
    val autoNext: Boolean = true,
    val rememberPosition: Boolean = true,
    val syncPosition: Boolean = false,
    val saveTorrents: Boolean = true,
    val watchedMarkingMode: WatchedMarkingMode = WatchedMarkingMode.AUTO,
    val savedServerAddress: String = "",
    val serverWriteError: String? = null,
    val savingServer: Boolean = false,
    val savingMirror: Boolean = false,
    val torrServeBaseUrl: String = "",
    val settingsSaveErrorText: String? = null,
    val torrServeLogin: String = "",
    val torrServePassword: String = "",
    val hasUnsavedTorrServeChanges: Boolean = false,
    val installedClients: List<TorrServeClient> = emptyList(),
    val isTorrServeClientAvailable: Boolean? = null,
    val showMatrixCredentials: Boolean = false,
    val torrServeUpgradedToHttps: Boolean = false,
    val isTorrServeConnected: Boolean = false,
    val lostFilmHost: String = "",
    val appliedLostFilmHost: String = "",
    val isCheckingLostFilmHost: Boolean = false,
    val isLostFilmAutomaticMirror: Boolean = false,
    val lostFilmHostStatusText: String? = null,
    val torrServeStatusText: String? = null,
    val isCheckingTorrServe: Boolean = false,
    val installedVersionText: String = "",
    val savedAppUpdate: SavedAppUpdate? = null,
    val latestVersionText: String? = null,
    val updateFailed: Boolean = false,
    val statusText: String? = null,
    val isCheckingForUpdates: Boolean = false,
    val isDownloadingUpdate: Boolean = false,
    val installDownloadProgress: Int? = null,
    val installUrl: String? = null,
    val appTheme: AppTheme = AppTheme.CLASSIC,
    val phoneAddressSection: SettingsSection = SettingsSection.TORRSERVE,
    val phoneAddressInput: PhoneAddressInput = PhoneAddressInput.Idle,
    val cacheClearState: CacheClearState = CacheClearState.IDLE,
    val diagnosticsState: DiagnosticsState = DiagnosticsState.IDLE,
)

sealed interface PhoneAddressInput {
    data object Idle : PhoneAddressInput
    data object Starting : PhoneAddressInput
    data class Waiting(val url: String) : PhoneAddressInput
    data class Error(val message: String) : PhoneAddressInput
    data object Received : PhoneAddressInput
}

enum class CacheClearState {
    IDLE,
    CLEARING,
    CLEARED,
    FAILED,
}

enum class DiagnosticsState {
    IDLE,
    COLLECTING,
    READY,
    FAILED,
}

internal val SettingsUiState.hasMirrorDraft: Boolean
    get() = (normalizeLostFilmHost(lostFilmHost) ?: lostFilmHost.trim()) != appliedLostFilmHost

internal val SettingsUiState.hasDrafts: Boolean
    get() = hasMirrorDraft || hasUnsavedTorrServeChanges
