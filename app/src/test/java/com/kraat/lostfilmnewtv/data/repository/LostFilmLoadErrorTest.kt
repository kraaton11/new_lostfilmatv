package com.kraat.lostfilmnewtv.data.repository

import com.kraat.lostfilmnewtv.data.model.PageState
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val CONNECTION_ERROR =
    "Не удалось подключиться к LostFilm. Проверьте интернет-соединение или выберите другое зеркало."

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "ru")
class LostFilmLoadErrorTest : LostFilmRepositoryTestBase() {
    private val url = "https://www.lostfilm.today/series/Ted/season_2/episode_8/"

    private fun dnsFailure(): Nothing =
        throw UnknownHostException("Unable to resolve host: www.lostfilm.today")

    @Test
    fun detailsAndPreviewLocalizeDnsFailure() = runTest {
        val repository = createRepository(
            pageHandler = { dnsFailure() },
            detailsHandler = { dnsFailure() },
        )
        val expected = DetailsResult.Error(url, CONNECTION_ERROR)
        assertEquals(expected, repository.loadDetails(url))
        assertEquals(expected, repository.loadDetailsPreview(url))
        assertEquals(
            SeriesOverviewResult.Error(CONNECTION_ERROR),
            repository.loadSeriesOverview(url),
        )
    }

    @Test
    fun scheduleLocalizesDnsFailure() = runTest {
        val repository = createRepository(
            pageHandler = { dnsFailure() },
            schedulePageHandler = { dnsFailure() },
        )
        assertEquals(ScheduleResult.Error(CONNECTION_ERROR), repository.loadSchedule())
    }

    @Test
    fun catalogsHideTechnicalDetailsAndKeepRetryPolicy() = runTest {
        val repository = createRepository(
            pageHandler = { dnsFailure() },
            moviesPageHandler = { _, _ -> throw SocketTimeoutException("read timed out") },
            seriesCatalogPageHandler = { _, _, _ -> throw IllegalArgumentException("bad JSON") },
        )
        assertEquals(CONNECTION_ERROR, (repository.loadPage(1) as PageState.Error).message)
        assertEquals(CONNECTION_ERROR, (repository.loadMovies() as PageState.Error).message)
        val series = repository.loadSeriesCatalog() as PageState.Error
        assertEquals("Не удалось загрузить каталог сериалов", series.message)
        assertFalse(series.retryable)
    }

    @Test
    fun serverAndParsingErrorsUseScreenSpecificMessages() = runTest {
        val repository = createRepository(
            pageHandler = { dnsFailure() },
            detailsHandler = { throw IOException("HTTP 503 for $url") },
            schedulePageHandler = { error("Missing schedule markup") },
        )
        assertEquals(
            DetailsResult.Error(url, "Не удалось загрузить карточку"),
            repository.loadDetails(url),
        )
        assertEquals(
            ScheduleResult.Error("Не удалось загрузить расписание"),
            repository.loadSchedule(),
        )
    }
}
