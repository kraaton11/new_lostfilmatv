package com.kraat.lostfilmnewtv.ui.home

import androidx.lifecycle.SavedStateHandle
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import java.util.Collections
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.Mockito.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class HomeInteractionCoordinatorTest {
    @Test
    fun focusUsesVisibleIndexAndResolvesStaleIndexByUrl() = runTest {
        val first = homeSummary("first", isWatched = true)
        val second = homeSummary("second")
        val state = MutableStateFlow(
            HomeUiState(
                items = listOf(first, second),
            ).copy(newReleaseFilter = ReleaseWatchFilter.Unwatched),
        )
        val saved = SavedStateHandle()
        val tracker = HomeFocusTracker(state.value, saved)
        val coordinator = HomeInteractionCoordinator(
            preferencesStore = mock(PlaybackPreferencesStore::class.java),
            scope = backgroundScope,
            uiState = state,
            resolveSelection = { it },
            focusTracker = tracker,
            isStarted = { false },
            loadFavorites = {},
            restartFavorites = { it },
            onEndReached = {},
        )
        coordinator.onItemFocused(second.detailsUrl, 1)
        assertEquals(0, saved.get<Int>(FOCUS_INDEX_KEY))
        coordinator.onItemWatchedStateChanged(first.detailsUrl, false)
        coordinator.onItemFocused(second.detailsUrl, 0)
        assertEquals(1, saved.get<Int>(FOCUS_INDEX_KEY))
        assertEquals(
            second,
            state.value.withResolvedHomeSelection(tracker.state.value).selectedItem,
        )
    }

    @Test
    fun rapidReleaseFilterChanges_writeLatestSelectionLast() = runTest {
        val store = mock(PlaybackPreferencesStore::class.java)
        val writes = Collections.synchronizedList(mutableListOf<ReleaseWatchFilter>())
        val recordWrite = Mockito.doAnswer { invocation ->
            writes += invocation.getArgument<ReleaseWatchFilter>(1)
            Result.success(Unit)
        }
        recordWrite.`when`(store).writeReleaseFilter(
            HomeFeedMode.AllNew,
            ReleaseWatchFilter.Unwatched,
        )
        recordWrite.`when`(store).writeReleaseFilter(
            HomeFeedMode.AllNew,
            ReleaseWatchFilter.Watched,
        )
        val dispatcher = OrderedQueueDispatcher()
        val state = MutableStateFlow(HomeUiState())
        val coordinator = HomeInteractionCoordinator(
            preferencesStore = store,
            scope = backgroundScope,
            ioDispatcher = dispatcher,
            uiState = state,
            resolveSelection = { it },
            focusTracker = HomeFocusTracker(
                initialUiState = state.value,
                savedStateHandle = SavedStateHandle(),
            ),
            isStarted = { false },
            loadFavorites = {},
            restartFavorites = { it },
            onEndReached = {},
        )

        coordinator.onReleaseFilterSelected(ReleaseWatchFilter.Favorites)
        coordinator.onReleaseFilterSelected(ReleaseWatchFilter.Unwatched)
        coordinator.onReleaseFilterSelected(ReleaseWatchFilter.Watched)
        dispatcher.runInReverseOrder()

        assertEquals(listOf(ReleaseWatchFilter.Watched), writes)
    }
}

private class OrderedQueueDispatcher : CoroutineDispatcher() {
    private val queue = ArrayDeque<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        queue.addLast(block)
    }

    fun runInReverseOrder() {
        while (queue.isNotEmpty()) queue.removeLast().run()
    }
}
