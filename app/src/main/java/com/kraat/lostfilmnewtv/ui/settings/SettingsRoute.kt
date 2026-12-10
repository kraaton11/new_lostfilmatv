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

    // savedAppUpdate.latestVersion приоритетнее поля latestVersionText в UiState:
    // Route подмешивает его в копию состояния перед передачей в экран.
    val screenState = state.value.copy(
        latestVersionText =
        state.value.savedAppUpdate?.latestVersion ?: state.value.latestVersionText,
    )
    SettingsScreen(
        state = screenState,
        activeLostFilmHost = LocalLostFilmBaseUrl.current,
        isAuthenticated = isAuthenticated,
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
