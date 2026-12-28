package com.kraat.lostfilmnewtv.ui.settings

import android.app.ActivityManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kraat.lostfilmnewtv.ui.components.LocalLostFilmBaseUrl

@Suppress("LongMethod")
@Composable
fun SettingsRoute(
    viewModel: SettingsViewModel = hiltViewModel(),
    initialSection: String? = null,
    isAuthenticated: Boolean = false,
    onAuthClick: () -> Unit = {},
    onNavigateBack: () -> Unit = {},
) {
    val state = viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    DisposableEffect(viewModel) {
        onDispose(viewModel::stopPhoneAddressInput)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.stopPhoneAddressInput() }
    DiagnosticsExport(viewModel.diagnosticsReports)
    LaunchedEffect(Unit) { viewModel.onScreenShown() }
    var applied by rememberSaveable(initialSection) { mutableStateOf(false) }
    LaunchedEffect(initialSection) {
        if (!applied && initialSection != null) {
            viewModel.onDeepLinkSection(initialSection)
            applied = true
        }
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
            onClearAppData = { requestAppDataReset(context) },
            onSendDiagnostics = viewModel::sendDiagnostics,
            onSectionSelected = viewModel::onSectionSelected,
            onStartPhoneAddressInput = viewModel::startPhoneAddressInput,
            onStartPhoneMirrorAddressInput = viewModel::startPhoneMirrorAddressInput,
            onClosePhoneAddressInput = viewModel::stopPhoneAddressInput,
            onNavigateBack = onNavigateBack,
            onQualitySelected = viewModel::onPlaybackQualitySelected,
            onToggleAutoNext = viewModel::onToggleAutoNext,
            onToggleRememberPosition = viewModel::onToggleRememberPosition,
            onToggleSyncPosition = viewModel::onToggleSyncPosition,
            onToggleSaveTorrents = viewModel::onToggleSaveTorrents,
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
            onCancelServer = viewModel::cancelServerEdits,
            onSaveTorrServeClick = viewModel::onSaveTorrServeBaseUrlClick,
            onResetTorrServeClick = viewModel::onResetTorrServeBaseUrlClick,
            findTorrServe = viewModel::findTorrServe,
            onSelectTorrServe = viewModel::onSelectTorrServe,
            measureSpeed = viewModel::measureSpeed,
            onCheckTorrServeClick = viewModel::onCheckTorrServeClick,
            onAuthClick = onAuthClick,
            onUpdateModeSelected = viewModel::onUpdateModeSelected,
            onChannelModeSelected = viewModel::onChannelModeSelected,
            onThemeSelected = viewModel::onThemeSelected,
            onFavoriteSeriesSelected = viewModel::onFavoriteSeriesSelected,
            onHomeFavoritesRailVisibilitySelected =
            viewModel::onHomeFavoritesRailVisibilitySelected,
            onHomeMoviesVisibilitySelected = viewModel::onHomeMoviesVisibilitySelected,
            onHomeSeriesVisibilitySelected = viewModel::onHomeSeriesVisibilitySelected,
            onHomeScheduleVisibilitySelected = viewModel::onHomeScheduleVisibilitySelected,
            onHomeHistoryVisibilitySelected = viewModel::onHomeHistoryVisibilitySelected,
            onHomeFiltersVisibilitySelected = viewModel::onHomeFiltersVisibilitySelected,
            onHomeMenuLabelsVisibilitySelected = viewModel::onHomeMenuLabelsVisibilitySelected,
            onToggleHomeMenuAutoHide = viewModel::onToggleHomeMenuAutoHide,
            onCheckForUpdatesClick = viewModel::onCheckForUpdatesClick,
            onInstallUpdateClick = viewModel::installUpdate,
        ),
    )
}

internal fun requestAppDataReset(context: Context): Boolean = try {
    context.getSystemService(ActivityManager::class.java)?.clearApplicationUserData() == true
} catch (_: SecurityException) {
    false
}
