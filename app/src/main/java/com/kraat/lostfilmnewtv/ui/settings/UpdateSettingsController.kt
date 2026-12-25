package com.kraat.lostfilmnewtv.ui.settings

import android.os.SystemClock
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.updates.ApkLaunchResult
import com.kraat.lostfilmnewtv.updates.AppUpdateCoordinator
import com.kraat.lostfilmnewtv.updates.AppUpdateRefreshResult
import com.kraat.lostfilmnewtv.updates.ReleaseApkLauncher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class UpdateSettingsController(
    private val strings: AppStrings,
    private val appUpdateCoordinator: AppUpdateCoordinator,
    private val releaseApkLauncher: ReleaseApkLauncher,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
    private val uiState: MutableStateFlow<SettingsUiState>,
) {
    private var activeRefreshJob: Job? = null
    private var installJob: Job? = null
    private var refreshRequestToken: Long = 0
    private var lastCheckElapsedMs: Long? = null

    init {
        scope.launch(ioDispatcher) {
            appUpdateCoordinator.savedUpdateState.drop(1).collectLatest { savedUpdate ->
                uiState.update {
                    it.copy(
                        savedAppUpdate = savedUpdate,
                        installUrl = savedUpdate?.apkUrl,
                    )
                }
            }
        }
    }

    fun onCheckForUpdatesClick() {
        val now = SystemClock.elapsedRealtime()
        val lastCheck = lastCheckElapsedMs
        if (lastCheck != null && now - lastCheck < UPDATE_CHECK_DEBOUNCE_MS) return
        lastCheckElapsedMs = now
        refreshUpdateInfo()
    }

    fun onInstallUpdateFailed(result: ApkLaunchResult = ApkLaunchResult.FAILED) {
        uiState.update {
            it.copy(
                updateFailed = true,
                statusText = strings[result.message],
                isDownloadingUpdate = false,
                installDownloadProgress = null,
            )
        }
    }

    fun onInstallDownloadProgress(isDownloading: Boolean) {
        uiState.update {
            it.copy(
                isDownloadingUpdate = isDownloading,
                installDownloadProgress = if (isDownloading) it.installDownloadProgress else null,
                updateFailed = false,
                statusText = if (isDownloading) {
                    strings[R.string.update_downloading]
                } else {
                    it.statusText
                },
            )
        }
    }

    private fun onInstallDownloadProgress(progress: Int) {
        val percent = progress.coerceIn(0, MAX_PROGRESS)
        uiState.update {
            it.copy(
                isDownloadingUpdate = true,
                installDownloadProgress = percent,
                updateFailed = false,
                statusText = "${strings[R.string.update_downloading]} $percent%",
            )
        }
    }

    fun installUpdate() {
        if (installJob?.isActive == true || uiState.value.isCheckingForUpdates) return
        uiState.update {
            it.copy(
                updateFailed = false,
                statusText = strings[R.string.update_checking],
                isCheckingForUpdates = true,
            )
        }
        installJob = scope.launch(ioDispatcher) {
            try {
                val result = appUpdateCoordinator.refreshSavedUpdateState()
                uiState.update { it.toCheckedState(result, strings) }
                if (result !is AppUpdateRefreshResult.UpdateSaved) return@launch

                onInstallDownloadProgress(0)
                val launched = releaseApkLauncher.launch(
                    apkUrl = result.savedUpdate.apkUrl,
                    onDownloadingChange = { onInstallDownloadProgress(it) },
                    onDownloadProgress = { onInstallDownloadProgress(it) },
                )
                if (launched == ApkLaunchResult.OPENED) {
                    uiState.update {
                        it.copy(
                            updateFailed = false,
                            statusText = strings[R.string.update_installer_open],
                            isDownloadingUpdate = false,
                            installDownloadProgress = null,
                        )
                    }
                } else {
                    onInstallUpdateFailed(launched)
                }
            } finally {
                installJob = null
            }
        }
    }

    fun refreshUpdateInfo() {
        if (installJob?.isActive == true) return
        val requestToken = ++refreshRequestToken
        activeRefreshJob?.cancel()
        uiState.update {
            it.copy(
                updateFailed = false,
                statusText = strings[R.string.update_checking],
                isCheckingForUpdates = true,
                isDownloadingUpdate = false,
                installDownloadProgress = null,
            )
        }
        activeRefreshJob = scope.launch(ioDispatcher) {
            val result = appUpdateCoordinator.refreshSavedUpdateState()
            if (refreshRequestToken == requestToken) {
                uiState.update { it.toCheckedState(result, strings) }
            }
        }
    }
}

private fun SettingsUiState.toCheckedState(
    result: AppUpdateRefreshResult,
    strings: AppStrings,
): SettingsUiState = when (result) {
    is AppUpdateRefreshResult.UpToDate -> copy(
        installedVersionText = result.installedVersion,
        savedAppUpdate = null,
        latestVersionText = result.installedVersion,
        updateFailed = false,
        statusText = strings[R.string.update_current],
        isCheckingForUpdates = false,
        isDownloadingUpdate = false,
        installDownloadProgress = null,
        installUrl = null,
    )
    is AppUpdateRefreshResult.UpdateSaved -> copy(
        savedAppUpdate = result.savedUpdate.copy(manuallyChecked = true),
        latestVersionText = result.savedUpdate.latestVersion,
        updateFailed = false,
        statusText = strings[R.string.settings_updates_available],
        isCheckingForUpdates = false,
        isDownloadingUpdate = false,
        installDownloadProgress = null,
        installUrl = result.savedUpdate.apkUrl,
    )
    is AppUpdateRefreshResult.FailedKeptPrevious -> copy(
        installedVersionText = result.installedVersion,
        updateFailed = true,
        statusText = result.message,
        isCheckingForUpdates = false,
        isDownloadingUpdate = false,
        installDownloadProgress = null,
    )
    is AppUpdateRefreshResult.FailedEmpty -> copy(
        installedVersionText = result.installedVersion,
        savedAppUpdate = null,
        latestVersionText = null,
        updateFailed = true,
        statusText = result.message,
        isCheckingForUpdates = false,
        isDownloadingUpdate = false,
        installDownloadProgress = null,
        installUrl = null,
    )
}

private const val UPDATE_CHECK_DEBOUNCE_MS = 1000L
private const val MAX_PROGRESS = 100
