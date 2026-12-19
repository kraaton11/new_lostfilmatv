package com.kraat.lostfilmnewtv.ui.home

import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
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
class HomeCatalogLoaderTest {
    @Test
    fun rapidCatalogSelectionChanges_writeLatestSelectionLast() = runTest {
        val store = mock(PlaybackPreferencesStore::class.java)
        val writes = Collections.synchronizedList(mutableListOf<CatalogSort>())
        val recordWrite = Mockito.doAnswer { invocation ->
            writes += invocation.getArgument<CatalogSort>(1)
            Result.success(Unit)
        }
        recordWrite.`when`(store).writeCatalogSelection(
            HomeFeedMode.Movies,
            CatalogSort.Rating,
            SeriesStatus.All,
        )
        recordWrite.`when`(store).writeCatalogSelection(
            HomeFeedMode.Movies,
            CatalogSort.CompletionDate,
            SeriesStatus.All,
        )
        val dispatcher = CatalogOrderedQueueDispatcher()
        val state = MutableStateFlow(
            HomeUiState(
                selectedMode = HomeFeedMode.Movies,
                availableModes = listOf(HomeFeedMode.AllNew, HomeFeedMode.Movies),
            ),
        )
        val loader = HomeCatalogLoader(
            repository = FakeHomeLostFilmRepository(),
            preferencesStore = store,
            scope = backgroundScope,
            ioDispatcher = dispatcher,
            uiState = state,
            resolveSelection = { it },
            currentFavoritesRequestToken = { 0L },
            nextFavoritesRequestToken = { 1L },
        )

        loader.restartCatalog(HomeFeedMode.Movies, CatalogSort.Rating, SeriesStatus.All)
        loader.restartCatalog(HomeFeedMode.Movies, CatalogSort.CompletionDate, SeriesStatus.All)
        dispatcher.runInReverseOrder()

        assertEquals(listOf(CatalogSort.CompletionDate), writes)
    }
}

private class CatalogOrderedQueueDispatcher : CoroutineDispatcher() {
    private val queue = ArrayDeque<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        queue.addLast(block)
    }

    fun runInReverseOrder() {
        while (queue.isNotEmpty()) queue.removeLast().run()
    }
}
