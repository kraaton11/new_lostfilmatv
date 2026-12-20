package com.kraat.lostfilmnewtv.ui.home

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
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
        val context = ApplicationProvider.getApplicationContext<Context>()
        val coordinator = HomeInteractionCoordinator(
            strings = AppStrings(context),
            favoritesRepository = mock(FavoritesRepository::class.java),
            preferencesStore = store,
            scope = backgroundScope,
            ioDispatcher = dispatcher,
            uiState = state,
            resolveSelection = { it },
            focusTracker = HomeFocusTracker(
                initialUiState = state.value,
                savedStateHandle = SavedStateHandle(),
                scope = backgroundScope,
                dispatcher = dispatcher,
            ),
            focusedItemKey = { null },
            clock = { 0L },
            isStarted = { false },
            loadFavorites = {},
            restartFavorites = { it },
            onEndReached = {},
        )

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
