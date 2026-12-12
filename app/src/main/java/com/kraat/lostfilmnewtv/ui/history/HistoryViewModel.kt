package com.kraat.lostfilmnewtv.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kraat.lostfilmnewtv.data.model.WatchHistoryEntry
import com.kraat.lostfilmnewtv.data.model.WatchHistoryFilter
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.di.IoDispatcher
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal sealed interface HistoryState {
    data object SignIn : HistoryState
    data object Loading : HistoryState
    data object Error : HistoryState
    data class Loaded(val entries: List<WatchHistoryEntry>) : HistoryState
}

@HiltViewModel
internal class HistoryViewModel @Inject constructor(
    private val repository: LostFilmRepository,
    private val preferencesStore: PlaybackPreferencesStore,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val state = MutableStateFlow<HistoryState>(HistoryState.Loading)
    val uiState = state.asStateFlow()
    private val filter = MutableStateFlow(preferencesStore.readHistoryFilter())
    val selectedFilter = filter.asStateFlow()
    private var loadJob: Job? = null

    private var watchedChangesJob: Job? = null

    fun setAuthenticated(authenticated: Boolean) {
        if (!authenticated) {
            loadJob?.cancel()
            watchedChangesJob?.cancel()
            watchedChangesJob = null
            state.value = HistoryState.SignIn
        } else {
            fetch(showLoading = state.value !is HistoryState.Loaded)
            if (watchedChangesJob?.isActive != true) {
                watchedChangesJob = viewModelScope.launch(ioDispatcher) {
                    repository.observeEpisodeWatchedChanges().collect {
                        // Агрегированные счётчики точечно не пересчитать — тихая перезагрузка.
                        fetch(showLoading = false)
                    }
                }
            }
        }
    }

    fun selectFilter(selected: WatchHistoryFilter) {
        if (selected == filter.value) return
        filter.value = selected
        viewModelScope.launch(ioDispatcher) {
            preferencesStore.writeHistoryFilter(selected)
        }
        load()
    }

    fun load() = fetch(showLoading = true)

    private fun fetch(showLoading: Boolean) {
        loadJob?.cancel()
        if (showLoading) state.value = HistoryState.Loading
        val requestedFilter = filter.value
        loadJob = viewModelScope.launch {
            val result = try {
                HistoryState.Loaded(repository.loadWatchHistory(requestedFilter))
            } catch (_: IOException) {
                HistoryState.Error
            }
            ensureActive()
            state.value = result
        }
    }
}
