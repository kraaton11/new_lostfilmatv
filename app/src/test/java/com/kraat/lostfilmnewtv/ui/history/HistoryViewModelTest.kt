package com.kraat.lostfilmnewtv.ui.history

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.data.model.FavoriteMutationResult
import com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.WatchHistoryEntry
import com.kraat.lostfilmnewtv.data.model.WatchHistoryFilter
import com.kraat.lostfilmnewtv.data.repository.DetailsResult
import com.kraat.lostfilmnewtv.data.repository.EpisodeWatchedChange
import com.kraat.lostfilmnewtv.data.repository.RepositoryFake
import com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import java.io.IOException
import java.util.Collections
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class HistoryViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Test
    @OptIn(kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi::class)
    fun auditSignOutBetweenGenerationAndStateRead() = runTest(dispatcher) {
        var armed = false
        val repo = FakeHistoryRepository {
            armed = true
            listOf(historyEntry("Old account"))
        }
        val vm = HistoryViewModel(repo, createStore(), dispatcher)
        val field = vm.javaClass.getDeclaredField("state").apply { isAccessible = true }

        @Suppress("UNCHECKED_CAST")
        val original = field.get(vm) as MutableStateFlow<HistoryState>
        // The delegate keeps the same flow, inserting a logout before a single read.
        val hooked = object : MutableStateFlow<HistoryState> by original {
            override var value: HistoryState
                get() {
                    if (armed) {
                        armed = false
                        vm.setAuthenticated(false)
                    }
                    return original.value
                }
                set(v) {
                    original.value = v
                }
        }
        field.set(vm, hooked)
        vm.setAuthenticated(true)
        advanceUntilIdle()
        assertEquals(false, armed)
        assertEquals(HistoryState.SignIn, vm.uiState.value)
    }

    @Test
    fun silentRefreshFailure_keepsLoadedEntries() = runTest(dispatcher) {
        val entries = listOf(historyEntry("Первый сериал"))
        var attempts = 0
        val repository = FakeHistoryRepository { filter ->
            attempts += 1
            if (attempts == 1) {
                entries
            } else {
                throw IOException("offline")
            }
        }
        val viewModel = HistoryViewModel(repository, createStore(), dispatcher)

        viewModel.setAuthenticated(true)
        advanceUntilIdle()
        assertEquals(HistoryState.Loaded(entries), viewModel.uiState.value)

        repository.watchedChanges.tryEmit(
            EpisodeWatchedChange(detailsUrl = entries.first().seriesUrl, isWatched = true),
        )
        advanceUntilIdle()

        assertEquals(2, attempts)
        assertEquals(HistoryState.Loaded(entries), viewModel.uiState.value)
        viewModel.setAuthenticated(false)
    }

    @Test
    fun initialLoadFailure_showsError() = runTest(dispatcher) {
        val repository = FakeHistoryRepository {
            throw IOException("offline")
        }
        val viewModel = HistoryViewModel(repository, createStore(), dispatcher)

        viewModel.setAuthenticated(true)
        advanceUntilIdle()

        assertEquals(HistoryState.Error, viewModel.uiState.value)
        viewModel.setAuthenticated(false)
    }

    @Test
    fun staleSilentRefresh_doesNotOverwriteSignInAfterAuthCleared() = runTest(dispatcher) {
        lateinit var viewModel: HistoryViewModel
        var onEntriesCompared: (() -> Unit)? = null
        val firstEntries = object : AbstractList<WatchHistoryEntry>() {
            override val size: Int = 1
            override fun get(index: Int) = historyEntry("Первый сериал")
            override fun equals(other: Any?): Boolean {
                onEntriesCompared?.invoke()
                return super.equals(other)
            }
            override fun hashCode(): Int = super.hashCode()
        }
        var attempts = 0
        val repository = FakeHistoryRepository {
            attempts += 1
            if (attempts == 1) firstEntries else listOf(historyEntry("Второй сериал"))
        }
        viewModel = HistoryViewModel(repository, createStore(), dispatcher)
        viewModel.setAuthenticated(true)
        advanceUntilIdle()
        assertEquals(HistoryState.Loaded(firstEntries), viewModel.uiState.value)

        onEntriesCompared = { viewModel.setAuthenticated(false) }
        repository.watchedChanges.tryEmit(
            EpisodeWatchedChange(detailsUrl = "/series/1", isWatched = true),
        )
        advanceUntilIdle()

        assertEquals(HistoryState.SignIn, viewModel.uiState.value)
    }

    @Test
    fun loadAfterSignOut_doesNotOverwriteSignIn() = runTest(dispatcher) {
        var attempts = 0
        val repository = FakeHistoryRepository {
            attempts += 1
            listOf(historyEntry("Первый сериал"))
        }
        val viewModel = HistoryViewModel(repository, createStore(), dispatcher)
        viewModel.setAuthenticated(true)
        advanceUntilIdle()
        assertEquals(1, attempts)

        viewModel.setAuthenticated(false)
        viewModel.load()
        advanceUntilIdle()

        assertEquals(HistoryState.SignIn, viewModel.uiState.value)
        assertEquals(1, attempts)
    }

    @Test
    fun rapidFilterChanges_writeLatestSelectionLast() = runTest {
        val store = mock(PlaybackPreferencesStore::class.java)
        `when`(store.readHistoryFilter()).thenReturn(WatchHistoryFilter.All)
        val writes = Collections.synchronizedList(mutableListOf<WatchHistoryFilter>())
        val recordWrite = Mockito.doAnswer { invocation ->
            writes += invocation.getArgument<WatchHistoryFilter>(0)
            Result.success(Unit)
        }
        recordWrite.`when`(store).writeHistoryFilter(WatchHistoryFilter.Ongoing)
        recordWrite.`when`(store).writeHistoryFilter(WatchHistoryFilter.Completed)
        val dispatcher = OrderedQueueDispatcher()
        val repository = FakeHistoryRepository { emptyList() }
        val viewModel = HistoryViewModel(repository, store, dispatcher)

        viewModel.selectFilter(WatchHistoryFilter.Ongoing)
        viewModel.selectFilter(WatchHistoryFilter.Completed)
        dispatcher.runInReverseOrder()

        assertEquals(listOf(WatchHistoryFilter.Completed), writes)
    }

    private fun createStore(): PlaybackPreferencesStore {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "history-view-model-test-${System.nanoTime()}"
        context.deleteSharedPreferences(prefsName)
        return PlaybackPreferencesStore(context, prefsName)
    }
}

