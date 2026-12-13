package com.kraat.lostfilmnewtv.ui.settings

import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.mirror.LostFilmMirrorChecker
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClient
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Настройки TorrServe и адрес зеркала LostFilm. Вынесено из SettingsViewModel:
 * общее состояние по-прежнему живёт в VM, контроллер владеет только job-ами
 * проверок и применяет результат через переданную MutableStateFlow.
 */
internal class TorrServeAndMirrorSettingsController(
    private val strings: AppStrings,
    private val preferencesStore: PlaybackPreferencesStore,
    private val torrServeEndpointChecker: TorrServeEndpointChecker,
    private val lostFilmMirrorChecker: LostFilmMirrorChecker,
    private val lostFilmMirror: LostFilmBaseUrl,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val uiState: MutableStateFlow<SettingsUiState>,
    private val persistWrite: (
        write: suspend () -> Result<Unit>,
        apply: () -> Unit,
        revert: () -> Unit,
        afterWrite: suspend () -> Unit,
    ) -> Unit,
    private val checkTorrServeClient: () -> Unit,
    private val syncHomeChannelAfterMirrorChange: () -> Unit,
) {
    private var torrServeCheckJob: Job? = null
    private var lostFilmCheckJob: Job? = null

    private fun persist(
        write: suspend () -> Result<Unit>,
        apply: () -> Unit,
        revert: () -> Unit = {},
        afterWrite: suspend () -> Unit = {},
    ) {
        persistWrite(write, apply, revert, afterWrite)
    }

    internal fun onTorrServeBaseUrlChanged(value: String) = editTorrServe {
        it.copy(torrServeBaseUrl = value)
    }

    internal fun onTorrServeLoginChanged(value: String) = editTorrServe {
        it.copy(torrServeLogin = value)
    }

    internal fun onTorrServePasswordChanged(value: String) = editTorrServe {
        it.copy(torrServePassword = value)
    }

    private var torrServeEditJob: Job? = null

    private fun editTorrServe(transform: (SettingsUiState) -> SettingsUiState) {
        torrServeCheckJob?.cancel()
        torrServeEditJob?.cancel()
        // Изменение драфта применяем синхронно: иначе быстрые правки терялись бы
        // при отмене предыдущей корутины пересчёта hasUnsavedTorrServeChanges.
        uiState.update {
            transform(it).copy(
                torrServeStatusText = null,
                isCheckingTorrServe = false,
                isTorrServeConnected = false,
            )
        }
        torrServeEditJob = scope.launch(ioDispatcher) {
            val savedAddress = preferencesStore.readTorrServeBaseUrl()
            val savedLogin = preferencesStore.readTorrServeLogin()
            val savedPassword = preferencesStore.readTorrServePassword()
            uiState.update {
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

    internal fun onSaveTorrServeBaseUrlClick() {
        val settings = uiState.value
        val normalized = normalizeTorrServeBaseUrl(settings.torrServeBaseUrl)
        if (normalized == null) {
            uiState.update {
                it.copy(torrServeStatusText = strings[R.string.torr_invalid])
            }
            return
        }
        scope.launch(ioDispatcher) {
            val saved = preferencesStore.writeTorrServeBaseUrl(
                normalized,
                settings.torrServeLogin,
                settings.torrServePassword,
            )
            if (!saved) {
                uiState.update {
                    it.copy(torrServeStatusText = strings[R.string.torr_save_failed])
                }
                return@launch
            }
            uiState.update { it.copy(settingsSaveErrorText = null) }
            editTorrServe { it.copy(torrServeBaseUrl = normalized) }
            onCheckTorrServeClick()
        }
    }

    internal fun onResetTorrServeBaseUrlClick() {
        persist(
            { preferencesStore.resetTorrServeBaseUrl() },
            {
                checkTorrServeClient()
                scope.launch(ioDispatcher) {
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

    internal fun onLostFilmHostChanged(value: String) {
        lostFilmCheckJob?.cancel()
        uiState.update {
            it.copy(
                lostFilmHost = value,
                lostFilmHostStatusText = null,
                isCheckingLostFilmHost = false,
            )
        }
    }

    internal fun onSelectLostFilmMirror(url: String) {
        onLostFilmHostChanged(url)
        onSaveLostFilmHostClick()
    }

    internal fun onToggleLostFilmAutomaticMirror() {
        val enabled = !uiState.value.isLostFilmAutomaticMirror
        persist(
            { preferencesStore.writeLostFilmAutomaticMirror(enabled) },
            {
                lostFilmMirror.setAutomatic(enabled)
                uiState.update { it.copy(isLostFilmAutomaticMirror = enabled) }
            },
            {
                lostFilmMirror.setAutomatic(!enabled)
                uiState.update { it.copy(isLostFilmAutomaticMirror = !enabled) }
            },
        )
    }

    internal fun onCheckLostFilmHostClick() {
        if (lostFilmCheckJob?.isActive == true) return
        val address = normalizeLostFilmHost(uiState.value.lostFilmHost)
        if (address == null) {
            uiState.update {
                it.copy(lostFilmHostStatusText = strings[R.string.settings_mirror_invalid])
            }
            return
        }
        uiState.update { it.copy(isCheckingLostFilmHost = true, lostFilmHostStatusText = null) }
        lostFilmCheckJob = scope.launch {
            val available = withContext(ioDispatcher) { lostFilmMirrorChecker.isAvailable(address) }
            uiState.update {
                it.copy(
                    isCheckingLostFilmHost = false,
                    lostFilmHostStatusText = if (available) {
                        strings[R.string.settings_mirror_available]
                    } else {
                        strings[R.string.settings_mirror_unavailable]
                    },
                )
            }
        }
    }

    internal fun onSaveLostFilmHostClick() {
        val normalized = normalizeLostFilmHost(uiState.value.lostFilmHost)
        if (normalized == null) {
            uiState.update {
                it.copy(lostFilmHostStatusText = strings[R.string.settings_mirror_invalid])
            }
            return
        }
        lostFilmCheckJob?.cancel()
        persist(
            { preferencesStore.writeLostFilmBaseUrl(normalized) },
            {
                val previousBaseUrl = lostFilmMirror.get()
                lostFilmMirror.set(normalized)
                if (lostFilmMirror.get() != previousBaseUrl &&
                    uiState.value.channelMode != AndroidTvChannelMode.DISABLED
                ) {
                    scope.launch(ioDispatcher) { syncHomeChannelAfterMirrorChange() }
                }
                uiState.update {
                    it.copy(
                        lostFilmHost = normalized,
                        appliedLostFilmHost = normalized,
                        isCheckingLostFilmHost = false,
                        lostFilmHostStatusText = strings[R.string.settings_mirror_saved],
                    )
                }
            },
        )
    }

    internal fun onResetLostFilmHostClick() {
        lostFilmCheckJob?.cancel()
        persist(
            { preferencesStore.resetLostFilmBaseUrl() },
            {
                scope.launch(ioDispatcher) {
                    val restored = preferencesStore.readLostFilmBaseUrl()
                    val previousBaseUrl = lostFilmMirror.get()
                    lostFilmMirror.set(restored)
                    if (lostFilmMirror.get() != previousBaseUrl &&
                        uiState.value.channelMode != AndroidTvChannelMode.DISABLED
                    ) {
                        syncHomeChannelAfterMirrorChange()
                    }
                    uiState.update {
                        it.copy(
                            lostFilmHost = restored,
                            appliedLostFilmHost = restored,
                            isCheckingLostFilmHost = false,
                            lostFilmHostStatusText = strings[R.string.settings_mirror_reset_done],
                        )
                    }
                }
            },
        )
    }

    internal fun onCheckTorrServeClick() {
        if (torrServeCheckJob?.isActive == true) return
        val settings = uiState.value
        uiState.update {
            it.copy(
                isCheckingTorrServe = true,
                isTorrServeConnected = false,
                torrServeStatusText = strings[R.string.torr_checking],
            )
        }
        torrServeCheckJob = scope.launch {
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
            uiState.update {
                val message = when {
                    result == null -> strings[R.string.torr_check_failed]
                    result.normalizedBaseUrl == null -> strings[R.string.torr_invalid]
                    result.isEndpointReachable -> when (result.client) {
                        TorrServeClient.SILO -> strings[R.string.torr_silo_connected]
                        TorrServeClient.MATRIX -> strings[R.string.torr_matrix_connected]
                        null -> strings[R.string.settings_torrserve_connected]
                    }
                    result.isAuthorizationRejected -> strings[R.string.torr_credentials]
                    else -> strings[R.string.torr_no_response]
                }
                it.copy(
                    isTorrServeConnected = result?.isEndpointReachable == true,
                    torrServeStatusText = message,
                    isCheckingTorrServe = false,
                )
            }
        }
    }
}
