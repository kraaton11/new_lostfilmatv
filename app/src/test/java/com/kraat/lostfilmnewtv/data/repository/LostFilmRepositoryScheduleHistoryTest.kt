package com.kraat.lostfilmnewtv.data.repository

import com.kraat.lostfilmnewtv.data.model.WatchHistoryFilter
import com.kraat.lostfilmnewtv.data.parser.fixture
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepositoryImpl
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LostFilmRepositoryScheduleHistoryTest : LostFilmRepositoryTestBase() {

    @Test
    fun lateFavoriteScheduleIsDiscarded() = runTest {
        val repository = createRepository(
            pageHandler = { error("Unexpected release request") },
            isAuthenticated = true,
            accountPageHandler = {
                favoritesRepository.changeSession {}
                fixture("schedule-list.html")
            },
        )
        assertTrue(repository.loadSchedule(favoritesOnly = true) is ScheduleResult.Error)
    }

    @Test
    fun lateHistoryIsDiscarded() = runTest {
        val repository = createRepository(
            pageHandler = { error("Unexpected release request") },
            isAuthenticated = true,
            accountPageHandler = {
                favoritesRepository.changeSession {}
                """<div class="serials-list-box"></div>"""
            },
        )
        val result = runCatching { repository.loadWatchHistory(WatchHistoryFilter.All) }
        assertTrue(result.exceptionOrNull() is IOException)
    }

    @Test
    fun loadSchedule_doesNotFetchDetailsForMissingPosters() = runTest {
        // Постеры в расписании берём из разметки страницы расписания.
        // Заведомо пустой разбор страницы деталей не может дать адрес картинки, но
        // раньше на каждый пункт без постера всё равно уходил сетевой запрос:
        // при 20–40 пунктах в месяц это заметный трафик впустую.
        var scheduleRequested = false
        val requestedDetailsUrls = mutableListOf<String>()
        val repository = createRepository(
            pageHandler = { throw IOException("Лента не должна запрашиваться") },
            detailsHandler = { detailsUrl ->
                requestedDetailsUrls += detailsUrl
                error("Расписание не должно ходить на страницу деталей: $detailsUrl")
            },
            schedulePageHandler = {
                scheduleRequested = true
                // Табличная фикстура: в ней у всех пунктов posterUrl == null,
                // то есть ровно тот случай, что раньше уходил в сетевой запрос.
                fixture("schedule.html")
            },
        )

        val result = repository.loadSchedule()

        assertTrue(result is ScheduleResult.Success)
        val items = (result as ScheduleResult.Success).schedule.days.flatMap { it.items }
        assertTrue("Фикстура расписания должна содержать пункты", items.isNotEmpty())
        assertTrue("Страница расписания должна запрашиваться отдельно", scheduleRequested)
        assertTrue(
            "Расписание не должно ходить за постерами на страницу деталей: $requestedDetailsUrls",
            requestedDetailsUrls.isEmpty(),
        )
    }

    @Test
    fun loadSchedule_favoritesUsesAccountPage() = runTest {
        val requestedPaths = mutableListOf<String>()
        val repository = createRepository(
            pageHandler = { error("Unexpected release request") },
            isAuthenticated = true,
            accountPageHandler = { path ->
                requestedPaths += path
                fixture("schedule-list.html")
            },
        )

        val result = repository.loadSchedule(favoritesOnly = true) as ScheduleResult.Success

        assertEquals(listOf("/schedule/my_1/type_0"), requestedPaths)
        assertTrue(result.schedule.days.flatMap { it.items }.any { !it.posterUrl.isNullOrBlank() })
    }

    @Test
    fun loadSchedule_favoritesRequiresSignIn() = runTest {
        val repository = createRepository(pageHandler = { error("Unexpected release request") })

        assertEquals(
            ScheduleResult.Error("Войдите в LostFilm, чтобы увидеть расписание избранных сериалов"),
            repository.loadSchedule(favoritesOnly = true),
        )
    }

    @Test
    fun loadWatchHistory_usesSelectedAccountFilterAndKeepsWatchOrder() = runTest {
        val requestedPaths = mutableListOf<String>()
        val repository = createRepository(
            pageHandler = { error("Unexpected release request") },
            isAuthenticated = true,
            accountPageHandler = { path ->
                requestedPaths += path
                """<div class="serials-list-box"></div>"""
            },
        )

        for (filter in WatchHistoryFilter.entries) {
            assertTrue(repository.loadWatchHistory(filter).isEmpty())
        }

        assertEquals(
            listOf("/my/order_2", "/my/order_2/type_1", "/my/order_2/type_2", "/my/order_2/type_3"),
            requestedPaths,
        )
    }
}
