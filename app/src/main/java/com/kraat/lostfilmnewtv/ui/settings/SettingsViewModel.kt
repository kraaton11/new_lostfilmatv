package com.kraat.lostfilmnewtv.ui.settings

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kraat.lostfilmnewtv.BuildConfig
import com.kraat.lostfilmnewtv.data.network.LostFilmMirrorChecker
import com.kraat.lostfilmnewtv.data.parser.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.repository.AppCacheCleaner
import com.kraat.lostfilmnewtv.data.settings.PhoneAddressServer
import com.kraat.lostfilmnewtv.di.IoDispatcher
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
import com.kraat.lostfilmnewtv.updates.AppUpdateRefreshResult
import com.kraat.lostfilmnewtv.updates.ReleaseApkLauncher
import com.kraat.lostfilmnewtv.updates.SavedAppUpdate
import com.kraat.lostfilmnewtv.updates.UpdateCheckMode
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@HiltViewModel
class SettingsViewModel @Inject constructor(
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

    private val savedUpdateState: StateFlow<SavedAppUpdate?> = appUpdateCoordinator.savedUpdateState

    private var activeRefreshJob: Job? = null
    private var installJob: Job? = null
    private var torrServeClientCheckJob: Job? = null
    private var torrServeCheckJob: Job? = null
    private var phoneAddressJob: Job? = null
    private var lostFilmCheckJob: Job? = null
    private var refreshRequestToken: Long = 0
    private var lastCheckElapsedMs: Long? = null

    private val initialSavedUpdate = savedUpdateState.value

    private val initialLostFilmHost = preferencesStore.readLostFilmBaseUrl()

    private val _uiState = MutableStateFlow(
        SettingsUiState(
            playbackQuality = preferencesStore.readDefaultQuality(),
            updateMode = preferencesStore.readUpdateCheckMode(),
            channelMode = preferencesStore.readAndroidTvChannelMode(),
            appTheme = themeController.theme.value,
            isHomeFavoritesRailEnabled = preferencesStore.readHomeFavoritesRailEnabled(),
            showFavoriteSeries = preferencesStore.readHomeFavoriteSeriesEnabled(),
            isHomeMoviesEnabled = preferencesStore.readHomeMoviesEnabled(),
            isHomeSeriesEnabled = preferencesStore.readHomeSeriesEnabled(),
            isHomeMenuLabelsEnabled = preferencesStore.readHomeMenuLabelsEnabled(),
            watchedMarkingMode = preferencesStore.readWatchedMarkingMode(),
            torrServeBaseUrl = preferencesStore.readTorrServeBaseUrl(),
            torrServeLogin = preferencesStore.readTorrServeLogin(),
            torrServePassword = preferencesStore.readTorrServePassword(),
            lostFilmHost = initialLostFilmHost,
            appliedLostFilmHost = initialLostFilmHost,
            isLostFilmAutomaticMirror = preferencesStore.readLostFilmAutomaticMirror(),
            installedVersionText = BuildConfig.VERSION_NAME,
            savedAppUpdate = initialSavedUpdate,
            installUrl = initialSavedUpdate?.apkUrl,
        ),
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val _railVisibilityEvents = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
    val railVisibilityEvents: SharedFlow<Boolean> = _railVisibilityEvents.asSharedFlow()
    private val _homeModeVisibilityEvents =
        MutableSharedFlow<Pair<HomeFeedMode, Boolean>>(extraBufferCapacity = 4)
    val homeModeVisibilityEvents: SharedFlow<Pair<HomeFeedMode, Boolean>> = _homeModeVisibilityEvents.asSharedFlow()
    private val _homeMenuLabelsVisibilityEvents =
        MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
    val homeMenuLabelsVisibilityEvents: SharedFlow<Boolean> = _homeMenuLabelsVisibilityEvents.asSharedFlow()

    init {
        viewModelScope.launch {
            themeController.theme.collect { theme -> _uiState.update { it.copy(appTheme = theme) } }
        }
        viewModelScope.launch(ioDispatcher) {
            savedUpdateState.drop(1).collectLatest { savedUpdate ->
                _uiState.update {
                    it.copy(
                        savedAppUpdate = savedUpdate,
                        installUrl = savedUpdate?.apkUrl,
                    )
                }
            }
        }
    }

    private fun persist(
        write: suspend () -> Result<Unit>,
        apply: () -> Unit,
        revert: () -> Unit = {},
        afterWrite: suspend () -> Unit = {},
    ) {
        apply()
        viewModelScope.launch(ioDispatcher) {
            val result = write()
            if (result.isSuccess) {
                _uiState.update { it.copy(settingsSaveErrorText = null) }
                afterWrite()
            } else {
                revert()
                _uiState.update { it.copy(settingsSaveErrorText = SETTINGS_SAVE_ERROR) }
            }
        }
    }

    fun onScreenShown() {
        viewModelScope.launch(ioDispatcher) {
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
        if (_uiState.value.updateMode == UpdateCheckMode.QUIET_CHECK) refreshUpdateInfo()
    }

    private fun checkTorrServeClient() {
        if (torrServeClientCheckJob?.isActive == true) return
        torrServeClientCheckJob = viewModelScope.launch {
            val available =
                withContext(ioDispatcher) { torrServeEndpointChecker.isClientAvailable() }
            _uiState.update { it.copy(isTorrServeClientAvailable = available) }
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
        val previousQuality = _uiState.value.playbackQuality
        persist(
            write = { preferencesStore.writeDefaultQuality(quality) },
            apply = { _uiState.update { it.copy(playbackQuality = quality) } },
            revert = { _uiState.update { it.copy(playbackQuality = previousQuality) } },
        )
    }

    fun onUpdateModeSelected(mode: UpdateCheckMode) {
        if (mode == _uiState.value.updateMode) return
        val previousUpdateMode = _uiState.value.updateMode
        persist(
            write = { preferencesStore.writeUpdateCheckMode(mode) },
            apply = { _uiState.update { it.copy(updateMode = mode) } },
            revert = { _uiState.update { it.copy(updateMode = previousUpdateMode) } },
            afterWrite = {
                appUpdateBackgroundScheduler.syncForCurrentMode()
                if (mode == UpdateCheckMode.QUIET_CHECK) refreshUpdateInfo()
            },
        )
    }

    fun onThemeSelected(theme: AppTheme) {
        themeController.selectTheme(theme)
    }

    fun onChannelModeSelected(mode: AndroidTvChannelMode) {
        if (mode == _uiState.value.channelMode) return
        val previousChannelMode = _uiState.value.channelMode
        persist(
            write = { preferencesStore.writeAndroidTvChannelMode(mode) },
            apply = { _uiState.update { it.copy(channelMode = mode) } },
            revert = { _uiState.update { it.copy(channelMode = previousChannelMode) } },
            afterWrite = {
                homeChannelBackgroundScheduler.syncForCurrentMode()
                homeChannelSyncManager.syncNow()
            },
        )
    }

    fun onFavoriteSeriesSelected(showSeries: Boolean) {
        val previousShowFavoriteSeries = _uiState.value.showFavoriteSeries
        persist(
            write = { preferencesStore.writeHomeFavoriteSeriesEnabled(showSeries) },
            apply = { _uiState.update { it.copy(showFavoriteSeries = showSeries) } },
            revert = {
                _uiState.update { it.copy(showFavoriteSeries = previousShowFavoriteSeries) }
            },
        )
    }

    fun onHomeFavoritesRailVisibilitySelected(enabled: Boolean) {
        if (enabled == _uiState.value.isHomeFavoritesRailEnabled) return
        val previous = _uiState.value.isHomeFavoritesRailEnabled
        persist(
            write = { preferencesStore.writeHomeFavoritesRailEnabled(enabled) },
            apply = {
                _railVisibilityEvents.tryEmit(enabled)
                _homeModeVisibilityEvents.tryEmit(HomeFeedMode.Favorites to enabled)
                _uiState.update { it.copy(isHomeFavoritesRailEnabled = enabled) }
            },
            revert = {
                _railVisibilityEvents.tryEmit(previous)
                _homeModeVisibilityEvents.tryEmit(HomeFeedMode.Favorites to previous)
                _uiState.update { it.copy(isHomeFavoritesRailEnabled = previous) }
            },
        )
    }

    fun onHomeMoviesVisibilitySelected(enabled: Boolean) {
        if (enabled == _uiState.value.isHomeMoviesEnabled) return
        val previous = _uiState.value.isHomeMoviesEnabled
        persist(
            write = { preferencesStore.writeHomeMoviesEnabled(enabled) },
            apply = {
                _homeModeVisibilityEvents.tryEmit(HomeFeedMode.Movies to enabled)
                _uiState.update { it.copy(isHomeMoviesEnabled = enabled) }
            },
            revert = {
                _homeModeVisibilityEvents.tryEmit(HomeFeedMode.Movies to previous)
                _uiState.update { it.copy(isHomeMoviesEnabled = previous) }
            },
        )
    }

    fun onHomeSeriesVisibilitySelected(enabled: Boolean) {
        if (enabled == _uiState.value.isHomeSeriesEnabled) return
        val previous = _uiState.value.isHomeSeriesEnabled
        persist(
            write = { preferencesStore.writeHomeSeriesEnabled(enabled) },
            apply = {
                _homeModeVisibilityEvents.tryEmit(HomeFeedMode.Series to enabled)
                _uiState.update { it.copy(isHomeSeriesEnabled = enabled) }
            },
            revert = {
                _homeModeVisibilityEvents.tryEmit(HomeFeedMode.Series to previous)
                _uiState.update { it.copy(isHomeSeriesEnabled = previous) }
            },
        )
    }

    fun onHomeMenuLabelsVisibilitySelected(enabled: Boolean) {
        if (enabled == _uiState.value.isHomeMenuLabelsEnabled) return
        val previous = _uiState.value.isHomeMenuLabelsEnabled
        persist(
            write = { preferencesStore.writeHomeMenuLabelsEnabled(enabled) },
            apply = {
                _homeMenuLabelsVisibilityEvents.tryEmit(enabled)
                _uiState.update { it.copy(isHomeMenuLabelsEnabled = enabled) }
            },
            revert = {
                _homeMenuLabelsVisibilityEvents.tryEmit(previous)
                _uiState.update { it.copy(isHomeMenuLabelsEnabled = previous) }
            },
        )
    }

    fun onWatchedMarkingModeSelected(mode: WatchedMarkingMode) {
        if (mode == _uiState.value.watchedMarkingMode) return
        val previous = _uiState.value.watchedMarkingMode
        persist(
            write = { preferencesStore.writeWatchedMarkingMode(mode) },
            apply = { _uiState.update { it.copy(watchedMarkingMode = mode) } },
            revert = { _uiState.update { it.copy(watchedMarkingMode = previous) } },
        )
    }

    fun startPhoneAddressInput() = startPhoneAddressInput(
        SettingsSection.PLAYBACK,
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
                    withTimeoutOrNull(5 * 60 * 1000L) {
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
                    PhoneAddressInput.Error("Срок действия QR-кода истёк.")
                } else {
                    onReceived(address)
                    PhoneAddressInput.Received
                }
            } catch (_: IOException) {
                currentCoroutineContext().ensureActive()
                PhoneAddressInput.Error(
                    "Не удалось открыть форму. Проверьте подключение ТВ к локальной сети.",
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

    fun onTorrServeBaseUrlChanged(value: String) = editTorrServe {
        it.copy(torrServeBaseUrl = value)
    }

    fun onTorrServeLoginChanged(value: String) = editTorrServe { it.copy(torrServeLogin = value) }

    fun onTorrServePasswordChanged(value: String) = editTorrServe {
        it.copy(torrServePassword = value)
    }

    private var torrServeEditJob: Job? = null

    private fun editTorrServe(transform: (SettingsUiState) -> SettingsUiState) {
        torrServeCheckJob?.cancel()
        torrServeEditJob?.cancel()
        // Изменение драфта применяем синхронно: иначе быстрые правки терялись бы
        // при отмене предыдущей корутины пересчёта hasUnsavedTorrServeChanges.
        _uiState.update {
            transform(it).copy(
                torrServeStatusText = null,
                isCheckingTorrServe = false,
                isTorrServeConnected = false,
            )
        }
        torrServeEditJob = viewModelScope.launch(ioDispatcher) {
            val savedAddress = preferencesStore.readTorrServeBaseUrl()
            val savedLogin = preferencesStore.readTorrServeLogin()
            val savedPassword = preferencesStore.readTorrServePassword()
            _uiState.update {
                val equivalentAddress = it.torrServeBaseUrl == savedAddress ||
                    normalizeTorrServeBaseUrl(it.torrServeBaseUrl)?.let { normalized ->
                        normalized == normalizeTorrServeBaseUrl(savedAddress)
                    } == true
                it.copy(
                    hasUnsavedTorrServeChanges = !equivalentAddress ||
                        it.torrServeLogin != savedLogin ||
                        it.torrServePassword != savedPassword,
                )
            }
        }
    }

    fun onSaveTorrServeBaseUrlClick() {
        val settings = _uiState.value
        val normalized = normalizeTorrServeBaseUrl(settings.torrServeBaseUrl)
        if (normalized == null) {
            _uiState.update { it.copy(torrServeStatusText = "Неверный адрес TorrServe") }
            return
        }
        viewModelScope.launch(ioDispatcher) {
            val saved = preferencesStore.writeTorrServeBaseUrl(
                normalized,
                settings.torrServeLogin,
                settings.torrServePassword,
            )
            if (!saved) {
                _uiState.update {
                    it.copy(torrServeStatusText = "Не удалось сохранить настройки TorrServe")
                }
                return@launch
            }
            _uiState.update { it.copy(settingsSaveErrorText = null) }
            editTorrServe { it.copy(torrServeBaseUrl = normalized) }
            onCheckTorrServeClick()
        }
    }

    fun onResetTorrServeBaseUrlClick() {
        persist(
            write = { preferencesStore.resetTorrServeBaseUrl() },
            apply = {
                checkTorrServeClient()
                viewModelScope.launch(ioDispatcher) {
                    val restored = preferencesStore.readTorrServeBaseUrl()
                    editTorrServe {
                        it.copy(
                            torrServeBaseUrl = restored,
                            torrServeLogin = "",
                            torrServePassword = "",
                        )
                    }
                }
            },
        )
    }

    fun onLostFilmHostChanged(value: String) {
        lostFilmCheckJob?.cancel()
        _uiState.update {
            it.copy(
                lostFilmHost = value,
                lostFilmHostStatusText = null,
                isCheckingLostFilmHost = false,
            )
        }
    }

    fun onSelectLostFilmMirror(url: String) {
        onLostFilmHostChanged(url)
        onSaveLostFilmHostClick()
    }

    fun onToggleLostFilmAutomaticMirror() {
        val enabled = !_uiState.value.isLostFilmAutomaticMirror
        persist(
            write = { preferencesStore.writeLostFilmAutomaticMirror(enabled) },
            apply = {
                lostFilmMirror.setAutomatic(enabled)
                _uiState.update { it.copy(isLostFilmAutomaticMirror = enabled) }
            },
            revert = {
                lostFilmMirror.setAutomatic(!enabled)
                _uiState.update { it.copy(isLostFilmAutomaticMirror = !enabled) }
            },
        )
    }

    fun onCheckLostFilmHostClick() {
        if (lostFilmCheckJob?.isActive == true) return
        val address = normalizeLostFilmHost(_uiState.value.lostFilmHost)
        if (address == null) {
            _uiState.update { it.copy(lostFilmHostStatusText = "Неверный адрес сервера") }
            return
        }
        _uiState.update { it.copy(isCheckingLostFilmHost = true, lostFilmHostStatusText = null) }
        lostFilmCheckJob = viewModelScope.launch {
            val available = withContext(ioDispatcher) { lostFilmMirrorChecker.isAvailable(address) }
            _uiState.update {
                it.copy(
                    isCheckingLostFilmHost = false,
                    lostFilmHostStatusText = if (available) "Сервер доступен" else "Сервер недоступен",
                )
            }
        }
    }

    fun onSaveLostFilmHostClick() {
        val normalized = normalizeLostFilmHost(_uiState.value.lostFilmHost)
        if (normalized == null) {
            _uiState.update { it.copy(lostFilmHostStatusText = "Неверный адрес сервера") }
            return
        }
        lostFilmCheckJob?.cancel()
        persist(
            write = { preferencesStore.writeLostFilmBaseUrl(normalized) },
            apply = {
                val previousBaseUrl = lostFilmMirror.get()
                lostFilmMirror.set(normalized)
                if (lostFilmMirror.get() != previousBaseUrl &&
                    _uiState.value.channelMode != AndroidTvChannelMode.DISABLED
                ) {
                    viewModelScope.launch(ioDispatcher) { homeChannelSyncManager.syncNow() }
                }
                _uiState.update {
                    it.copy(
                        lostFilmHost = normalized,
                        appliedLostFilmHost = normalized,
                        isCheckingLostFilmHost = false,
                        lostFilmHostStatusText = "Адрес сохранен",
                    )
                }
            },
        )
    }

    fun onResetLostFilmHostClick() {
        lostFilmCheckJob?.cancel()
        persist(
            write = { preferencesStore.resetLostFilmBaseUrl() },
            apply = {
                viewModelScope.launch(ioDispatcher) {
                    val restored = preferencesStore.readLostFilmBaseUrl()
                    val previousBaseUrl = lostFilmMirror.get()
                    lostFilmMirror.set(restored)
                    if (lostFilmMirror.get() != previousBaseUrl &&
                        _uiState.value.channelMode != AndroidTvChannelMode.DISABLED
                    ) {
                        homeChannelSyncManager.syncNow()
                    }
                    _uiState.update {
                        it.copy(
                            lostFilmHost = restored,
                            appliedLostFilmHost = restored,
                            isCheckingLostFilmHost = false,
                            lostFilmHostStatusText = "Адрес сброшен",
                        )
                    }
                }
            },
        )
    }

    fun onCheckTorrServeClick() {
        if (torrServeCheckJob?.isActive == true) return
        val settings = _uiState.value
        _uiState.update {
            it.copy(
                isCheckingTorrServe = true,
                isTorrServeConnected = false,
                torrServeStatusText = "Проверяем TorrServe…",
            )
        }
        torrServeCheckJob = viewModelScope.launch {
            val result = runCatching {
                withContext(ioDispatcher) {
                    torrServeEndpointChecker.check(
                        settings.torrServeBaseUrl,
                        settings.torrServeLogin,
                        settings.torrServePassword,
                    )
                }
            }.getOrElse {
                if (it is kotlinx.coroutines.CancellationException) throw it
                null
            }
            _uiState.update {
                val message = when {
                    result == null -> "Не удалось проверить TorrServe"
                    result.normalizedBaseUrl == null -> "Неверный адрес TorrServe"
                    result.isEndpointReachable -> "Подключён"
                    result.isAuthorizationRejected -> "Проверьте логин и пароль"
                    else -> "Сервер по указанному адресу не ответил"
                }
                it.copy(
                    isTorrServeConnected = result?.isEndpointReachable == true,
                    torrServeStatusText = message,
                    isCheckingTorrServe = false,
                )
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

    fun onInstallUpdateFailed() {
        _uiState.update {
            it.copy(
                statusText = INSTALL_UPDATE_FAILED_MESSAGE,
                isDownloadingUpdate = false,
                installDownloadProgress = null,
            )
        }
    }

    fun onInstallDownloadProgress(isDownloading: Boolean) {
        _uiState.update {
            it.copy(
                isDownloadingUpdate = isDownloading,
                installDownloadProgress = if (isDownloading) it.installDownloadProgress else null,
                statusText = if (isDownloading) DOWNLOADING_UPDATE_MESSAGE else it.statusText,
            )
        }
    }

    private fun onInstallDownloadProgress(progress: Int) {
        _uiState.update {
            it.copy(
                isDownloadingUpdate = true,
                installDownloadProgress = progress.coerceIn(0, 100),
                statusText = "$DOWNLOADING_UPDATE_MESSAGE ${progress.coerceIn(0, 100)}%",
            )
        }
    }

    fun installUpdate() {
        if (installJob?.isActive == true || _uiState.value.isCheckingForUpdates) return
        _uiState.update {
            it.copy(statusText = CHECKING_UPDATES_MESSAGE, isCheckingForUpdates = true)
        }
        installJob = viewModelScope.launch(ioDispatcher) {
            try {
                val result = appUpdateCoordinator.refreshSavedUpdateState()
                _uiState.update { it.toCheckedState(result) }
                if (result !is AppUpdateRefreshResult.UpdateSaved) return@launch

                onInstallDownloadProgress(0)
                val launched = releaseApkLauncher.launch(
                    apkUrl = result.savedUpdate.apkUrl,
                    onDownloadingChange = { onInstallDownloadProgress(it) },
                    onDownloadProgress = { onInstallDownloadProgress(it) },
                )
                if (launched) {
                    _uiState.update {
                        it.copy(
                            statusText = INSTALLER_OPENED_MESSAGE,
                            isDownloadingUpdate = false,
                            installDownloadProgress = null,
                        )
                    }
                } else {
                    onInstallUpdateFailed()
                }
            } finally {
                installJob = null
            }
        }
    }

    private fun refreshUpdateInfo() {
        if (installJob?.isActive == true) return
        val requestToken = ++refreshRequestToken
        activeRefreshJob?.cancel()
        _uiState.update {
            it.copy(
                statusText = CHECKING_UPDATES_MESSAGE,
                isCheckingForUpdates = true,
                isDownloadingUpdate = false,
                installDownloadProgress = null,
            )
        }
        activeRefreshJob = viewModelScope.launch(ioDispatcher) {
            val result = appUpdateCoordinator.refreshSavedUpdateState()
            if (refreshRequestToken == requestToken) {
                _uiState.update { it.toCheckedState(result) }
            }
        }
    }
}

private fun SettingsUiState.toCheckedState(result: AppUpdateRefreshResult): SettingsUiState =
    when (result) {
        is AppUpdateRefreshResult.UpToDate -> copy(
            installedVersionText = result.installedVersion,
            savedAppUpdate = null,
            latestVersionText = result.installedVersion,
            statusText = "Установлена последняя версия",
            isCheckingForUpdates = false,
            isDownloadingUpdate = false,
            installDownloadProgress = null,
            installUrl = null,
        )
        is AppUpdateRefreshResult.UpdateSaved -> copy(
            savedAppUpdate = result.savedUpdate.copy(manuallyChecked = true),
            latestVersionText = result.savedUpdate.latestVersion,
            statusText = "Доступно обновление",
            isCheckingForUpdates = false,
            isDownloadingUpdate = false,
            installDownloadProgress = null,
            installUrl = result.savedUpdate.apkUrl,
        )
        is AppUpdateRefreshResult.FailedKeptPrevious -> copy(
            installedVersionText = result.installedVersion,
            statusText = result.message,
            isCheckingForUpdates = false,
            isDownloadingUpdate = false,
            installDownloadProgress = null,
        )
        is AppUpdateRefreshResult.FailedEmpty -> copy(
            installedVersionText = result.installedVersion,
            savedAppUpdate = null,
            latestVersionText = null,
            statusText = result.message,
            isCheckingForUpdates = false,
            isDownloadingUpdate = false,
            installDownloadProgress = null,
            installUrl = null,
        )
    }

private const val CHECKING_UPDATES_MESSAGE = "Проверяем обновления..."
private const val SETTINGS_SAVE_ERROR = "Не удалось сохранить настройки"
private const val DOWNLOADING_UPDATE_MESSAGE = "Скачивание обновления..."
private const val INSTALLER_OPENED_MESSAGE = "Открыт установщик обновления"
private const val INSTALL_UPDATE_FAILED_MESSAGE = "Не удалось открыть обновление."
private const val UPDATE_CHECK_DEBOUNCE_MS = 1000L
