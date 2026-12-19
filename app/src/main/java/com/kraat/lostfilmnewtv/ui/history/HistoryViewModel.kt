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
import java.util.concurrent.atomic.AtomicLong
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
    private val authLock = Any()
    private var isAuthenticated: Boolean? = null
    private val stateGeneration = AtomicLong(0)
    val uiState = state.asStateFlow()
    private val filter = MutableStateFlow(preferencesStore.readHistoryFilter())
    val selectedFilter = filter.asStateFlow()
    private var loadJob: Job? = null

    private var watchedChangesJob: Job? = null
    private var filterWriteJob: Job? = null

    fun setAuthenticated(authenticated: Boolean) {
        if (!authenticated) {
            synchronized(authLock) {
                isAuthenticated = false
                stateGeneration.incrementAndGet()
                loadJob?.cancel()
                watchedChangesJob?.cancel()
                watchedChangesJob = null
                state.value = HistoryState.SignIn
            }
        } else {
            synchronized(authLock) { isAuthenticated = true }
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
        filterWriteJob?.cancel()
        filterWriteJob = viewModelScope.launch(ioDispatcher) {
            preferencesStore.writeHistoryFilter(selected)
        }
        load()
    }

    fun load() = fetch(showLoading = true)

    private fun fetch(showLoading: Boolean) = synchronized(authLock) {
        if (isAuthenticated == false) return@synchronized
        val requestedGeneration = stateGeneration.incrementAndGet()
        loadJob?.cancel()
        if (showLoading) state.value = HistoryState.Loading
        val requestedFilter = filter.value
        loadJob = viewModelScope.launch(ioDispatcher) {
            val result = try {
                HistoryState.Loaded(repository.loadWatchHistory(requestedFilter))
            } catch (_: IOException) {
                if (!showLoading && state.value is HistoryState.Loaded) return@launch
                HistoryState.Error
            }
            ensureActive()
            publishStateIfCurrent(requestedGeneration, result)
        }
    }

    private fun publishStateIfCurrent(generation: Long, newState: HistoryState) {
        while (true) {
            val current = state.value
            // Выход до проверки меняет поколение, после проверки — ожидаемое состояние CAS.
            if (stateGeneration.get() != generation) return
            if (current == newState || state.compareAndSet(current, newState)) return
        }
    }
}
