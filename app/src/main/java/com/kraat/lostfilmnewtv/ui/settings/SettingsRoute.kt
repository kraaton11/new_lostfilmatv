package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kraat.lostfilmnewtv.ui.components.LocalLostFilmBaseUrl

@Composable
fun SettingsRoute(
    viewModel: SettingsViewModel = hiltViewModel(),
    initialSection: String? = null,
    isAuthenticated: Boolean = false,
    onAuthClick: () -> Unit = {},
    onNavigateBack: () -> Unit = {},
) {
    val state = viewModel.uiState.collectAsStateWithLifecycle()

    DisposableEffect(viewModel) {
        onDispose(viewModel::stopPhoneAddressInput)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.stopPhoneAddressInput() }
    LaunchedEffect(Unit) { viewModel.onScreenShown() }
    LaunchedEffect(initialSection) {
        if (initialSection != null) viewModel.onDeepLinkSection(initialSection)
    }

    SettingsScreen(
        currentSection = state.value.currentSection,
        selectedQuality = state.value.playbackQuality,
        selectedUpdateMode = state.value.updateMode,
        selectedChannelMode = state.value.channelMode,
        selectedTheme = state.value.appTheme,
        isHomeFavoritesRailEnabled = state.value.isHomeFavoritesRailEnabled,
        showFavoriteSeries = state.value.showFavoriteSeries,
        isHomeMoviesEnabled = state.value.isHomeMoviesEnabled,
        isHomeSeriesEnabled = state.value.isHomeSeriesEnabled,
        isHomeMenuLabelsEnabled = state.value.isHomeMenuLabelsEnabled,
        selectedWatchedMarkingMode = state.value.watchedMarkingMode,
        torrServeBaseUrl = state.value.torrServeBaseUrl,
        torrServeLogin = state.value.torrServeLogin,
        torrServePassword = state.value.torrServePassword,
        hasUnsavedTorrServeChanges = state.value.hasUnsavedTorrServeChanges,
        isTorrServeConnected = state.value.isTorrServeConnected,
        isTorrServeClientAvailable = state.value.isTorrServeClientAvailable,
        lostFilmHost = state.value.lostFilmHost,
        appliedLostFilmHost = state.value.appliedLostFilmHost,
        activeLostFilmHost = LocalLostFilmBaseUrl.current,
        isCheckingLostFilmHost = state.value.isCheckingLostFilmHost,
        isLostFilmAutomaticMirror = state.value.isLostFilmAutomaticMirror,
        lostFilmHostStatusText = state.value.lostFilmHostStatusText,
        torrServeStatusText = state.value.torrServeStatusText,
        isCheckingTorrServe = state.value.isCheckingTorrServe,
        isAuthenticated = isAuthenticated,
        phoneAddressSection = state.value.phoneAddressSection,
        phoneAddressInput = state.value.phoneAddressInput,
        installedVersionText = state.value.installedVersionText,
        latestVersionText =
        state.value.savedAppUpdate?.latestVersion ?: state.value.latestVersionText,
        statusText = state.value.statusText,
        isCheckingForUpdates = state.value.isCheckingForUpdates,
        isDownloadingUpdate = state.value.isDownloadingUpdate,
        installDownloadProgress = state.value.installDownloadProgress,
        installUrl = state.value.installUrl,
        cacheClearState = state.value.cacheClearState,
        settingsSaveErrorText = state.value.settingsSaveErrorText,
        actions = SettingsActions(
            onClearCache = viewModel::clearCache,
            onSectionSelected = viewModel::onSectionSelected,
            onStartPhoneAddressInput = viewModel::startPhoneAddressInput,
            onStartPhoneMirrorAddressInput = viewModel::startPhoneMirrorAddressInput,
            onClosePhoneAddressInput = viewModel::stopPhoneAddressInput,
            onNavigateBack = onNavigateBack,
            onQualitySelected = viewModel::onPlaybackQualitySelected,
            onWatchedMarkingModeSelected = viewModel::onWatchedMarkingModeSelected,
            onTorrServeLoginChanged = viewModel::onTorrServeLoginChanged,
            onTorrServePasswordChanged = viewModel::onTorrServePasswordChanged,
            onCheckLostFilmHostClick = viewModel::onCheckLostFilmHostClick,
            onSelectLostFilmMirror = viewModel::onSelectLostFilmMirror,
            onToggleLostFilmAutomaticMirror = viewModel::onToggleLostFilmAutomaticMirror,
            onLostFilmHostChanged = viewModel::onLostFilmHostChanged,
            onSaveLostFilmHostClick = viewModel::onSaveLostFilmHostClick,
            onResetLostFilmHostClick = viewModel::onResetLostFilmHostClick,
            onTorrServeBaseUrlChanged = viewModel::onTorrServeBaseUrlChanged,
            onSaveTorrServeClick = viewModel::onSaveTorrServeBaseUrlClick,
            onResetTorrServeClick = viewModel::onResetTorrServeBaseUrlClick,
            onCheckTorrServeClick = viewModel::onCheckTorrServeClick,
            onAuthClick = onAuthClick,
            onUpdateModeSelected = viewModel::onUpdateModeSelected,
            onChannelModeSelected = viewModel::onChannelModeSelected,
            onThemeSelected = viewModel::onThemeSelected,
            onFavoriteSeriesSelected = viewModel::onFavoriteSeriesSelected,
            onHomeFavoritesRailVisibilitySelected = viewModel::onHomeFavoritesRailVisibilitySelected,
            onHomeMoviesVisibilitySelected = viewModel::onHomeMoviesVisibilitySelected,
            onHomeSeriesVisibilitySelected = viewModel::onHomeSeriesVisibilitySelected,
            onHomeMenuLabelsVisibilitySelected = viewModel::onHomeMenuLabelsVisibilitySelected,
            onCheckForUpdatesClick = viewModel::onCheckForUpdatesClick,
            onInstallUpdateClick = viewModel::installUpdate,
        ),
    )
}
