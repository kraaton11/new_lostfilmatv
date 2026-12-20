package com.kraat.lostfilmnewtv.ui.schedule

import android.util.LruCache
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ScheduleItem
import com.kraat.lostfilmnewtv.data.repository.DetailsResult
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.data.repository.ScheduleResult
import com.kraat.lostfilmnewtv.data.repository.SeriesOverviewResult
import com.kraat.lostfilmnewtv.di.IoDispatcher
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PREVIEW_DELAY_MS = 120L

@HiltViewModel
class ScheduleViewModel @Inject constructor(
    private val repository: LostFilmRepository,
    private val preferencesStore: PlaybackPreferencesStore,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        ScheduleUiState(
            isLoading = true,
            favoritesOnly = preferencesStore.readScheduleFavoritesOnly(),
        ),
    )
    val uiState: StateFlow<ScheduleUiState> = _uiState.asStateFlow()

    private var started = false
    private var loadJob: Job? = null
    private var modeWriteJob: Job? = null

    private val previews = LruCache<String, SchedulePreview>(40)

    suspend fun loadPreview(item: ScheduleItem): SchedulePreview? {
        val url = item.targetUrl
        val key = url.substringBefore("/season_")
        previews.get(key)?.let { return it }
        delay(PREVIEW_DELAY_MS)
        val preview = withContext(ioDispatcher) {
            if (item.kind == ReleaseKind.MOVIE) {
                val result = repository.loadMovieDetailsPreview(url)
                (result as? DetailsResult.Success)?.details?.toSchedulePreview()
            } else {
                val result = repository.loadSeriesOverview(url)
                (result as? SeriesOverviewResult.Success)?.overview?.toSchedulePreview()
            }
        }
        return preview?.also { previews.put(key, it) }
    }

    fun onStart() {
        if (started) return
        started = true
        load()
    }

    fun onRetry() {
        load()
    }

    fun onModeSelected(favoritesOnly: Boolean) {
        if (_uiState.value.favoritesOnly == favoritesOnly) return
        modeWriteJob?.cancel()
        modeWriteJob = viewModelScope.launch(ioDispatcher) {
            preferencesStore.writeScheduleFavoritesOnly(favoritesOnly)
        }
        load(favoritesOnly)
    }

    private fun load(favoritesOnly: Boolean = _uiState.value.favoritesOnly) {
        loadJob?.cancel()
        _uiState.update { state ->
            state.copy(
                favoritesOnly = favoritesOnly,
                isLoading = true,
                schedule = state.schedule.takeIf { state.favoritesOnly == favoritesOnly },
                errorMessage = null,
            )
        }
        loadJob = viewModelScope.launch(ioDispatcher) {
            val result = repository.loadSchedule(favoritesOnly)
            ensureActive()
            when (result) {
                is ScheduleResult.Success -> {
                    _uiState.update {
                        if (it.favoritesOnly != favoritesOnly) return@update it
                        it.copy(
                            isLoading = false,
                            schedule = result.schedule,
                            errorMessage = null,
                        )
                    }
                }
                is ScheduleResult.Error -> {
                    _uiState.update {
                        if (it.favoritesOnly != favoritesOnly) return@update it
                        it.copy(
                            isLoading = false,
                            errorMessage = result.message,
                        )
                    }
                }
            }
        }
    }
}