internal fun historyEntry(
    titleRu: String,
    seriesUrl: String = "/series/${titleRu.hashCode()}",
    watchedCount: Int = 1,
    totalCount: Int = 10,
) = WatchHistoryEntry(
    titleRu = titleRu,
    titleEn = "",
    posterUrl = null,
    seriesUrl = seriesUrl,
    watchedCount = watchedCount,
    totalCount = totalCount,
)

internal class FakeHistoryRepository(
    private val historyHandler: suspend (WatchHistoryFilter) -> List<WatchHistoryEntry>,
) : RepositoryFake() {
    val watchedChanges = MutableSharedFlow<EpisodeWatchedChange>(extraBufferCapacity = 4)

    override suspend fun loadWatchHistory(filter: WatchHistoryFilter): List<WatchHistoryEntry> =
        historyHandler(filter)

    override fun observeEpisodeWatchedChanges(): Flow<EpisodeWatchedChange> = watchedChanges

    override suspend fun loadPage(pageNumber: Int): PageState = error("Unexpected loadPage call")

    override suspend fun loadDetails(detailsUrl: String): DetailsResult =
        error("Unexpected loadDetails call")

    override suspend fun loadSeriesGuide(detailsUrl: String): SeriesGuideResult =
        error("Unexpected loadSeriesGuide call")

    override suspend fun loadWatchedState(detailsUrl: String): Boolean? = null

    override suspend fun setEpisodeWatched(
        detailsUrl: String,
        playEpisodeId: String,
        targetWatched: Boolean,
    ): Boolean? = null

    override fun observeFavoriteReleases(
        pageNumber: Int,
        filter: ReleaseWatchFilter,
        latestOnly: Boolean,
    ): Flow<FavoriteReleasesResult> = error("Unexpected observeFavoriteReleases call")

    override suspend fun setFavorite(
        detailsUrl: String,
        targetFavorite: Boolean,
    ): FavoriteMutationResult = error("Unexpected setFavorite call")

    override suspend fun invalidateCache() = Unit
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
