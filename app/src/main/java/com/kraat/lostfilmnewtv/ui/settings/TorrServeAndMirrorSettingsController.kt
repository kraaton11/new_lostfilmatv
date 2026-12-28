package com.kraat.lostfilmnewtv.ui.settings

import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.mirror.LostFilmMirrorChecker
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClient
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeTrace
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

internal class SettingsControllerHost(
    val scope: CoroutineScope,
    val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    val uiState: MutableStateFlow<SettingsUiState>,
    val persistWrite: (
        key: Any,
        write: suspend () -> Result<Unit>,
        apply: () -> Unit,
        revert: () -> Unit,
        afterWrite: suspend () -> Unit,
    ) -> Unit,
    val checkTorrServeClient: () -> Unit,
    val syncHomeChannelAfterMirrorChange: () -> Unit,
)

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
    private val host: SettingsControllerHost,
) {
    private val uiState = host.uiState
    private val scope = host.scope
    private val ioDispatcher = host.ioDispatcher
    private var torrServeCheckJob: Job? = null
    private var lostFilmCheckJob: Job? = null
    private val torrServeSettingsKey = Any()
    private val automaticMirrorKey = Any()
    private val lostFilmHostKey = Any()

    private fun persist(
        key: Any,
        write: suspend () -> Result<Unit>,
        apply: () -> Unit,
        revert: () -> Unit = {},
        afterWrite: suspend () -> Unit = {},
    ) {
        host.persistWrite(key, write, apply, revert, afterWrite)
    }

    internal fun onTorrServeBaseUrlChanged(value: String) = editTorrServe {
        it.copy(torrServeBaseUrl = value)
    }

    internal fun onSelectTorrServe(value: String) = editTorrServe {
        it.copy(torrServeBaseUrl = value, torrServeLogin = "", torrServePassword = "")
    }

    internal fun onTorrServeLoginChanged(value: String) = editTorrServe {
        it.copy(torrServeLogin = value)
    }

    internal fun onTorrServePasswordChanged(value: String) = editTorrServe {
        it.copy(torrServePassword = value)
    }

    private var savedLogin = uiState.value.torrServeLogin
    private var savedPassword = uiState.value.torrServePassword

    internal fun cancelServerEdits() = editTorrServe {
        it.copy(
            torrServeBaseUrl = it.savedServerAddress,
            torrServeLogin = savedLogin,
            torrServePassword = savedPassword,
        )
    }

    private fun editTorrServe(transform: (SettingsUiState) -> SettingsUiState) {
        torrServeCheckJob?.cancel()
        uiState.update {
            transform(it).copy(
                torrServeStatusText = null,
                serverWriteError = null,
                isCheckingTorrServe = false,
                isTorrServeConnected = false,
                torrServeUpgradedToHttps = false,
            ).withDraftFlag()
        }
    }

    private fun SettingsUiState.withDraftFlag(): SettingsUiState {
        val address = normalizeTorrServeBaseUrl(torrServeBaseUrl) ?: torrServeBaseUrl.trim()
        val saved = normalizeTorrServeBaseUrl(savedServerAddress) ?: savedServerAddress.trim()
        return copy(
            hasUnsavedTorrServeChanges = address != saved ||
                torrServeLogin != savedLogin ||
                torrServePassword != savedPassword,
        )
    }

    internal fun refreshSavedServer() {
        savedLogin = preferencesStore.readTorrServeLogin()
        savedPassword = preferencesStore.readTorrServePassword()
        val address = preferencesStore.readTorrServeBaseUrl()
        uiState.update { it.copy(savedServerAddress = address).withDraftFlag() }
    }

    private fun startServerWrite() {
        uiState.update { it.copy(savingServer = true, serverWriteError = null) }
    }

    private fun failServerWrite() {
        uiState.update {
            it.copy(
                savingServer = false,
                serverWriteError = strings[R.string.settings_save_failed],
            )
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
        persist(
            key = torrServeSettingsKey,
            write = {
                val saved = preferencesStore.writeTorrServeBaseUrl(
                    normalized,
                    settings.torrServeLogin,
                    settings.torrServePassword,
                )
                if (saved) {
                    Result.success(Unit)
                } else {
                    Result.failure(IllegalStateException("TorrServe"))
                }
            },
            apply = ::startServerWrite,
            revert = ::failServerWrite,
            afterWrite = {
                refreshSavedServer()
                if (sameTorrServeDraft(settings)) {
                    editTorrServe { it.copy(torrServeBaseUrl = normalized) }
                    onCheckTorrServeClick()
                }
                uiState.update { it.copy(savingServer = false) }
            },
        )
    }

    private fun sameTorrServeDraft(before: SettingsUiState): Boolean {
        val current = uiState.value
        return current.torrServeBaseUrl == before.torrServeBaseUrl &&
            current.torrServeLogin == before.torrServeLogin &&
            current.torrServePassword == before.torrServePassword
    }

    internal fun onResetTorrServeBaseUrlClick() {
        val settings = uiState.value
        persist(
            key = torrServeSettingsKey,
            write = { preferencesStore.resetTorrServeBaseUrl() },
            apply = ::startServerWrite,
            revert = ::failServerWrite,
            afterWrite = {
                refreshSavedServer()
                host.checkTorrServeClient()
                if (sameTorrServeDraft(settings)) {
                    val restored = preferencesStore.readTorrServeBaseUrl()
                    editTorrServe {
                        it.copy(
                            torrServeBaseUrl = restored,
                            torrServeLogin = "",
                            torrServePassword = "",
                        )
                    }
                }
                uiState.update { it.copy(savingServer = false) }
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
            automaticMirrorKey,
            { preferencesStore.writeLostFilmAutomaticMirror(enabled) },
            {
                lostFilmMirror.setAutomatic(enabled)
                uiState.update { it.copy(isLostFilmAutomaticMirror = enabled) }
            },
            {
                val stored = preferencesStore.readLostFilmAutomaticMirror()
                lostFilmMirror.setAutomatic(stored)
                uiState.update { it.copy(isLostFilmAutomaticMirror = stored) }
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
        persistMirror(R.string.settings_mirror_saved) {
            preferencesStore.writeLostFilmBaseUrl(normalized)
        }
    }

    internal fun onResetLostFilmHostClick() {
        persistMirror(R.string.settings_mirror_reset_done) {
            preferencesStore.resetLostFilmBaseUrl()
        }
    }

    private fun persistMirror(message: Int, write: suspend () -> Result<Unit>) {
        lostFilmCheckJob?.cancel()
        val draft = uiState.value.lostFilmHost
        persist(
            key = lostFilmHostKey,
            write = write,
            apply = {
                uiState.update {
                    it.copy(
                        savingMirror = true,
                        isCheckingLostFilmHost = false,
                        lostFilmHostStatusText = null,
                    )
                }
            },
            revert = { applyStoredMirror(draft, null) },
            afterWrite = { applyStoredMirror(draft, message) },
        )
    }

    private fun applyStoredMirror(draft: String, message: Int?) {
        val stored = preferencesStore.readLostFilmBaseUrl()
        val previous = lostFilmMirror.get()
        lostFilmMirror.set(stored)
        if (lostFilmMirror.get() != previous &&
            uiState.value.channelMode != AndroidTvChannelMode.DISABLED
        ) {
            host.syncHomeChannelAfterMirrorChange()
        }
        uiState.update {
            if (message != null && it.lostFilmHost == draft) {
                it.copy(
                    savingMirror = false,
                    lostFilmHost = stored,
                    appliedLostFilmHost = stored,
                    lostFilmHostStatusText = strings[message],
                )
            } else {
                it.copy(
                    savingMirror = false,
                    appliedLostFilmHost = stored,
                    lostFilmHostStatusText = if (message == null) {
                        strings[R.string.settings_save_failed]
                    } else {
                        it.lostFilmHostStatusText
                    },
                )
            }
        }
    }

    internal fun onCheckTorrServeClick() {
        if (torrServeCheckJob?.isActive == true) return
        val settings = uiState.value
        uiState.update {
            it.copy(
                isCheckingTorrServe = true,
                isTorrServeConnected = false,
                torrServeUpgradedToHttps = false,
                torrServeStatusText = strings[R.string.torr_checking],
            )
        }
        val trace = TorrServeTrace.startCheck()
        torrServeCheckJob = scope.launch(trace) {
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
                trace.event("Check failed")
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
                    showMatrixCredentials = result?.client == TorrServeClient.MATRIX &&
                        (result.isEndpointReachable || result.isAuthorizationRejected),
                    torrServeUpgradedToHttps = result?.upgradedToHttps == true,
                    isTorrServeConnected = result?.isEndpointReachable == true,
                    torrServeStatusText = message,
                    isCheckingTorrServe = false,
                )
            }
        }
    }
}
