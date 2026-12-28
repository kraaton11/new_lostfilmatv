package com.kraat.lostfilmnewtv.ui.settings

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.BuildConfig
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.mirror.LostFilmMirrorChecker
import com.kraat.lostfilmnewtv.data.repository.AppCacheCleaner
import com.kraat.lostfilmnewtv.data.settings.PhoneAddressServer
import com.kraat.lostfilmnewtv.di.IoDispatcher
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeTrace
import com.kraat.lostfilmnewtv.playback.DEFAULT_TORRSERVE_BASE_URL
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import com.kraat.lostfilmnewtv.playback.WatchedMarkingMode
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelBackgroundScheduler
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelSyncManager
import com.kraat.lostfilmnewtv.ui.home.HomeFeedMode
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.ui.theme.ThemeController
import com.kraat.lostfilmnewtv.updates.AppUpdateBackgroundScheduler
import com.kraat.lostfilmnewtv.updates.AppUpdateCoordinator
import com.kraat.lostfilmnewtv.updates.ReleaseApkLauncher
import com.kraat.lostfilmnewtv.updates.UpdateCheckMode
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val strings: AppStrings,
    private val preferencesStore: PlaybackPreferencesStore,
    private val appUpdateCoordinator: AppUpdateCoordinator,
    private val homeChannelSyncManager: HomeChannelSyncManager,
    private val homeChannelBackgroundScheduler: HomeChannelBackgroundScheduler,
    private val appUpdateBackgroundScheduler: AppUpdateBackgroundScheduler,
    private val releaseApkLauncher: ReleaseApkLauncher,
    private val torrServeEndpointChecker: TorrServeEndpointChecker,
    private val lostFilmMirrorChecker: LostFilmMirrorChecker,
    private val themeController: ThemeController,
    private val phoneAddressServer: PhoneAddressServer,
    private val cacheCleaner: AppCacheCleaner,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val lostFilmMirror: LostFilmBaseUrl = LostFilmBaseUrl(),
) : ViewModel() {

    private var torrServeClientCheckJob: Job? = null
    private var phoneAddressJob: Job? = null

    private var persistSequence = 0L
    private val latestPersistSequenceByKey = mutableMapOf<Any, Long>()

    private val initialSavedUpdate = appUpdateCoordinator.savedUpdateState.value

    private val _uiState = MutableStateFlow(
        SettingsUiState(
            appTheme = themeController.theme.value,
            installedVersionText = BuildConfig.VERSION_NAME,
            savedAppUpdate = initialSavedUpdate,
            installUrl = initialSavedUpdate?.apkUrl,
        ).refreshStoredSettings(preferencesStore, latestPersistSequenceByKey.keys),
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val _railVisibilityEvents =
        MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
    val railVisibilityEvents: SharedFlow<Boolean> = _railVisibilityEvents.asSharedFlow()
    private val _homeModeVisibilityEvents =
        MutableSharedFlow<Pair<HomeFeedMode, Boolean>>(extraBufferCapacity = 4)
    val homeModeVisibilityEvents: SharedFlow<Pair<HomeFeedMode, Boolean>> =
        _homeModeVisibilityEvents.asSharedFlow()
    private val _homeMenuLabelsVisibilityEvents =
        MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
    val homeMenuLabelsVisibilityEvents: SharedFlow<Boolean> =
        _homeMenuLabelsVisibilityEvents.asSharedFlow()

    private val _diagnosticsReports =
        MutableSharedFlow<String>(extraBufferCapacity = 1)
    val diagnosticsReports: SharedFlow<String> = _diagnosticsReports.asSharedFlow()

    private val updateController = UpdateSettingsController(
        strings = strings,
        appUpdateCoordinator = appUpdateCoordinator,
        releaseApkLauncher = releaseApkLauncher,
        scope = viewModelScope,
        ioDispatcher = ioDispatcher,
        uiState = _uiState,
    )

    private val torrServeController = TorrServeAndMirrorSettingsController(
        strings = strings,
        preferencesStore = preferencesStore,
        torrServeEndpointChecker = torrServeEndpointChecker,
        lostFilmMirrorChecker = lostFilmMirrorChecker,
        lostFilmMirror = lostFilmMirror,
        host = SettingsControllerHost(
            scope = viewModelScope,
            ioDispatcher = ioDispatcher,
            uiState = _uiState,
            persistWrite = { key, write, apply, revert, afterWrite ->
                persist(key, write, apply, revert, afterWrite)
            },
            checkTorrServeClient = { checkTorrServeClient() },
            syncHomeChannelAfterMirrorChange = {
                viewModelScope.launch(ioDispatcher) { homeChannelSyncManager.syncNow() }
            },
        ),
    )

    init {
        if (preferencesStore.hasPendingSettingsWrite) {
            val initial = _uiState.value
            viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
                preferencesStore.withSettingsLock {
                    _uiState.update {
                        it.refreshStoredSettings(
                            preferencesStore,
                            latestPersistSequenceByKey.keys,
                            initial,
                        )
                    }
                    torrServeController.refreshSavedServer()
                }
            }
        }
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            preferencesStore.matrixAddressLearned.collect {
                val editing = uiState.value.hasUnsavedTorrServeChanges
                torrServeController.refreshSavedServer()
                if (!editing) onTorrServeBaseUrlChanged(uiState.value.savedServerAddress)
            }
        }
        viewModelScope.launch {
            themeController.theme.collect { theme -> _uiState.update { it.copy(appTheme = theme) } }
        }
    }

    private fun persist(
        key: Any,
        write: suspend () -> Result<Unit>,
        apply: () -> Unit,
        revert: () -> Unit = {},
        afterWrite: suspend () -> Unit = {},
    ) {
        val sequence = ++persistSequence
        latestPersistSequenceByKey[key] = sequence
        apply()
        // Встаём в очередь до переключения на IO. При закрытии завершаем только запись.
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val result = withContext(NonCancellable) {
                preferencesStore.withSettingsLock { withContext(ioDispatcher) { write() } }
            }
            if (latestPersistSequenceByKey[key] != sequence) return@launch
            latestPersistSequenceByKey.remove(key)
            if (result.isSuccess) {
                _uiState.update { it.copy(settingsSaveErrorText = null) }
                afterWrite()
            } else {
                revert()
                _uiState.update {
                    it.copy(settingsSaveErrorText = strings[R.string.settings_save_failed])
                }
            }
        }
    }

    fun onScreenShown() {
        if (SettingsPersistKey.FAVORITE_SERIES !in latestPersistSequenceByKey) {
            val showFavoriteSeries = preferencesStore.readHomeFavoriteSeriesEnabled()
            _uiState.update { it.copy(showFavoriteSeries = showFavoriteSeries) }
        }
        val settings = _uiState.value
        val hasCustomTorrServeSettings = settings.torrServeBaseUrl != DEFAULT_TORRSERVE_BASE_URL ||
            settings.torrServeLogin.isNotEmpty() ||
            settings.torrServePassword.isNotEmpty()
        checkTorrServeClient()
        if (hasCustomTorrServeSettings &&
            settings.torrServeStatusText == null
        ) {
            onCheckTorrServeClick()
        }
        if (_uiState.value.updateMode == UpdateCheckMode.QUIET_CHECK) {
            updateController.refreshUpdateInfo()
        }
    }

    private fun checkTorrServeClient() {
        if (torrServeClientCheckJob?.isActive == true) return
        torrServeClientCheckJob = viewModelScope.launch {
            val clients = withContext(ioDispatcher) { torrServeEndpointChecker.installedClients() }
            _uiState.update {
                it.copy(
                    isTorrServeClientAvailable = clients.isNotEmpty(),
                    installedClients = clients,
                )
            }
        }
    }

    fun onSectionSelected(section: SettingsSection) {
        if (section != _uiState.value.phoneAddressSection &&
            _uiState.value.phoneAddressInput != PhoneAddressInput.Idle
        ) {
            stopPhoneAddressInput()
        }
        _uiState.update { it.copy(currentSection = section) }
    }

    fun onDeepLinkSection(sectionName: String) {
        val section = SettingsSection.fromName(sectionName) ?: return
        onSectionSelected(section)
    }

    fun onPlaybackQualitySelected(quality: PlaybackQualityPreference) {
        persist(
            key = SettingsPersistKey.PLAYBACK_QUALITY,
            write = { preferencesStore.writeDefaultQuality(quality) },
            apply = { _uiState.update { it.copy(playbackQuality = quality) } },
            revert = {
                _uiState.update {
                    it.copy(playbackQuality = preferencesStore.readDefaultQuality())
                }
            },
        )
    }

    fun onUpdateModeSelected(mode: UpdateCheckMode) {
        if (mode == _uiState.value.updateMode) return
        persist(
            key = SettingsPersistKey.UPDATE_MODE,
            write = { preferencesStore.writeUpdateCheckMode(mode) },
            apply = { _uiState.update { it.copy(updateMode = mode) } },
            revert = {
                _uiState.update { it.copy(updateMode = preferencesStore.readUpdateCheckMode()) }
            },
            afterWrite = {
                appUpdateBackgroundScheduler.syncForCurrentMode()
                if (mode == UpdateCheckMode.QUIET_CHECK) updateController.refreshUpdateInfo()
            },
        )
    }

    fun onThemeSelected(theme: AppTheme) {
        themeController.selectTheme(theme)
    }

    fun onChannelModeSelected(mode: AndroidTvChannelMode) {
        if (mode == _uiState.value.channelMode) return
        persist(
            key = SettingsPersistKey.CHANNEL_MODE,
            write = { preferencesStore.writeAndroidTvChannelMode(mode) },
            apply = { _uiState.update { it.copy(channelMode = mode) } },
            revert = {
                _uiState.update {
                    it.copy(channelMode = preferencesStore.readAndroidTvChannelMode())
                }
            },
            afterWrite = {
                homeChannelBackgroundScheduler.syncForCurrentMode()
                withContext(ioDispatcher) { homeChannelSyncManager.syncNow() }
            },
        )
    }

    fun onFavoriteSeriesSelected(showSeries: Boolean) {
        persist(
            key = SettingsPersistKey.FAVORITE_SERIES,
            write = { preferencesStore.writeHomeFavoriteSeriesEnabled(showSeries) },
            apply = { _uiState.update { it.copy(showFavoriteSeries = showSeries) } },
            revert = {
                _uiState.update {
                    it.copy(showFavoriteSeries = preferencesStore.readHomeFavoriteSeriesEnabled())
                }
            },
        )
    }

    fun onHomeFavoritesRailVisibilitySelected(enabled: Boolean) {
        if (enabled == _uiState.value.isHomeFavoritesRailEnabled) return
        persist(
            key = SettingsPersistKey.HOME_FAVORITES_RAIL,
            write = { preferencesStore.writeHomeFavoritesRailEnabled(enabled) },
            apply = {
                _railVisibilityEvents.tryEmit(enabled)
                _homeModeVisibilityEvents.tryEmit(HomeFeedMode.Favorites to enabled)
                _uiState.update { it.copy(isHomeFavoritesRailEnabled = enabled) }
            },
            revert = {
                val stored = preferencesStore.readHomeFavoritesRailEnabled()
                _railVisibilityEvents.tryEmit(stored)
                _homeModeVisibilityEvents.tryEmit(HomeFeedMode.Favorites to stored)
                _uiState.update { it.copy(isHomeFavoritesRailEnabled = stored) }
            },
        )
    }

    fun onHomeMoviesVisibilitySelected(enabled: Boolean) {
        if (enabled == _uiState.value.isHomeMoviesEnabled) return
        persist(
            key = SettingsPersistKey.HOME_MOVIES,
            write = { preferencesStore.writeHomeMoviesEnabled(enabled) },
            apply = {
                _homeModeVisibilityEvents.tryEmit(HomeFeedMode.Movies to enabled)
                _uiState.update { it.copy(isHomeMoviesEnabled = enabled) }
            },
            revert = {
                val stored = preferencesStore.readHomeMoviesEnabled()
                _homeModeVisibilityEvents.tryEmit(HomeFeedMode.Movies to stored)
                _uiState.update { it.copy(isHomeMoviesEnabled = stored) }
            },
        )
    }

    fun onHomeSeriesVisibilitySelected(enabled: Boolean) {
        if (enabled == _uiState.value.isHomeSeriesEnabled) return
        persist(
            key = SettingsPersistKey.HOME_SERIES,
            write = { preferencesStore.writeHomeSeriesEnabled(enabled) },
            apply = {
                _homeModeVisibilityEvents.tryEmit(HomeFeedMode.Series to enabled)
                _uiState.update { it.copy(isHomeSeriesEnabled = enabled) }
            },
            revert = {
                val stored = preferencesStore.readHomeSeriesEnabled()
                _homeModeVisibilityEvents.tryEmit(HomeFeedMode.Series to stored)
                _uiState.update { it.copy(isHomeSeriesEnabled = stored) }
            },
        )
    }

    fun onHomeScheduleVisibilitySelected(enabled: Boolean) {
        if (enabled == _uiState.value.isHomeScheduleEnabled) return
        persist(
            key = SettingsPersistKey.HOME_SCHEDULE,
            write = { preferencesStore.writeHomeScheduleEnabled(enabled) },
            apply = {
                _uiState.update { it.copy(isHomeScheduleEnabled = enabled) }
            },
            revert = {
                val stored = preferencesStore.readHomeScheduleEnabled()
                _uiState.update { it.copy(isHomeScheduleEnabled = stored) }
            },
        )
    }

    fun onHomeHistoryVisibilitySelected(enabled: Boolean) {
        if (enabled == _uiState.value.isHomeHistoryEnabled) return
        persist(
            key = SettingsPersistKey.HOME_HISTORY,
            write = { preferencesStore.writeHomeHistoryEnabled(enabled) },
            apply = {
                _uiState.update { it.copy(isHomeHistoryEnabled = enabled) }
            },
            revert = {
                val stored = preferencesStore.readHomeHistoryEnabled()
                _uiState.update { it.copy(isHomeHistoryEnabled = stored) }
            },
        )
    }

    fun onHomeFiltersVisibilitySelected(enabled: Boolean) {
        if (enabled == _uiState.value.isHomeFiltersEnabled) return
        persist(
            key = SettingsPersistKey.HOME_FILTERS,
            write = { preferencesStore.writeHomeFiltersEnabled(enabled) },
            apply = {
                _uiState.update { it.copy(isHomeFiltersEnabled = enabled) }
            },
            revert = {
                val stored = preferencesStore.readHomeFiltersEnabled()
                _uiState.update { it.copy(isHomeFiltersEnabled = stored) }
            },
        )
    }

    fun onHomeMenuLabelsVisibilitySelected(enabled: Boolean) {
        if (enabled == _uiState.value.isHomeMenuLabelsEnabled) return
        persist(
            key = SettingsPersistKey.HOME_MENU_LABELS,
            write = { preferencesStore.writeHomeMenuLabelsEnabled(enabled) },
            apply = {
                _homeMenuLabelsVisibilityEvents.tryEmit(enabled)
                _uiState.update { it.copy(isHomeMenuLabelsEnabled = enabled) }
            },
            revert = {
                val stored = preferencesStore.readHomeMenuLabelsEnabled()
                _homeMenuLabelsVisibilityEvents.tryEmit(stored)
                _uiState.update { it.copy(isHomeMenuLabelsEnabled = stored) }
            },
        )
    }

    fun onToggleHomeMenuAutoHide() {
        val enabled = !_uiState.value.isHomeMenuAutoHideEnabled
        persist(
            key = SettingsPersistKey.HOME_MENU_AUTO_HIDE,
            write = { preferencesStore.writeHomeMenuAutoHideEnabled(enabled) },
            apply = { _uiState.update { it.copy(isHomeMenuAutoHideEnabled = enabled) } },
            revert = {
                val stored = preferencesStore.readHomeMenuAutoHideEnabled()
                _uiState.update { it.copy(isHomeMenuAutoHideEnabled = stored) }
            },
        )
    }

    fun onToggleAutoNext() {
        val enabled = !_uiState.value.autoNext
        persist(
            key = SettingsPersistKey.AUTO_NEXT,
            write = { preferencesStore.writeAutoNext(enabled) },
            apply = { _uiState.update { it.copy(autoNext = enabled) } },
            revert = {
                _uiState.update { it.copy(autoNext = preferencesStore.readAutoNext()) }
            },
        )
    }

    fun onToggleSyncPosition() {
        preferencesStore.syncPosition = !preferencesStore.syncPosition
        _uiState.update { it.copy(syncPosition = preferencesStore.syncPosition) }
    }

    fun onToggleRememberPosition() {
        val enabled = !_uiState.value.rememberPosition
        persist(
            key = SettingsPersistKey.REMEMBER_POSITION,
            write = { preferencesStore.writeRememberPosition(enabled) },
            apply = { _uiState.update { it.copy(rememberPosition = enabled) } },
            revert = {
                _uiState.update {
                    it.copy(rememberPosition = preferencesStore.readRememberPosition())
                }
            },
        )
    }

    fun onToggleSaveTorrents() {
        val enabled = !_uiState.value.saveTorrents
        persist(
            key = SettingsPersistKey.SAVE_TORRENTS,
            write = { preferencesStore.writeSaveTorrents(enabled) },
            apply = { _uiState.update { it.copy(saveTorrents = enabled) } },
            revert = {
                _uiState.update { it.copy(saveTorrents = preferencesStore.readSaveTorrents()) }
            },
        )
    }

    fun onWatchedMarkingModeSelected(mode: WatchedMarkingMode) {
        if (mode == _uiState.value.watchedMarkingMode) return
        persist(
            key = SettingsPersistKey.WATCHED_MARKING_MODE,
            write = { preferencesStore.writeWatchedMarkingMode(mode) },
            apply = { _uiState.update { it.copy(watchedMarkingMode = mode) } },
            revert = {
                _uiState.update {
                    it.copy(watchedMarkingMode = preferencesStore.readWatchedMarkingMode())
                }
            },
        )
    }

    fun startPhoneAddressInput() = startPhoneAddressInput(
        SettingsSection.TORRSERVE,
        PhoneAddressServer.Form.TORRSERVE,
        ::normalizeTorrServeBaseUrl,
        ::onTorrServeBaseUrlChanged,
    )

    fun startPhoneMirrorAddressInput() = startPhoneAddressInput(
        SettingsSection.SOURCE,
        PhoneAddressServer.Form.MIRROR,
        ::normalizeLostFilmHost,
        ::onLostFilmHostChanged,
    )

    private fun startPhoneAddressInput(
        section: SettingsSection,
        form: PhoneAddressServer.Form,
        normalize: (String) -> String?,
        onReceived: (String) -> Unit,
    ) {
        phoneAddressJob?.cancel()
        _uiState.update {
            it.copy(phoneAddressInput = PhoneAddressInput.Starting, phoneAddressSection = section)
        }
        phoneAddressJob = viewModelScope.launch {
            val result = try {
                val address = withContext(ioDispatcher) {
                    withTimeoutOrNull(PHONE_ADDRESS_TIMEOUT) {
                        phoneAddressServer.receive(normalize, form) { url ->
                            withContext(Dispatchers.Main.immediate) {
                                _uiState.update {
                                    it.copy(phoneAddressInput = PhoneAddressInput.Waiting(url))
                                }
                            }
                        }
                    }
                }
                currentCoroutineContext().ensureActive()
                if (address == null) {
                    PhoneAddressInput.Error(strings[R.string.phone_qr_expired])
                } else {
                    onReceived(address)
                    PhoneAddressInput.Received
                }
            } catch (_: IOException) {
                currentCoroutineContext().ensureActive()
                PhoneAddressInput.Error(
                    strings[R.string.phone_form_failed],
                )
            }
            _uiState.update { it.copy(phoneAddressInput = result) }
        }
    }

    fun stopPhoneAddressInput() {
        phoneAddressJob?.cancel()
        phoneAddressJob = null
        _uiState.update { it.copy(phoneAddressInput = PhoneAddressInput.Idle) }
    }

    fun sendDiagnostics() {
        if (_uiState.value.diagnosticsState == DiagnosticsState.COLLECTING) return
        _uiState.update { it.copy(diagnosticsState = DiagnosticsState.COLLECTING) }
        viewModelScope.launch {
            val report = try {
                withContext(ioDispatcher) {
                    DiagnosticsReport.build(
                        DiagnosticsReport.Input(
                            appVersionName = BuildConfig.VERSION_NAME,
                            appVersionCode = BuildConfig.VERSION_CODE,
                            lostFilmMirror = lostFilmMirror.get(),
                            torrServeBaseUrl = preferencesStore.readTorrServeBaseUrl(),
                            androidRelease = android.os.Build.VERSION.RELEASE.orEmpty(),
                            androidSdkInt = android.os.Build.VERSION.SDK_INT,
                            deviceManufacturer = android.os.Build.MANUFACTURER.orEmpty(),
                            deviceModel = android.os.Build.MODEL.orEmpty(),
                            crashLines = LastCrash.previous(),
                            torrServeLines = TorrServeTrace.report(),
                            logLines = LogcatDiagnosticsLogSource.readLastLines(
                                DiagnosticsReport.MAX_LOG_LINES,
                            ),
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: RuntimeException) {
                Log.w(TAG, "Could not build diagnostics report", failure)
                null
            }
            if (report == null) {
                _uiState.update { it.copy(diagnosticsState = DiagnosticsState.FAILED) }
            } else {
                _uiState.update { it.copy(diagnosticsState = DiagnosticsState.READY) }
                _diagnosticsReports.tryEmit(report)
            }
        }
    }

    fun clearCache() {
        if (_uiState.value.cacheClearState == CacheClearState.CLEARING) return
        _uiState.update { it.copy(cacheClearState = CacheClearState.CLEARING) }
        viewModelScope.launch {
            val result = try {
                withContext(ioDispatcher) { cacheCleaner.clear() }
                CacheClearState.CLEARED
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                CacheClearState.FAILED
            } catch (_: RuntimeException) {
                CacheClearState.FAILED
            }
            _uiState.update { it.copy(cacheClearState = result) }
        }
    }

    fun onTorrServeBaseUrlChanged(value: String) =
        torrServeController.onTorrServeBaseUrlChanged(value)

    fun onTorrServeLoginChanged(value: String) = torrServeController.onTorrServeLoginChanged(value)

    fun onTorrServePasswordChanged(value: String) =
        torrServeController.onTorrServePasswordChanged(value)

    fun cancelServerEdits() = torrServeController.cancelServerEdits()

    fun onSaveTorrServeBaseUrlClick() = torrServeController.onSaveTorrServeBaseUrlClick()

    fun onResetTorrServeBaseUrlClick() = torrServeController.onResetTorrServeBaseUrlClick()

    fun onLostFilmHostChanged(value: String) = torrServeController.onLostFilmHostChanged(value)

    fun onSelectLostFilmMirror(url: String) = torrServeController.onSelectLostFilmMirror(url)

    fun onToggleLostFilmAutomaticMirror() = torrServeController.onToggleLostFilmAutomaticMirror()

    fun onCheckLostFilmHostClick() = torrServeController.onCheckLostFilmHostClick()

    fun onSaveLostFilmHostClick() = torrServeController.onSaveLostFilmHostClick()

    fun onResetLostFilmHostClick() = torrServeController.onResetLostFilmHostClick()

    suspend fun findTorrServe() = torrServeEndpointChecker.findServers()

    fun onSelectTorrServe(value: String) = torrServeController.onSelectTorrServe(value)

    suspend fun measureSpeed() = uiState.value.run {
        torrServeEndpointChecker.speed(torrServeBaseUrl, torrServeLogin, torrServePassword)
    }

    fun onCheckTorrServeClick() = torrServeController.onCheckTorrServeClick()

    fun onCheckForUpdatesClick() = updateController.onCheckForUpdatesClick()

    fun onInstallUpdateFailed() = updateController.onInstallUpdateFailed()

    fun onInstallDownloadProgress(isDownloading: Boolean) =
        updateController.onInstallDownloadProgress(isDownloading)

    fun installUpdate() = updateController.installUpdate()
}

private enum class SettingsPersistKey {
    PLAYBACK_QUALITY,
    UPDATE_MODE,
    CHANNEL_MODE,
    FAVORITE_SERIES,
    HOME_FAVORITES_RAIL,
    HOME_MOVIES,
    HOME_SERIES,
    HOME_SCHEDULE,
    HOME_HISTORY,
    HOME_FILTERS,
    HOME_MENU_LABELS,
    HOME_MENU_AUTO_HIDE,
    AUTO_NEXT,
    REMEMBER_POSITION,
    SAVE_TORRENTS,
    WATCHED_MARKING_MODE,
}

private const val TAG = "SettingsViewModel"
private val PHONE_ADDRESS_TIMEOUT = 5.minutes

private fun SettingsUiState.refreshStoredSettings(
    preferencesStore: PlaybackPreferencesStore,
    pending: Set<Any>,
    initial: SettingsUiState = this,
): SettingsUiState = refreshServerSettings(initial, preferencesStore).copy(
    playbackQuality = pending.stored(SettingsPersistKey.PLAYBACK_QUALITY, playbackQuality) {
        preferencesStore.readDefaultQuality()
    },
    updateMode = pending.stored(SettingsPersistKey.UPDATE_MODE, updateMode) {
        preferencesStore.readUpdateCheckMode()
    },
    channelMode = pending.stored(SettingsPersistKey.CHANNEL_MODE, channelMode) {
        preferencesStore.readAndroidTvChannelMode()
    },
).refreshHomeSettings(preferencesStore, pending).copy(
    autoNext = pending.stored(SettingsPersistKey.AUTO_NEXT, autoNext) {
        preferencesStore.readAutoNext()
    },
    syncPosition = preferencesStore.syncPosition,
    rememberPosition = pending.stored(SettingsPersistKey.REMEMBER_POSITION, rememberPosition) {
        preferencesStore.readRememberPosition()
    },
    saveTorrents = pending.stored(SettingsPersistKey.SAVE_TORRENTS, saveTorrents) {
        preferencesStore.readSaveTorrents()
    },
    watchedMarkingMode = pending.stored(
        SettingsPersistKey.WATCHED_MARKING_MODE,
        watchedMarkingMode,
    ) {
        preferencesStore.readWatchedMarkingMode()
    },
)

private fun SettingsUiState.refreshServerSettings(
    initial: SettingsUiState,
    preferencesStore: PlaybackPreferencesStore,
): SettingsUiState {
    val editingServer = torrServeBaseUrl != initial.torrServeBaseUrl ||
        torrServeLogin != initial.torrServeLogin ||
        torrServePassword != initial.torrServePassword
    val editingMirrorMode = isLostFilmAutomaticMirror != initial.isLostFilmAutomaticMirror
    val host = preferencesStore.readLostFilmBaseUrl()
    return copy(
        savedServerAddress = preferencesStore.readTorrServeBaseUrl(),
        appliedLostFilmHost = host,
        lostFilmHost = if (lostFilmHost == initial.lostFilmHost) host else lostFilmHost,
        torrServeBaseUrl = if (editingServer) {
            torrServeBaseUrl
        } else {
            preferencesStore.readTorrServeBaseUrl()
        },
        torrServeLogin = if (editingServer) {
            torrServeLogin
        } else {
            preferencesStore.readTorrServeLogin()
        },
        torrServePassword = if (editingServer) {
            torrServePassword
        } else {
            preferencesStore.readTorrServePassword()
        },
        isLostFilmAutomaticMirror = if (editingMirrorMode) {
            isLostFilmAutomaticMirror
        } else {
            preferencesStore.readLostFilmAutomaticMirror()
        },
    )
}

private fun SettingsUiState.refreshHomeSettings(
    preferencesStore: PlaybackPreferencesStore,
    pending: Set<Any>,
): SettingsUiState = copy(
    isHomeFavoritesRailEnabled = pending.stored(
        SettingsPersistKey.HOME_FAVORITES_RAIL,
        isHomeFavoritesRailEnabled,
    ) {
        preferencesStore.readHomeFavoritesRailEnabled()
    },
    showFavoriteSeries = pending.stored(
        SettingsPersistKey.FAVORITE_SERIES,
        showFavoriteSeries,
    ) {
        preferencesStore.readHomeFavoriteSeriesEnabled()
    },
    isHomeMoviesEnabled = pending.stored(SettingsPersistKey.HOME_MOVIES, isHomeMoviesEnabled) {
        preferencesStore.readHomeMoviesEnabled()
    },
    isHomeSeriesEnabled = pending.stored(SettingsPersistKey.HOME_SERIES, isHomeSeriesEnabled) {
        preferencesStore.readHomeSeriesEnabled()
    },
    isHomeScheduleEnabled = pending.stored(
        SettingsPersistKey.HOME_SCHEDULE,
        isHomeScheduleEnabled,
    ) {
        preferencesStore.readHomeScheduleEnabled()
    },
    isHomeHistoryEnabled = pending.stored(
        SettingsPersistKey.HOME_HISTORY,
        isHomeHistoryEnabled,
    ) {
        preferencesStore.readHomeHistoryEnabled()
    },
    isHomeFiltersEnabled = pending.stored(
        SettingsPersistKey.HOME_FILTERS,
        isHomeFiltersEnabled,
    ) {
        preferencesStore.readHomeFiltersEnabled()
    },
    isHomeMenuLabelsEnabled = pending.stored(
        SettingsPersistKey.HOME_MENU_LABELS,
        isHomeMenuLabelsEnabled,
    ) {
        preferencesStore.readHomeMenuLabelsEnabled()
    },
    isHomeMenuAutoHideEnabled = pending.stored(
        SettingsPersistKey.HOME_MENU_AUTO_HIDE,
        isHomeMenuAutoHideEnabled,
    ) {
        preferencesStore.readHomeMenuAutoHideEnabled()
    },
)

private fun <T> Set<Any>.stored(key: SettingsPersistKey, current: T, read: () -> T): T =
    if (key in this) current else read()
