package com.kraat.lostfilmnewtv.ui.settings

import com.kraat.lostfilmnewtv.platform.torrserve.MatrixSpeed
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import com.kraat.lostfilmnewtv.playback.WatchedMarkingMode
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.updates.UpdateCheckMode

@Suppress("LongParameterList")
class SettingsActions(
    val onClearCache: () -> Unit = {},
    val onClearAppData: () -> Boolean = { false },
    val onSendDiagnostics: () -> Unit = {},
    val onSectionSelected: (SettingsSection) -> Unit = {},
    val onStartPhoneAddressInput: () -> Unit = {},
    val onStartPhoneMirrorAddressInput: () -> Unit = {},
    val onClosePhoneAddressInput: () -> Unit = {},
    val onNavigateBack: () -> Unit = {},
    val onQualitySelected: (PlaybackQualityPreference) -> Unit,
    val onToggleAutoNext: () -> Unit = {},
    val onToggleRememberPosition: () -> Unit = {},
    val onToggleSyncPosition: () -> Unit = {},
    val onToggleSaveTorrents: () -> Unit = {},
    val onWatchedMarkingModeSelected: (WatchedMarkingMode) -> Unit = {},
    val onTorrServeLoginChanged: (String) -> Unit = {},
    val onTorrServePasswordChanged: (String) -> Unit = {},
    val onTorrServeBaseUrlChanged: (String) -> Unit = {},
    val onCancelServer: () -> Unit = {},
    val onSaveTorrServeClick: () -> Unit = {},
    val onResetTorrServeClick: () -> Unit = {},
    val findTorrServe: suspend () -> List<String> = { emptyList() },
    val onSelectTorrServe: (String) -> Unit = {},
    val measureSpeed: suspend () -> MatrixSpeed? = { null },
    val onCheckTorrServeClick: () -> Unit = {},
    val onCheckLostFilmHostClick: () -> Unit = {},
    val onSelectLostFilmMirror: (String) -> Unit = {},
    val onToggleLostFilmAutomaticMirror: () -> Unit = {},
    val onLostFilmHostChanged: (String) -> Unit = {},
    val onSaveLostFilmHostClick: () -> Unit = {},
    val onResetLostFilmHostClick: () -> Unit = {},
    val onAuthClick: () -> Unit = {},
    val onUpdateModeSelected: (UpdateCheckMode) -> Unit,
    val onThemeSelected: (AppTheme) -> Unit = {},
    val onChannelModeSelected: (AndroidTvChannelMode) -> Unit,
    val onFavoriteSeriesSelected: (Boolean) -> Unit = {},
    val onHomeFavoritesRailVisibilitySelected: (Boolean) -> Unit = {},
    val onHomeMoviesVisibilitySelected: (Boolean) -> Unit = {},
    val onHomeSeriesVisibilitySelected: (Boolean) -> Unit = {},
    val onHomeScheduleVisibilitySelected: (Boolean) -> Unit = {},
    val onHomeHistoryVisibilitySelected: (Boolean) -> Unit = {},
    val onHomeFiltersVisibilitySelected: (Boolean) -> Unit = {},
    val onHomeMenuLabelsVisibilitySelected: (Boolean) -> Unit = {},
    val onToggleHomeMenuAutoHide: () -> Unit = {},
    val onCheckForUpdatesClick: () -> Unit,
    val onInstallUpdateClick: () -> Unit,
)
