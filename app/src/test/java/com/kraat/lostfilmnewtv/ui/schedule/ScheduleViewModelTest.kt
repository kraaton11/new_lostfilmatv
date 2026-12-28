package com.kraat.lostfilmnewtv.ui.schedule

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ScheduleDay
import com.kraat.lostfilmnewtv.data.model.ScheduleItem
import com.kraat.lostfilmnewtv.data.model.ScheduleMonth
import com.kraat.lostfilmnewtv.data.model.SeriesOverview
import com.kraat.lostfilmnewtv.data.repository.DetailsResult
import com.kraat.lostfilmnewtv.data.repository.RepositoryFake
import com.kraat.lostfilmnewtv.data.repository.ScheduleResult
import com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult
import com.kraat.lostfilmnewtv.data.repository.SeriesOverviewResult
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import java.time.LocalDate
import java.util.Collections
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
class ScheduleViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Test
    fun previewOmitsMissingRating() {
        val overview = SeriesOverview("/series/Test/", "Тест", imdbRating = "0")
        assertEquals("", overview.toSchedulePreview().facts)
    }

    @Test
    fun previewReusesSeriesMetadataAcrossEpisodes() = runTest(dispatcher) {
        var calls = 0
        val repository = object : FakeScheduleRepository({ error("Unexpected schedule") }) {
            override suspend fun loadSeriesOverview(detailsUrl: String): SeriesOverviewResult {
                calls++
                return SeriesOverviewResult.Success(
                    SeriesOverview(
                        seriesUrl = "/series/Test/",
                        titleRu = "Тест",
                        premiereDateRu = "26 июля 2019",
                        channelCountryRu = "Канал (США)",
                        imdbRating = "8.6",
                        genresRu = "Драма",
                    ),
                )
            }
        }
        val model = ScheduleViewModel(repository, createStore(), dispatcher)
        val url = "/series/Test/season_1/episode_1/"
        val first = ScheduleItem("Тест", "1х01", url, ReleaseKind.SERIES)
        val preview = model.loadPreview(first)
        assertEquals("IMDb 8.6  •  2019  •  США", preview?.facts)
        assertEquals("Драма", preview?.genres)
        val next = first.copy(targetUrl = url.replace("season_1", "season_2"))
        assertEquals(preview, model.loadPreview(next))
        assertEquals(1, calls)
    }

    @Test
    fun onStart_loadsSchedule_success() = runTest(dispatcher) {
        val schedule = schedule("Декабрь 2026")
        val repository = FakeScheduleRepository { favoritesOnly ->
            ScheduleResult.Success(schedule)
        }
        val viewModel = createViewModel(repository)

        viewModel.onStart()
        advanceUntilIdle()

        assertEquals(listOf(false), repository.requests)
        assertEquals(schedule, viewModel.uiState.value.schedule)
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun onStart_restoredFavoritesOnly_loadsFavoritesSchedule() = runTest(dispatcher) {
        val schedule = schedule("Декабрь 2026")
        val repository = FakeScheduleRepository { ScheduleResult.Success(schedule) }
        val store = createStore()
        runBlocking {
            store.awaitInitialRead()
            store.writeScheduleFavoritesOnly(true)
        }
        val viewModel = ScheduleViewModel(repository, store, dispatcher)

        viewModel.onStart()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.favoritesOnly)
        assertEquals(listOf(true), repository.requests)
    }

    @Test
    fun load_error_showsMessageAndStopsLoading() = runTest(dispatcher) {
        val repository = FakeScheduleRepository {
            ScheduleResult.Error("Сеть недоступна")
        }
        val viewModel = createViewModel(repository)

        viewModel.onStart()
        advanceUntilIdle()

        assertEquals("Сеть недоступна", viewModel.uiState.value.errorMessage)
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.schedule)
    }

    @Test
    fun onRetry_afterError_reloadsSchedule() = runTest(dispatcher) {
        var attempts = 0
        val schedule = schedule("Декабрь 2026")
        val repository = FakeScheduleRepository {
            attempts += 1
            if (attempts == 1) {
                ScheduleResult.Error("timeout")
            } else {
                ScheduleResult.Success(schedule)
            }
        }
        val viewModel = createViewModel(repository)

        viewModel.onStart()
        advanceUntilIdle()
        assertEquals("timeout", viewModel.uiState.value.errorMessage)

        viewModel.onRetry()
        advanceUntilIdle()

        assertEquals(schedule, viewModel.uiState.value.schedule)
        assertNull(viewModel.uiState.value.errorMessage)
        assertEquals(2, attempts)
    }

    @Test
    fun onModeSelected_switchesModeAndPersistsChoice() = runTest(dispatcher) {
        val allSchedule = schedule("Все")
        val favSchedule = schedule("Избранное")
        val repository = FakeScheduleRepository { favoritesOnly ->
            ScheduleResult.Success(if (favoritesOnly) favSchedule else allSchedule)
        }
        val store = createStore()
        val viewModel = ScheduleViewModel(repository, store, dispatcher)

        viewModel.onStart()
        advanceUntilIdle()
        assertEquals(allSchedule, viewModel.uiState.value.schedule)

        viewModel.onModeSelected(true)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.favoritesOnly)
        assertEquals(favSchedule, viewModel.uiState.value.schedule)
        assertEquals(listOf(false, true), repository.requests)
        // Запись предпочтения подтверждается реальным IO DataStore; дренируем
        // scheduler и ждём фактического применения к снимку.
        awaitStoreCondition { store.readScheduleFavoritesOnly() }
        assertTrue(store.readScheduleFavoritesOnly())
    }

    @Test
    fun staleLoad_isIgnored_afterModeSwitch() = runTest(dispatcher) {
        val firstGate = CompletableDeferred<ScheduleResult>()
        val favSchedule = schedule("Избранное")
        var call = 0
        val repository = FakeScheduleRepository {
            call += 1
            if (call == 1) {
                firstGate.await()
            } else {
                ScheduleResult.Success(favSchedule)
            }
        }
        val viewModel = createViewModel(repository)

        viewModel.onStart()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isLoading)

        viewModel.onModeSelected(true)
        advanceUntilIdle()
        assertEquals(favSchedule, viewModel.uiState.value.schedule)

        firstGate.complete(ScheduleResult.Success(schedule("Устаревшее")))
        advanceUntilIdle()

        assertEquals(favSchedule, viewModel.uiState.value.schedule)
        assertTrue(viewModel.uiState.value.favoritesOnly)
    }

    @Test
    fun rapidModeChanges_writeLatestSelectionLast() = runTest {
        val store = mock(PlaybackPreferencesStore::class.java)
        `when`(store.readScheduleFavoritesOnly()).thenReturn(false)
        val writes = Collections.synchronizedList(mutableListOf<Boolean>())
        val recordWrite = Mockito.doAnswer { invocation ->
            writes += invocation.getArgument<Boolean>(0)
            Result.success(Unit)
        }
        recordWrite.`when`(store).writeScheduleFavoritesOnly(true)
        recordWrite.`when`(store).writeScheduleFavoritesOnly(false)
        val writeDispatcher = OrderedQueueDispatcher()
        val repository = FakeScheduleRepository { ScheduleResult.Success(schedule("Декабрь")) }
        val viewModel = ScheduleViewModel(repository, store, writeDispatcher)

        viewModel.onModeSelected(true)
        viewModel.onModeSelected(false)
        writeDispatcher.runInReverseOrder()

        assertEquals(listOf(false), writes)
    }

    @Test
    fun onStart_calledTwice_loadsOnlyOnce() = runTest(dispatcher) {
        val repository = FakeScheduleRepository {
            ScheduleResult.Success(schedule("Декабрь 2026"))
        }
        val viewModel = createViewModel(repository)

        viewModel.onStart()
        viewModel.onStart()
        advanceUntilIdle()

        assertEquals(1, repository.requests.size)
    }

    private fun TestScope.awaitStoreCondition(timeoutMs: Long = 5_000, read: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            advanceUntilIdle()
            if (read()) return
            if (System.currentTimeMillis() > deadline) return
            Thread.sleep(10)
        }
    }

    private fun createViewModel(repository: FakeScheduleRepository): ScheduleViewModel {
        val store = createStore()
        runBlocking { store.awaitInitialRead() }
        return ScheduleViewModel(repository, store, dispatcher)
    }

    private fun createStore(): PlaybackPreferencesStore {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "schedule-view-model-test-${System.nanoTime()}"
        context.deleteSharedPreferences(prefsName)
        return PlaybackPreferencesStore(context, prefsName)
    }

    private fun schedule(title: String) = ScheduleMonth(
        title = title,
        days = listOf(
            ScheduleDay(
                date = LocalDate.of(2026, 12, 10),
                label = "10 декабря",
                isToday = true,
                items = listOf(
                    ScheduleItem(
                        title = "Series",
                        episodeLabel = "Серия 1",
                        targetUrl = "/series/test",
                        kind = ReleaseKind.SERIES,
                    ),
                ),
            ),
        ),
    )
}

private open class FakeScheduleRepository(
    private val handler: suspend (Boolean) -> ScheduleResult,
) : RepositoryFake() {
    val requests = mutableListOf<Boolean>()

    override suspend fun loadSchedule(favoritesOnly: Boolean): ScheduleResult {
        requests += favoritesOnly
        return handler(favoritesOnly)
    }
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
        filter: com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter,
        latestOnly: Boolean,
    ): kotlinx.coroutines.flow.Flow<com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult> =
        error("Unexpected observeFavoriteReleases call")

    override suspend fun setFavorite(
        detailsUrl: String,
        targetFavorite: Boolean,
    ): com.kraat.lostfilmnewtv.data.model.FavoriteMutationResult =
        error("Unexpected setFavorite call")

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
