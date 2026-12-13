package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.hilt.navigation.compose.hiltViewModel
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

    DisposableEffect(viewModel) {
        onDispose(viewModel::stopPhoneAddressInput)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.stopPhoneAddressInput() }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.diagnosticsReports.collect { report ->
            shareDiagnostics(context, report)
        }
    }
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
            onSendDiagnostics = viewModel::sendDiagnostics,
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
            onSiloServerBaseUrlChanged = viewModel::onSiloServerBaseUrlChanged,
            onSaveSiloServerClick = viewModel::onSaveSiloServerClick,
            onResetSiloServerClick = viewModel::onResetSiloServerClick,
            onCheckSiloServerClick = viewModel::onCheckSiloServerClick,
            onAuthClick = onAuthClick,
            onUpdateModeSelected = viewModel::onUpdateModeSelected,
            onChannelModeSelected = viewModel::onChannelModeSelected,
            onThemeSelected = viewModel::onThemeSelected,
            onFavoriteSeriesSelected = viewModel::onFavoriteSeriesSelected,
            onHomeFavoritesRailVisibilitySelected =
            viewModel::onHomeFavoritesRailVisibilitySelected,
            onHomeMoviesVisibilitySelected = viewModel::onHomeMoviesVisibilitySelected,
            onHomeSeriesVisibilitySelected = viewModel::onHomeSeriesVisibilitySelected,
            onHomeMenuLabelsVisibilitySelected = viewModel::onHomeMenuLabelsVisibilitySelected,
            onCheckForUpdatesClick = viewModel::onCheckForUpdatesClick,
            onInstallUpdateClick = viewModel::installUpdate,
        ),
    )
}

private fun shareDiagnostics(context: android.content.Context, report: String) {
    val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_TEXT, report)
        putExtra(android.content.Intent.EXTRA_SUBJECT, "LostFilm New TV diagnostics")
    }
    val chooser = android.content.Intent.createChooser(
        sendIntent,
        context.getString(com.kraat.lostfilmnewtv.R.string.settings_send_diagnostics_chooser),
    ).apply { addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK) }
    try {
        context.startActivity(chooser)
    } catch (_: android.content.ActivityNotFoundException) {
        // No handler on this TV: keep the report in a file the user can fetch via adb/USB.
        try {
            val dir = java.io.File(context.cacheDir, "diagnostics").apply { mkdirs() }
            java.io.File(dir, "lostfilm-diagnostics.txt").writeText(report)
        } catch (failure: java.io.IOException) {
            android.util.Log.w(
                "SettingsRoute",
                "Could not write diagnostics report to cache",
                failure,
            )
        }
    }
}
