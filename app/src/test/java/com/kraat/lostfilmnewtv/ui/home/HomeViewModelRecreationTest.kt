package com.kraat.lostfilmnewtv.ui.home

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.data.model.WatchHistoryFilter
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.ui.history.HistoryViewModel
import com.kraat.lostfilmnewtv.ui.schedule.ScheduleViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class HomeViewModelRecreationTest {
    private val dispatcher = StandardTestDispatcher()

    @Test
    fun recreatedHistory_usesSavedFilterForInitialLoad() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "history-filter-restart-test"
        val repository = FakeHomeLostFilmRepository()
        val store = PlaybackPreferencesStore(context, prefsName)
        kotlinx.coroutines.runBlocking { store.awaitInitialRead() }
        val viewModel = HistoryViewModel(repository, store, kotlinx.coroutines.Dispatchers.IO)
        viewModel.selectFilter(WatchHistoryFilter.Ongoing)
        awaitRealStoreValue { store.readHistoryFilter() == WatchHistoryFilter.Ongoing }
        shadowOf(Looper.getMainLooper()).idle()

        val restarted = HistoryViewModel(repository, PlaybackPreferencesStore(context, prefsName))
        restarted.setAuthenticated(true)
        shadowOf(Looper.getMainLooper()).idle()
        awaitRealStoreValue { repository.historyRequests.size >= 2 }

        assertEquals(WatchHistoryFilter.Ongoing, restarted.selectedFilter.value)
        assertEquals(
            listOf(WatchHistoryFilter.Ongoing, WatchHistoryFilter.Ongoing),
            repository.historyRequests,
        )
    }

    @Test
    fun recreatedSchedule_usesSavedFilterForInitialLoad() = runTest(dispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "schedule-filter-restart-test"
        val repository = FakeHomeLostFilmRepository()
        val scheduleStore = PlaybackPreferencesStore(context, prefsName)
        val viewModel = ScheduleViewModel(repository, scheduleStore, dispatcher)
        viewModel.onModeSelected(true)
        advanceUntilIdle()
        awaitStoreValue { scheduleStore.readScheduleFavoritesOnly() }

        val restarted =
            ScheduleViewModel(repository, PlaybackPreferencesStore(context, prefsName), dispatcher)
        restarted.onStart()
        advanceUntilIdle()

        assertTrue(restarted.uiState.value.favoritesOnly)
        assertEquals(listOf(true, true), repository.scheduleRequests)
    }
}
