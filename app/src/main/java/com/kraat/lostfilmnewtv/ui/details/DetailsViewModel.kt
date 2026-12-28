package com.kraat.lostfilmnewtv.ui.details

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kraat.lostfilmnewtv.BuildConfig
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.auth.AuthRepositoryContract
import com.kraat.lostfilmnewtv.data.model.FavoriteMutationResult
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.repository.DetailsResult
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.data.repository.SeriesOverviewResult
import com.kraat.lostfilmnewtv.di.IoDispatcher
import com.kraat.lostfilmnewtv.navigation.AppDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Минимальное время в плеере, после которого серию считаем просмотренной. */
const val MIN_PLAYBACK_SESSION_MS = 10 * 60_000L

@HiltViewModel
class DetailsViewModel @Inject constructor(
    private val repository: LostFilmRepository,
    private val favoritesRepository: FavoritesRepository,
    private val authRepository: AuthRepositoryContract,
    private val savedStateHandle: SavedStateHandle,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long,
) : ViewModel() {

    private val initialUrl = savedStateHandle.get<String>(AppDestination.Details.DETAILS_URL_ARG)
        .orEmpty()
    private val seriesPreview = savedStateHandle.get<String>(AppDestination.Details.SERIES_TITLE)
        ?.let { title ->
            ReleaseDetails(
                detailsUrl = initialUrl,
                kind = ReleaseKind.SERIES,
                titleRu = title,
                seasonNumber = null,
                episodeNumber = null,
                releaseDateRu = "",
                posterUrl = savedStateHandle[AppDestination.Details.SERIES_POSTER] ?: "",
                fetchedAt = 0L,
            )
        }
    private val _guideFallback = MutableStateFlow<String?>(null)
    val guideFallback = _guideFallback.asStateFlow()
    private val _uiState = MutableStateFlow(
        DetailsUiState(
            isAuthPending = true,
            isLoading = seriesPreview == null,
            details = seriesPreview,
            isPlaybackLoading = seriesPreview != null,
        ),
    )
    val uiState: StateFlow<DetailsUiState> = _uiState.asStateFlow()

    private var started = false

    @Volatile
    private var loadRequestToken = 0

    private var loadJob: Job? = null
    private var watchedStateJob: Job? = null
    private var automaticMarkJob: Job? = null
    private var watchedMutationCount = 0

    /**
     * Запуск внешнего плеера, ожидающий возврата. Хранится в [savedStateHandle], а не в
     * Compose-состоянии: переживает пересоздание ViewModel и смерть процесса.
     * [launchedAtMs] — метка запуска (null для старых сохранённых состояний).
     */
    private data class PendingPlaybackReturn(
        val detailsUrl: String,
        val playEpisodeId: String,
        val launchedAtMs: Long?,
    )

    private var pendingPlaybackReturn: PendingPlaybackReturn? =
        restoredPendingPlaybackReturn()

    internal enum class ReturningFromPlaybackResult {
        /** Плеер запущен, но в нём пробыли слишком недолго — серию не отмечаем. */
        TOO_SHORT,

        /** Плеер ещё не открывался или уже обработан — отмечать нечего. */
        NO_PENDING_LAUNCH,

        /** Продолжительность сессии достаточна — серию можно отмечать. */
        READY_TO_MARK,
    }

    fun onStart() {
        if (started) return
        started = true
        viewModelScope.launch {
            favoritesRepository.favoriteChanges.collect { changes ->
                _uiState.update { state ->
                    val details = state.details ?: return@update state
                    val updated = changes.applyTo(details)
                    if (updated === details) state else state.copy(details = updated).withFavoritePresentation()
                }
            }
        }
        viewModelScope.launch(ioDispatcher) {
            authRepository.observeAuthState().collect { state ->
                onAuthenticationChanged(state.isAuthenticated)
            }
        }
        loadDetails()
    }

    private fun onAuthenticationChanged(isAuthenticated: Boolean) {
        val authStateChanged = _uiState.value.isAuthenticated != isAuthenticated
        if (!authStateChanged && !_uiState.value.isAuthPending) return
        if (!isAuthenticated) watchedStateJob?.cancel()
        _uiState.update {
            it.copy(
                isAuthenticated = isAuthenticated,
                isAuthPending = false,
                isWatchedStateLoading = isAuthenticated && it.isWatchedStateLoading,
            ).withFavoritePresentation().withWatchedPresentation()
        }

        val needsFavoriteRefresh = isAuthenticated &&
            _uiState.value.details?.let { details ->
                details.favoriteTargetId == null || details.isFavorite == null
            } == true
        val needsWatchedRefresh = isAuthenticated && _uiState.value.details?.playEpisodeId != null

        if (needsFavoriteRefresh && !_uiState.value.isLoading) {
            loadDetails()
        } else if (needsWatchedRefresh) {
            refreshWatchedState(
                requestToken = loadRequestToken,
                detailsUrl = _uiState.value.details?.detailsUrl.orEmpty(),
                playEpisodeId = _uiState.value.details?.playEpisodeId,
            )
        }
    }

    fun onRetry() = loadDetails()

    /** Фиксирует успешный запуск внешнего плеера; отметка — только после возврата. */
    fun onPlaybackLaunched(detailsUrl: String, playEpisodeId: String) {
        pendingPlaybackReturn = PendingPlaybackReturn(
            detailsUrl = detailsUrl,
            playEpisodeId = playEpisodeId,
            launchedAtMs = clock(),
        )
        persistPendingPlaybackReturn()
    }

    fun clearPendingPlayback() {
        pendingPlaybackReturn = null
        persistPendingPlaybackReturn()
    }

    /**
     * Экран снова активен. Если ожидали возврата именно из плеера и пробыли в нём не
     * меньше [MIN_PLAYBACK_SESSION_MS] — запускает отметку телесерии как просмотренной.
     * Одинаковый pending обрабатывается один раз: повторный вызов ничего не делает.
     */
    fun onReturnedFromPlayback() {
        val pending = pendingPlaybackReturn ?: return
        clearPendingPlayback()

        // Фокус — на watched-кнопку при любом подтверждённом возврате из плеера,
        // в том числе при слишком короткой сессии (там отметка не ставится, но
        // пользователь должен видеть результат и иметь возможность отметить вручную).
        _uiState.update {
            it.copy(watchedFocusRequestVersion = it.watchedFocusRequestVersion + 1)
        }

        if (evaluatePendingPlaybackReturn(pending) != ReturningFromPlaybackResult.READY_TO_MARK) {
            // Короткий заход в плеер серию не отмечает, но отметка могла измениться
            // на другом устройстве — тихо перечитаем актуальное состояние.
            refreshWatchedState(
                requestToken = loadRequestToken,
                detailsUrl = pending.detailsUrl,
                playEpisodeId = pending.playEpisodeId,
            )
            return
        }
        automaticMarkJob?.cancel()
        automaticMarkJob = viewModelScope.launch {
            markEpisodeWatched(pending.detailsUrl, pending.playEpisodeId)
        }
    }

    private fun evaluatePendingPlaybackReturn(
        pending: PendingPlaybackReturn,
    ): ReturningFromPlaybackResult {
        val launchedAtMs = pending.launchedAtMs ?: return ReturningFromPlaybackResult.READY_TO_MARK
        return if (clock() - launchedAtMs >= MIN_PLAYBACK_SESSION_MS) {
            ReturningFromPlaybackResult.READY_TO_MARK
        } else {
            ReturningFromPlaybackResult.TOO_SHORT
        }
    }

    /**
     * Отмечает серию просмотренной. При ошибке сети/сессии честно показывает сообщение
     * вместо молчаливого «успеха»: пользователь видит, что отметка не применилась.
     */
    suspend fun markEpisodeWatched(detailsUrl: String, playEpisodeId: String): Boolean {
        val marked = withContext(ioDispatcher) {
            repository.setEpisodeWatched(detailsUrl, playEpisodeId, targetWatched = true)
        }
        currentCoroutineContext().ensureActive()
        if (marked != true) {
            val details = _uiState.value.details
            if (details?.detailsUrl == detailsUrl && details.playEpisodeId == playEpisodeId) {
                _uiState.update {
                    it.copy(
                        watchedStatusMessageRes = R.string.details_watched_mark_failed,
                        hasFailedWatchedMark = true,
                    )
                }
            }
            return false
        }

        val details = _uiState.value.details
        if (details?.detailsUrl == detailsUrl && details.playEpisodeId == playEpisodeId) {
            watchedMutationCount++
            watchedStateJob?.cancel()
            _uiState.update {
                it.copy(
                    isWatched = true,
                    isWatchedStateLoading = false,
                    // watchedContentVersion — сигнал Route-у уведомить Home и синкнуть канал.
                    watchedContentVersion = it.watchedContentVersion + 1,
                    watchedStatusMessageRes = R.string.details_marked_watched,
                    hasFailedWatchedMark = false,
                ).withWatchedPresentation()
            }
        }
        return true
    }

    private fun restoredPendingPlaybackReturn(): PendingPlaybackReturn? {
        val detailsUrl = savedStateHandle.get<String>(PENDING_PLAYBACK_DETAILS_URL_KEY)
        val playEpisodeId = savedStateHandle.get<String>(PENDING_PLAYBACK_EPISODE_ID_KEY)
        if (detailsUrl.isNullOrBlank() || playEpisodeId.isNullOrBlank()) return null
        return PendingPlaybackReturn(
            detailsUrl = detailsUrl,
            playEpisodeId = playEpisodeId,
            launchedAtMs = savedStateHandle[PENDING_PLAYBACK_TIME_KEY],
        )
    }

    private fun persistPendingPlaybackReturn() {
        val pending = pendingPlaybackReturn
        savedStateHandle[PENDING_PLAYBACK_TIME_KEY] = pending?.launchedAtMs
        savedStateHandle[PENDING_PLAYBACK_DETAILS_URL_KEY] = pending?.detailsUrl
        savedStateHandle[PENDING_PLAYBACK_EPISODE_ID_KEY] = pending?.playEpisodeId
    }

    fun onWatchedClick() {
        val currentState = _uiState.value
        if (!currentState.isAuthenticated) return
        val currentDetails = currentState.details ?: return
        val currentWatched = currentState.isWatched ?: return
        val playEpisodeId = currentDetails.playEpisodeId ?: return
        if (currentState.isWatchedMutationInFlight) return

        _uiState.update {
            it.copy(
                isWatchedMutationInFlight = true,
                watchedStatusMessageRes = null,
                transientErrorRes = null,
                hasFailedWatchedMark = false,
            ).withWatchedPresentation()
        }

        viewModelScope.launch(ioDispatcher) {
            val targetWatched = !currentWatched
            watchedStateJob?.cancel()
            val effectiveWatched = repository.setEpisodeWatched(
                detailsUrl = currentDetails.detailsUrl,
                playEpisodeId = playEpisodeId,
                targetWatched = targetWatched,
            )
            _uiState.update { state ->
                when {
                    effectiveWatched == null -> {
                        state.copy(
                            isWatchedMutationInFlight = false,
                            watchedStatusMessageRes = R.string.details_watched_update_failed,
                        ).withError(R.string.details_watched_update_failed)
                            .withWatchedPresentation()
                    }

                    else -> {
                        watchedMutationCount++
                        state.copy(
                            isWatched = effectiveWatched,
                            isWatchedMutationInFlight = false,
                            watchedContentVersion = state.watchedContentVersion + 1,
                            watchedStatusMessageRes = if (effectiveWatched) {
                                R.string.details_marked_watched
                            } else {
                                R.string.details_marked_unwatched
                            },
                        ).withWatchedPresentation()
                    }
                }
            }
        }
    }

    fun onFavoriteClick() {
        val currentState = _uiState.value
        if (!currentState.isAuthenticated) return
        val currentDetails = currentState.details ?: return
        val currentFavorite = currentDetails.isFavorite ?: return
        if (currentState.isFavoriteMutationInFlight ||
            currentDetails.favoriteTargetId == null
        ) {
            return
        }

        _uiState.update {
            it.copy(
                isFavoriteMutationInFlight = true,
                favoriteStatusMessageRes = null,
                transientErrorRes = null,
            ).withFavoritePresentation()
        }

        viewModelScope.launch(ioDispatcher) {
            val targetFavorite = !currentFavorite
            when (
                val result = favoritesRepository.setFavorite(
                    currentDetails.detailsUrl,
                    targetFavorite,
                )
            ) {
                FavoriteMutationResult.Updated -> _uiState.update { state ->
                    state.copy(
                        details = state.details?.copy(isFavorite = targetFavorite),
                        isFavoriteMutationInFlight = false,
                        favoriteStatusMessageRes =
                        if (targetFavorite) {
                            R.string.details_added_to_favorites
                        } else {
                            R.string.details_removed_from_favorites
                        },
                        favoriteContentVersion = state.favoriteContentVersion + 1,
                    ).withFavoritePresentation()
                }
                FavoriteMutationResult.NoOp -> _uiState.update { state ->
                    state.copy(
                        details = state.details?.copy(isFavorite = targetFavorite),
                        isFavoriteMutationInFlight = false,
                        favoriteStatusMessageRes = null,
                        favoriteContentVersion = state.favoriteContentVersion + 1,
                    ).withFavoritePresentation()
                }
                is FavoriteMutationResult.RequiresLogin -> {
                    _uiState.update { state ->
                        state.copy(
                            isAuthenticated = false,
                            isFavoriteMutationInFlight = false,
                            favoriteStatusMessageRes = R.string.details_sign_in_required_short,
                        ).withFavoritePresentation().withWatchedPresentation()
                    }
                }
                is FavoriteMutationResult.Error -> _uiState.update { state ->
                    state.copy(
                        isFavoriteMutationInFlight = false,
                        favoriteStatusMessageRes = R.string.details_favorite_update_failed,
                    ).withError(R.string.details_favorite_update_failed)
                        .withFavoritePresentation()
                }
            }
        }
    }

    fun showPlayerError(@StringRes message: Int) {
        _uiState.update { it.withError(message) }
    }

    private suspend fun resolveDetailsUrl(): String? {
        if (seriesPreview == null) return initialUrl
        val restored = withContext(Dispatchers.Main.immediate) {
            savedStateHandle.get<String>("resolvedEpisodeUrl")
        }
        return restored ?: resolveSeriesEpisode()
    }

    private suspend fun resolveSeriesEpisode(): String? {
        val episode = runCatching { repository.resolveSeriesEntryUrl(initialUrl) }.getOrNull()
        currentCoroutineContext().ensureActive()
        if (episode == null) {
            _guideFallback.value = initialUrl
        } else {
            withContext(Dispatchers.Main.immediate) {
                savedStateHandle["resolvedEpisodeUrl"] = episode
            }
        }
        return episode
    }

    private fun needsFeedPreview(): Boolean {
        val details = _uiState.value.details
        return details == null || details === seriesPreview
    }

    private fun loadDetails() {
        val requestToken = ++loadRequestToken
        loadJob?.cancel()
        watchedStateJob?.cancel()
        _uiState.update {
            it.copy(
                isLoading = true,
                errorMessage = null,
                isWatched = null,
                isWatchedStateLoading = false,
                isWatchedMutationInFlight = false,
                watchedStatusMessageRes = null,
                transientErrorRes = null,
            ).withWatchedPresentation()
        }

        val startedAt = TimeSource.Monotonic.markNow()
        loadJob = viewModelScope.launch(ioDispatcher) {
            val detailsUrl = resolveDetailsUrl() ?: return@launch
            if (needsFeedPreview()) {
                val feed = repository.loadFeedPreview(detailsUrl)
                if (loadRequestToken != requestToken) return@launch
                if (feed != null) {
                    _uiState.update { it.copy(details = feed, isPlaybackLoading = true) }
                    startedAt.logStage("feed")
                }
            }
            val mutationsBeforePreview = watchedMutationCount
            val preview = repository.openDetailsPreview(detailsUrl)
            if (loadRequestToken != requestToken) return@launch
            startedAt.logStage("preview")
            when (val result = preview) {
                is DetailsResult.Success -> {
                    _uiState.update {
                        DetailsUiState(
                            isAuthenticated = it.isAuthenticated,
                            isAuthPending = it.isAuthPending,
                            details = favoritesRepository.favoriteChanges.value.applyTo(result.details),
                            isPlaybackLoading = result.details.torrentLinks.isEmpty(),
                            isLoading = result.isStale,
                            showStaleBanner = result.isStale,
                            errorMessage = null,
                        ).withFavoritePresentation().withWatchedPresentation()
                    }
                    val refreshed = if (result.isStale) {
                        refreshStalePreview(detailsUrl, requestToken)
                    } else {
                        null
                    }
                    if (loadRequestToken != requestToken) return@launch
                    val opening = refreshed ?: result
                    val details = opening.details
                    refreshWatchedState(
                        requestToken = requestToken,
                        detailsUrl = details.detailsUrl,
                        playEpisodeId = details.playEpisodeId,
                        watchedOnOpen = opening.watchedOnOpen.takeIf {
                            watchedMutationCount == mutationsBeforePreview
                        },
                    )
                    launch {
                        refreshPlayback(details, requestToken)
                        startedAt.logStage("playback")
                    }
                    launch {
                        refreshMetadata(details, requestToken)
                        startedAt.logStage("metadata")
                    }
                    launch {
                        loadSeriesDescription(details, requestToken)
                    }
                    if (!result.isStale || refreshed != null) {
                        loadMovieMetadata(details, detailsUrl, requestToken)
                    }
                }
                is DetailsResult.Error -> {
                    _uiState.update { state ->
                        if (state.details != null) {
                            state.copy(
                                isLoading = false,
                                isPlaybackLoading = false,
                                showStaleBanner = true,
                                errorMessage = null,
                            )
                        } else {
                            DetailsUiState(
                                isAuthenticated = state.isAuthenticated,
                                isAuthPending = state.isAuthPending,
                                details = null,
                                isLoading = false,
                                showStaleBanner = false,
                                errorMessage = result.message,
                            ).withFavoritePresentation().withWatchedPresentation()
                        }
                    }
                }
            }
        }
    }

    private suspend fun refreshStalePreview(
        detailsUrl: String,
        requestToken: Int,
    ): DetailsResult.Success? {
        val result = repository.refreshOpenDetails(detailsUrl)
        val refreshed = result?.details
        if (loadRequestToken != requestToken) return null
        _uiState.update { state ->
            if (refreshed == null) {
                state.copy(isLoading = false)
            } else {
                state.copy(
                    details = favoritesRepository.favoriteChanges.value.applyTo(refreshed),
                    isLoading = false,
                    isPlaybackLoading = refreshed.torrentLinks.isEmpty(),
                    showStaleBanner = false,
                ).withFavoritePresentation().withWatchedPresentation()
            }
        }
        return result
    }

    private suspend fun loadMovieMetadata(
        details: ReleaseDetails,
        detailsUrl: String,
        requestToken: Int,
    ) {
        if (details.kind != ReleaseKind.MOVIE || _uiState.value.details?.movieMetadata != null) {
            return
        }
        val preview = repository.loadMovieDetailsPreview(detailsUrl) as? DetailsResult.Success
        if (loadRequestToken != requestToken) return
        preview?.details?.movieMetadata?.let { metadata ->
            _uiState.update { state ->
                state.copy(details = state.details?.copy(movieMetadata = metadata))
            }
        }
    }

    private suspend fun refreshPlayback(details: ReleaseDetails, requestToken: Int) {
        val playback = repository.refreshPlayback(details)
        if (requestToken != loadRequestToken) return
        _uiState.update { state ->
            state.copy(
                isPlaybackLoading = false,
                details = state.details?.copy(
                    playEpisodeId = playback.playEpisodeId,
                    torrentLinks = playback.torrentLinks,
                ),
            ).withWatchedPresentation()
        }
        if (details.playEpisodeId == null && playback.playEpisodeId != null) {
            refreshWatchedState(requestToken, details.detailsUrl, playback.playEpisodeId)
        }
    }

    private suspend fun loadSeriesDescription(details: ReleaseDetails, requestToken: Int) {
        if (details.kind != ReleaseKind.SERIES || !details.episodeOverviewRu.isNullOrBlank()) return
        val result = repository.loadSeriesOverview(details.detailsUrl)
        if (requestToken != loadRequestToken || result !is SeriesOverviewResult.Success) return
        val description = result.overview.descriptionRu?.takeIf { it.isNotBlank() }
            ?: result.overview.plotRu?.takeIf { it.isNotBlank() }
        if (description != null) {
            _uiState.update { it.copy(seriesDescription = description) }
        }
    }

    private suspend fun refreshMetadata(details: ReleaseDetails, requestToken: Int) {
        val result = repository.refreshDetailsMetadata(details)
        if (requestToken != loadRequestToken) return
        _uiState.update { state ->
            val metadata = favoritesRepository.favoriteChanges.value.applyTo(result)
            state.copy(
                details = state.details?.copy(
                    seriesStatusRu = metadata.seriesStatusRu,
                    favoriteRevision = metadata.favoriteRevision,
                    favoriteTargetId = metadata.favoriteTargetId,
                    favoriteTargetKind = metadata.favoriteTargetKind,
                    isFavorite = if (state.details.isFavorite == details.isFavorite) {
                        metadata.isFavorite
                    } else {
                        state.details.isFavorite
                    },
                ),
            ).withFavoritePresentation()
        }
    }

    private fun kotlin.time.TimeMark.logStage(stage: String) {
        if (BuildConfig.DEBUG) {
            runCatching {
                Log.d("DetailsTiming", "$stage elapsedMs=${elapsedNow().inWholeMilliseconds}")
            }
        }
    }

    private companion object {

        const val PENDING_PLAYBACK_TIME_KEY = "details.pending_playback_time_ms"
        const val PENDING_PLAYBACK_DETAILS_URL_KEY = "details.pending_playback_details_url"
        const val PENDING_PLAYBACK_EPISODE_ID_KEY = "details.pending_playback_episode_id"
    }

    private fun refreshWatchedState(
        requestToken: Int,
        detailsUrl: String,
        playEpisodeId: String?,
        watchedOnOpen: Boolean? = null,
    ) {
        if (!_uiState.value.isAuthenticated || playEpisodeId == null) {
            _uiState.update { it.copy(isWatchedStateLoading = false).withWatchedPresentation() }
            return
        }

        _uiState.update { it.copy(isWatchedStateLoading = true).withWatchedPresentation() }
        watchedStateJob?.cancel()
        val mutationCountAtStart = watchedMutationCount
        watchedStateJob = viewModelScope.launch(ioDispatcher) {
            val startedAt = TimeSource.Monotonic.markNow()
            val watchedState = watchedOnOpen ?: repository.loadWatchedState(detailsUrl)
            startedAt.logStage("watched")
            if (loadRequestToken != requestToken) return@launch
            if (watchedMutationCount != mutationCountAtStart) return@launch
            _uiState.update {
                it.copy(
                    isWatched = watchedState,
                    isWatchedStateLoading = false,
                ).withWatchedPresentation()
            }
        }
    }

    private fun DetailsUiState.withFavoritePresentation(): DetailsUiState {
        val currentDetails =
            details ?: return copy(favoriteActionLabelRes = 0, isFavoriteActionEnabled = false)
        if (isFavoriteMutationInFlight) {
            return copy(
                favoriteActionLabelRes = R.string.details_saving,
                isFavoriteActionEnabled = false,
            )
        }
        if (!isAuthenticated) {
            return copy(
                favoriteActionLabelRes = R.string.details_sign_in_required_short,
                isFavoriteActionEnabled = false,
            )
        }
        if (currentDetails.favoriteTargetId == null) {
            return copy(
                favoriteActionLabelRes = R.string.details_favorites_unavailable,
                isFavoriteActionEnabled = false,
            )
        }
        return when (currentDetails.isFavorite) {
            true -> copy(
                favoriteActionLabelRes = R.string.details_remove_from_favorites,
                isFavoriteActionEnabled = true,
            )
            false -> copy(
                favoriteActionLabelRes = R.string.details_add_to_favorites,
                isFavoriteActionEnabled = true,
            )
            null -> copy(
                favoriteActionLabelRes = R.string.details_favorites_unavailable,
                isFavoriteActionEnabled = false,
            )
        }
    }

    private fun DetailsUiState.withWatchedPresentation(): DetailsUiState {
        val currentDetails =
            details ?: return copy(watchedActionLabelRes = 0, isWatchedActionEnabled = false)
        if (!isAuthenticated) {
            return copy(
                watchedActionLabelRes = R.string.details_sign_in_required_short,
                isWatchedActionEnabled = false,
            )
        }
        if (currentDetails.playEpisodeId == null) {
            return copy(
                watchedActionLabelRes = R.string.details_watched_status_unavailable,
                isWatchedActionEnabled = false,
            )
        }
        if (isWatchedMutationInFlight) {
            return copy(
                watchedActionLabelRes = R.string.details_saving,
                isWatchedActionEnabled = false,
            )
        }
        if (isWatchedStateLoading) {
            return copy(
                watchedActionLabelRes = R.string.details_checking_status,
                isWatchedActionEnabled = false,
            )
        }
        return when (isWatched) {
            true -> copy(
                watchedActionLabelRes = R.string.details_watched_done,
                isWatchedActionEnabled = true,
            )
            false -> copy(
                watchedActionLabelRes = R.string.details_not_watched_label,
                isWatchedActionEnabled = true,
            )
            null -> copy(
                watchedActionLabelRes = R.string.details_watched_status_unavailable,
                isWatchedActionEnabled = false,
            )
        }
    }
}
