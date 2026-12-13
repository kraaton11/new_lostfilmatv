package com.kraat.lostfilmnewtv.ui.settings

import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.mirror.LostFilmMirrorChecker
import com.kraat.lostfilmnewtv.platform.torrserve.SiloServerClient
import com.kraat.lostfilmnewtv.platform.torrserve.normalizeSiloBaseUrl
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
    private val preferencesStore: PlaybackPreferencesStore,
    private val torrServeEndpointChecker: TorrServeEndpointChecker,
    private val siloServerClient: SiloServerClient? = null,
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
    private var siloServerCheckJob: Job? = null
    private var siloServerEditJob: Job? = null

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
            uiState.update { it.copy(torrServeStatusText = "Неверный адрес TorrServe") }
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
                    it.copy(torrServeStatusText = "Не удалось сохранить настройки TorrServe")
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
            uiState.update { it.copy(lostFilmHostStatusText = "Неверный адрес сервера") }
            return
        }
        uiState.update { it.copy(isCheckingLostFilmHost = true, lostFilmHostStatusText = null) }
        lostFilmCheckJob = scope.launch {
            val available = withContext(ioDispatcher) { lostFilmMirrorChecker.isAvailable(address) }
            uiState.update {
                it.copy(
                    isCheckingLostFilmHost = false,
                    lostFilmHostStatusText = if (available) "Сервер доступен" else "Сервер недоступен",
                )
            }
        }
    }

    internal fun onSaveLostFilmHostClick() {
        val normalized = normalizeLostFilmHost(uiState.value.lostFilmHost)
        if (normalized == null) {
            uiState.update { it.copy(lostFilmHostStatusText = "Неверный адрес сервера") }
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
                        lostFilmHostStatusText = "Адрес сохранен",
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
                            lostFilmHostStatusText = "Адрес сброшен",
                        )
                    }
                }
            },
        )
    }

    internal fun onSiloServerBaseUrlChanged(value: String) {
        siloServerCheckJob?.cancel()
        siloServerEditJob?.cancel()
        uiState.update {
            it.copy(
                siloServerBaseUrl = value,
                siloServerStatusText = null,
                isCheckingSiloServer = false,
                isSiloServerConnected = false,
            )
        }
        siloServerEditJob = scope.launch(ioDispatcher) {
            val saved = preferencesStore.readSiloServerBaseUrl()
            uiState.update {
                val equivalent = it.siloServerBaseUrl == saved ||
                    normalizeSiloBaseUrl(it.siloServerBaseUrl)?.let { normalized ->
                        normalized == normalizeSiloBaseUrl(saved)
                    } == true ||
                    (it.siloServerBaseUrl.isBlank() && saved.isBlank())
                it.copy(hasUnsavedSiloServerChanges = !equivalent)
            }
        }
    }

    internal fun onSaveSiloServerClick() {
        val raw = uiState.value.siloServerBaseUrl.trim()
        val normalized = if (raw.isBlank()) "" else normalizeSiloBaseUrl(raw)
        if (raw.isNotBlank() && normalized == null) {
            uiState.update { it.copy(siloServerStatusText = "Неверный адрес SiLO") }
            return
        }
        scope.launch(ioDispatcher) {
            val result = preferencesStore.writeSiloServerBaseUrl(normalized.orEmpty())
            if (result.isFailure) {
                uiState.update {
                    it.copy(siloServerStatusText = "Не удалось сохранить настройки SiLO")
                }
                return@launch
            }
            uiState.update {
                it.copy(
                    siloServerBaseUrl = normalized.orEmpty(),
                    hasUnsavedSiloServerChanges = false,
                    settingsSaveErrorText = null,
                )
            }
            onCheckSiloServerClick()
        }
    }

    internal fun onResetSiloServerClick() {
        persist(
            { preferencesStore.writeSiloServerBaseUrl("") },
            {
                uiState.update {
                    it.copy(
                        siloServerBaseUrl = "",
                        hasUnsavedSiloServerChanges = false,
                        isSiloServerConnected = false,
                        siloServerStatusText = null,
                    )
                }
            },
        )
    }

    internal fun onCheckSiloServerClick() {
        if (siloServerCheckJob?.isActive == true) return
        val settings = uiState.value
        uiState.update {
            it.copy(
                isCheckingSiloServer = true,
                isSiloServerConnected = false,
                siloServerStatusText = "Проверяем SiLO…",
            )
        }
        siloServerCheckJob = scope.launch {
            val client = siloServerClient
            val result = if (client == null) {
                false
            } else {
                runCatching {
                    withContext(ioDispatcher) { client.isAvailable(settings.siloServerBaseUrl) }
                }.getOrDefault(false)
            }
            uiState.update {
                val message = when {
                    settings.siloServerBaseUrl.isBlank() -> "Адрес SiLO не указан"
                    result -> "SiLO подключён"
                    else -> "SiLO по указанному адресу не ответил"
                }
                it.copy(
                    isCheckingSiloServer = false,
                    isSiloServerConnected = result,
                    siloServerStatusText = message,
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
                torrServeStatusText = "Проверяем TorrServe…",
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
}
