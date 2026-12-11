package com.kraat.lostfilmnewtv.ui.details

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.auth.AuthRepositoryContract
import com.kraat.lostfilmnewtv.data.model.FavoriteMutationResult
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.repository.DetailsResult
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.di.IoDispatcher
import com.kraat.lostfilmnewtv.navigation.AppDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class DetailsViewModel @Inject constructor(
    private val repository: LostFilmRepository,
    private val favoritesRepository: FavoritesRepository,
    private val authRepository: AuthRepositoryContract,
    private val savedStateHandle: SavedStateHandle,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DetailsUiState())
    val uiState: StateFlow<DetailsUiState> = _uiState.asStateFlow()

    private var started = false
    private var loadRequestToken = 0
    private var loadJob: Job? = null
    private var watchedStateJob: Job? = null
    private var watchedMutationCount = 0

    fun onStart() {
        if (started) return
        started = true
        viewModelScope.launch(ioDispatcher) {
            authRepository.observeAuthState().collect { state ->
                onAuthenticationChanged(state.isAuthenticated)
            }
        }
        loadDetails()
    }

    private fun onAuthenticationChanged(isAuthenticated: Boolean) {
        val authStateChanged = _uiState.value.isAuthenticated != isAuthenticated
        if (!authStateChanged) return
        if (!isAuthenticated) watchedStateJob?.cancel()
        _uiState.update {
            it.copy(
                isAuthenticated = isAuthenticated,
                isWatchedStateLoading = isAuthenticated && it.isWatchedStateLoading,
            ).withFavoritePresentation().withWatchedPresentation()
        }

        val needsFavoriteRefresh = isAuthenticated &&
            _uiState.value.details?.let { details ->
                details.kind == ReleaseKind.SERIES &&
                    (details.favoriteTargetId == null || details.isFavorite == null)
            } == true
        val needsWatchedRefresh = isAuthenticated && _uiState.value.details?.playEpisodeId != null

        if (needsFavoriteRefresh) {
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

    suspend fun markEpisodeWatched(detailsUrl: String, playEpisodeId: String): Boolean {
        if (repository.setEpisodeWatched(detailsUrl, playEpisodeId, targetWatched = true) != true) {
            return false
        }

        val details = _uiState.value.details
        if (details?.detailsUrl == detailsUrl && details.playEpisodeId == playEpisodeId) {
            watchedMutationCount++
            watchedStateJob?.cancel()
            _uiState.update {
                it.copy(isWatched = true, isWatchedStateLoading = false).withWatchedPresentation()
            }
        }
        return true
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
                        ).withWatchedPresentation()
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
                    ).withFavoritePresentation()
                }
            }
        }
    }

    private fun loadDetails() {
        val detailsUrl = savedStateHandle.get<String>(
            AppDestination.Details.DETAILS_URL_ARG,
        ).orEmpty()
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
            ).withWatchedPresentation()
        }

        loadJob = viewModelScope.launch(ioDispatcher) {
            when (val result = repository.loadDetailsPreview(detailsUrl)) {
                is DetailsResult.Success -> {
                    if (loadRequestToken != requestToken) return@launch
                    _uiState.update {
                        DetailsUiState(
                            isAuthenticated = it.isAuthenticated,
                            details = result.details,
                            isLoading = false,
                            showStaleBanner = result.isStale,
                            errorMessage = null,
                        ).withFavoritePresentation().withWatchedPresentation()
                    }
                    refreshWatchedState(
                        requestToken = requestToken,
                        detailsUrl = result.details.detailsUrl,
                        playEpisodeId = result.details.playEpisodeId,
                    )
                    when (val enrichedResult = repository.refreshDetailsExtras(result.details)) {
                        is DetailsResult.Success -> {
                            if (loadRequestToken != requestToken) return@launch
                            _uiState.update { state ->
                                state.copy(
                                    details = enrichedResult.details,
                                    showStaleBanner = enrichedResult.isStale,
                                ).withFavoritePresentation().withWatchedPresentation()
                            }
                        }
                        is DetailsResult.Error -> Unit
                    }
                    if (result.details.kind == ReleaseKind.MOVIE &&
                        _uiState.value.details?.movieMetadata == null
                    ) {
                        val preview = repository.loadMovieDetailsPreview(
                            detailsUrl,
                        ) as? DetailsResult.Success
                        if (loadRequestToken != requestToken) return@launch
                        preview?.details?.movieMetadata?.let { metadata ->
                            _uiState.update { state ->
                                state.copy(details = state.details?.copy(movieMetadata = metadata))
                            }
                        }
                    }
                }
                is DetailsResult.Error -> {
                    if (loadRequestToken != requestToken) return@launch
                    _uiState.update {
                        DetailsUiState(
                            isAuthenticated = it.isAuthenticated,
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

    private companion object {
        const val TAG = "DetailsViewModel"
    }

    private fun refreshWatchedState(
        requestToken: Int,
        detailsUrl: String,
        playEpisodeId: String?,
    ) {
        if (!_uiState.value.isAuthenticated || playEpisodeId == null) {
            _uiState.update { it.copy(isWatchedStateLoading = false).withWatchedPresentation() }
            return
        }

        _uiState.update { it.copy(isWatchedStateLoading = true).withWatchedPresentation() }
        watchedStateJob?.cancel()
        val mutationCountAtStart = watchedMutationCount
        watchedStateJob = viewModelScope.launch(ioDispatcher) {
            val watchedState = repository.loadWatchedState(detailsUrl)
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
        if (currentDetails.favoriteTargetId ==
            null
        ) {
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
        if (currentDetails.playEpisodeId ==
            null
        ) {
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
