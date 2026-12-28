package com.kraat.lostfilmnewtv.ui.guide

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kraat.lostfilmnewtv.data.model.SPECIAL_EPISODES_SEASON_NUMBER
import com.kraat.lostfilmnewtv.data.model.SeriesGuideSeason
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult
import com.kraat.lostfilmnewtv.di.IoDispatcher
import com.kraat.lostfilmnewtv.navigation.AppDestination
import com.kraat.lostfilmnewtv.playback.releasePath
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
class SeriesGuideViewModel @Inject constructor(
    private val repository: LostFilmRepository,
    private val savedStateHandle: SavedStateHandle,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SeriesGuideUiState(isLoading = true))
    val uiState: StateFlow<SeriesGuideUiState> = _uiState.asStateFlow()

    private var started = false
    private var loadRequestToken = 0
    private var loadJob: Job? = null

    fun onStart() {
        if (started) return
        started = true
        loadGuide()
        viewModelScope.launch(ioDispatcher) {
            repository.observeEpisodeWatchedChanges().collect { change ->
                applyWatchedChange(change.detailsUrl, change.playEpisodeId, change.isWatched)
            }
        }
    }

    fun onRetry() = loadGuide()

    private fun applyWatchedChange(detailsUrl: String, playEpisodeId: String?, isWatched: Boolean) {
        _uiState.update { state ->
            if (state.seasons.isEmpty()) {
                state
            } else {
                state.copy(
                    seasons = state.seasons.map { season ->
                        season.copy(
                            episodes = season.episodes.map { episode ->
                                val matches = episode.detailsUrl == detailsUrl &&
                                    (playEpisodeId == null || episode.episodeId == playEpisodeId)
                                if (matches) episode.copy(isWatched = isWatched) else episode
                            },
                        )
                    },
                )
            }
        }
    }

    fun onSeasonSelected(index: Int) {
        _uiState.update { it.copy(selectedSeasonIndex = index) }
    }

    private fun loadGuide() {
        val detailsUrl = savedStateHandle.get<String>(
            AppDestination.SeriesGuide.DETAILS_URL_ARG,
        ).orEmpty()
        val requestToken = ++loadRequestToken
        loadJob?.cancel()
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }

        loadJob = viewModelScope.launch(ioDispatcher) {
            when (val result = repository.loadSeriesGuide(detailsUrl)) {
                is SeriesGuideResult.Success -> {
                    if (loadRequestToken != requestToken) return@launch
                    val guide = result.guide
                    val seasons = guide.seasons
                        .sortedWith(
                            compareBy<SeriesGuideSeason> {
                                it.seasonNumber ==
                                    SPECIAL_EPISODES_SEASON_NUMBER
                            }
                                .thenBy { it.seasonNumber },
                        )
                        .map { season ->
                            season.copy(episodes = season.episodes.sortedBy { it.episodeNumber })
                        }
                    val path = releasePath(guide.selectedEpisodeDetailsUrl ?: detailsUrl)
                    val current = seasons.firstNotNullOfOrNull { season ->
                        season.episodes.firstOrNull { releasePath(it.detailsUrl) == path }
                    }
                    val index = seasons.indexOfFirst {
                        it.seasonNumber == current?.seasonNumber
                    }
                    _uiState.value = SeriesGuideUiState(
                        title = guide.seriesTitleRu,
                        posterUrl = guide.posterUrl,
                        seasons = seasons,
                        selectedSeasonIndex = index.coerceAtLeast(0),
                        selectedEpisodeDetailsUrl = current?.detailsUrl,
                    )
                }
                is SeriesGuideResult.Error -> {
                    if (loadRequestToken != requestToken) return@launch
                    _uiState.update { it.copy(isLoading = false, errorMessage = result.message) }
                }
            }
        }
    }
}
