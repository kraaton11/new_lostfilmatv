package com.kraat.lostfilmnewtv.data.repository

import com.kraat.lostfilmnewtv.data.db.PageCacheMetadataEntity
import com.kraat.lostfilmnewtv.data.db.ReleaseSummaryEntity
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.parser.fixture
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepositoryImpl
import java.io.IOException
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LostFilmRepositoryFeedTest : LostFilmRepositoryTestBase() {

    @Test
    fun staleCacheWithinRetention_isReturnedWithStaleFlag() = runTest {
        seedPage(pageNumber = 1, fetchedAt = NOW - SIX_HOURS_MS - 2_000L)
        val repository = createRepository(
            pageHandler = { throw IOException("offline") },
        )

        val result = repository.loadPage(1)

        assertTrue(result is PageState.Content)
        result as PageState.Content
        assertTrue(result.isStale)
        assertEquals("9-1-1", result.items.first().titleRu)
        assertEquals("/Static/Images/362/Posters/image_s9.jpg", result.items.first().posterUrl)
    }

    @Test
    fun expiredCacheOlderThanSevenDays_isDeletedAndNotReturned() = runTest {
        seedPage(pageNumber = 1, fetchedAt = NOW - SEVEN_DAYS_MS - 2_000L)
        val repository = createRepository(
            pageHandler = { throw IOException("offline") },
        )

        val result = repository.loadPage(1)

        assertTrue(result is PageState.Error)
        assertTrue(releaseDao.getPageSummaries(1).isEmpty())
        assertTrue(releaseDao.getPageMetadata(1) == null)
    }

    @Test
    fun observePage_skipsNetwork_whenRoomCacheIsFresh() = runTest {
        seedPage(pageNumber = 1, fetchedAt = NOW - 29 * 60 * 1000L)
        val repository = createRepository(
            // Network handler would error if called.
            pageHandler = { error("Fresh Room cache should prevent network request") },
        )

        val emissions = repository.observePage(1).toList()

        assertEquals(1, emissions.size)
        val result = emissions.single() as PageState.Content
        assertFalse(result.isStale)
        assertEquals("9-1-1", result.items.first().titleRu)
    }

    @Test
    fun observePage_hitsNetwork_whenRoomCacheIsStale() = runTest {
        seedPage(pageNumber = 1, fetchedAt = NOW - 30 * 60 * 1000L)
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
        )

        val emissions = repository.observePage(1).toList()

        // Expect 2 emissions: stale Room cache, then fresh network result.
        assertEquals(2, emissions.size)
        assertTrue((emissions[0] as PageState.Content).isStale)
        assertFalse((emissions[1] as PageState.Content).isStale)
    }

    @Test
    fun loadsNextPage_andAppendsWithoutLosingExistingItems() = runTest {
        val repository = createRepository(
            pageHandler = { pageNumber ->
                when (pageNumber) {
                    1 -> fixture("new-page-1.html")
                    2 -> fixture("new-page-2.html")
                    else -> error("Unexpected page: $pageNumber")
                }
            },
        )

        val firstPage = repository.loadPage(1) as PageState.Content
        val secondPage = repository.loadPage(2) as PageState.Content

        assertTrue(secondPage.items.size > firstPage.items.size)
        assertEquals(firstPage.items.first().detailsUrl, secondPage.items.first().detailsUrl)
        assertTrue(secondPage.items.any { it.pageNumber == 2 })
        assertEquals(secondPage.items.map { it.detailsUrl }.distinct().size, secondPage.items.size)
    }

    @Test
    fun loadPage_withoutAuthenticatedSession_preservesExistingWatchedStateForMatchingItems() =
        runTest {
            val watchedDetailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
            releaseDao.upsertSummaries(
                listOf(
                    ReleaseSummaryEntity(
                        detailsUrl = watchedDetailsUrl,
                        kind = "SERIES",
                        titleRu = "9-1-1",
                        episodeTitleRu = "Маменькин сынок",
                        seasonNumber = 9,
                        episodeNumber = 13,
                        releaseDateRu = "14.03.2026",
                        posterUrl = "https://www.lostfilm.today/" +
                            "Static/Images/362/Posters/image_s9.jpg",
                        pageNumber = 1,
                        positionInPage = 0,
                        fetchedAt = NOW - 10_000L,
                        isWatched = true,
                    ),
                ),
            )
            releaseDao.upsertPageMetadata(
                PageCacheMetadataEntity(
                    pageNumber = 1,
                    fetchedAt = NOW - 10_000L,
                    itemCount = 1,
                ),
            )
            val repository = createRepository(
                pageHandler = { fixture("new-page-1.html") },
                isAuthenticated = false,
            )

            val result = repository.loadPage(1) as PageState.Content

            assertTrue(result.items.first { it.detailsUrl == watchedDetailsUrl }.isWatched)
            assertTrue(releaseDao.getSummary(watchedDetailsUrl)?.isWatched == true)
        }

    @Test
    fun loadPage_withAuthenticatedSession_marksWatchedItemsFromSeasonMarksResponse() = runTest {
        val watchedMarksRequests = mutableListOf<String>()
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            watchedEpisodeMarksHandler = { serialId ->
                watchedMarksRequests += serialId
                when (serialId) {
                    "362" -> """["362009013"]"""
                    "1080" -> """["1080001001"]"""
                    else -> "[]"
                }
            },
            isAuthenticated = true,
        )

        val result = repository.loadPage(1) as PageState.Content

        assertTrue(
            result.items.first {
                it.detailsUrl.endsWith("/series/9-1-1/season_9/episode_13/")
            }.isWatched,
        )
        assertTrue(result.items.first { it.detailsUrl.endsWith("/movies/Irreversible") }.isWatched)
        assertFalse(
            result.items.first {
                it.detailsUrl.endsWith("/series/Love_Story/season_1/episode_7/")
            }.isWatched,
        )
        assertTrue(watchedMarksRequests.contains("362"))
        assertTrue(watchedMarksRequests.contains("1080"))
    }

    @Test
    fun loadPage_withAuthenticatedSession_usesRemoteWatchedStateInsteadOfStaleCache() = runTest {
        val watchedDetailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        releaseDao.upsertSummaries(
            listOf(
                ReleaseSummaryEntity(
                    detailsUrl = watchedDetailsUrl,
                    kind = "SERIES",
                    titleRu = "9-1-1",
                    episodeTitleRu = "Маменькин сынок",
                    seasonNumber = 9,
                    episodeNumber = 13,
                    releaseDateRu = "14.03.2026",
                    posterUrl = "https://www.lostfilm.today/Static/Images/362/Posters/image_s9.jpg",
                    pageNumber = 1,
                    positionInPage = 0,
                    fetchedAt = NOW - 10_000L,
                    isWatched = true,
                ),
            ),
        )
        releaseDao.upsertPageMetadata(
            PageCacheMetadataEntity(
                pageNumber = 1,
                fetchedAt = NOW - 10_000L,
                itemCount = 1,
            ),
        )
        var response = "{"
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            watchedEpisodeMarksHandler = { response },
            isAuthenticated = true,
        )

        val result = repository.loadPage(1) as PageState.Content

        assertTrue(result.items.first { it.detailsUrl == watchedDetailsUrl }.isWatched)
        assertTrue(releaseDao.getSummary(watchedDetailsUrl)?.isWatched == true)
        response = "<form>Вход</form>"
        repository.loadPage(1)
        assertTrue(releaseDao.getSummary(watchedDetailsUrl)?.isWatched == true)
        response = "[]"
        val retried = repository.loadPage(1) as PageState.Content
        assertFalse(retried.items.first { it.detailsUrl == watchedDetailsUrl }.isWatched)
        assertFalse(releaseDao.getSummary(watchedDetailsUrl)?.isWatched == true)
    }

    @Test
    fun observePage_replacesCachedProxyPosterWithLostFilmPath() = runTest {
        seedPage(pageNumber = 1, fetchedAt = NOW - 1_000L)
        val cached = releaseDao.getPageSummaries(1).first()
        releaseDao.upsertSummaries(
            listOf(
                cached.copy(
                    posterUrl = "https://auth.bazuka.pp.ua/api/tmdb/t/p/w500/legacy.jpg",
                ),
            ),
        )
        val repository = createRepository(pageHandler = { fixture("new-page-1.html") })

        val results = repository.observePage(1).toList().filterIsInstance<PageState.Content>()

        assertEquals(2, results.size)
        assertTrue(results.first().isStale)
        val result = results.last().items.first { it.detailsUrl == cached.detailsUrl }
        assertEquals("/Static/Images/362/Posters/image_s9.jpg", result.posterUrl)
        assertEquals(result.posterUrl, releaseDao.getSummary(cached.detailsUrl)?.posterUrl)
    }

    @Test
    fun observePage_emitsError_whenNetworkFailsWithoutCache() = runTest {
        val repository = createRepository(
            pageHandler = { throw IOException("offline") },
        )

        val emissions = repository.observePage(1).toList()

        assertEquals(1, emissions.size)
        val error = emissions.single() as PageState.Error
        assertEquals("Не удалось загрузить новинки", error.message)
    }

    @Test
    fun observePage_sweepsExpiredCache_onFreshInstallPath() = runTest {
        seedPage(pageNumber = 1, fetchedAt = NOW - 5 * 60 * 1000L)
        // Протухшая вторая страница: её не трогает replacePage первой, видно только
        // результат cleanupExpiredDataIfNeeded.
        seedPage(pageNumber = 2, fetchedAt = NOW - SEVEN_DAYS_MS - 2_000L)
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
        )

        repository.observePage(1).toList()

        assertTrue("Свежая страница должна остаться", releaseDao.getPageSummaries(1).isNotEmpty())
        assertTrue(
            "Протухшая страница должна быть вычищена",
            releaseDao.getPageSummaries(2).isEmpty(),
        )
        assertTrue(
            "Метаданные протухшей страницы должны быть вычищены",
            releaseDao.getPageMetadata(2) == null,
        )
    }

    @Test
    fun observePage_emitsOnlyStaleContent_whenNetworkFailsWithCache() = runTest {
        val cachedAt = NOW - 30 * 60 * 1000L
        seedPage(pageNumber = 1, fetchedAt = cachedAt)
        val repository = createRepository(
            pageHandler = { throw IOException("offline") },
        )

        val emissions = repository.observePage(1).toList()

        val contents = emissions.filterIsInstance<PageState.Content>()
        assertEquals(2, contents.size)
        assertTrue(contents.all { it.isStale })
        assertEquals("Не удалось загрузить новинки", contents.last().refreshErrorMessage)
        assertEquals(cachedAt, releaseDao.getPageMetadata(1)?.fetchedAt)
    }

    @Test
    fun failedPageUsesCachedPaginationMetadata() = runTest {
        seedPage(pageNumber = 2, fetchedAt = NOW - 30 * 60 * 1000L)
        val repository = createRepository(pageHandler = { throw IOException("offline") })

        for (hasNext in listOf(false, true)) {
            val metadata = requireNotNull(releaseDao.getPageMetadata(2))
            releaseDao.upsertPageMetadata(metadata.copy(hasNextPage = hasNext))
            val fallback = repository.loadPage(2) as PageState.Content
            assertEquals(2, fallback.pageNumber)
            assertEquals(hasNext, fallback.hasNextPage)
            assertEquals("Не удалось загрузить следующую страницу", fallback.pagingErrorMessage)
        }
    }

    @Test
    fun unexpectedHtmlDoesNotReplaceCachedPage() = runTest {
        val cachedAt = NOW - 30 * 60 * 1000L
        seedPage(pageNumber = 2, fetchedAt = cachedAt)
        val cached = releaseDao.getPageSummaries(2)
        val invalidPages = listOf(
            "<h1>Ошибка</h1>",
            "<form>Вход</form>",
            "<main>Unknown</main>",
            "<div class=serials-list><div class=row><span>broken",
            "<div class=serials-list><article>unknown</article></div>",
        )
        for (html in invalidPages) {
            val repository = createRepository(pageHandler = { html })
            val fallback = repository.loadPage(2) as PageState.Content
            assertEquals(cached.map { it.detailsUrl }, fallback.items.map { it.detailsUrl })
            assertEquals(cached, releaseDao.getPageSummaries(2))
            assertEquals(cachedAt, releaseDao.getPageMetadata(2)?.fetchedAt)
        }
    }

    @Test
    fun observePage_reportsRefreshFailureEvenWithEmptyFirstPageMetadata() = runTest {
        var offline = false
        val repository = createRepository(
            pageHandler = {
                if (offline) throw IOException("offline")
                """<div class="serials-list"></div>"""
            },
        )
        repository.loadPage(1)
        assertEquals(0, releaseDao.getPageMetadata(1)?.itemCount)
        offline = true
        val fallback = repository.observePage(1).toList().single() as PageState.Content
        assertTrue(fallback.items.isEmpty())
        assertEquals("Не удалось загрузить новинки", fallback.refreshErrorMessage)
    }

    @Test
    fun validEmptyPageReplacesCacheAndKeepsTerminalMetadataOnFallback() = runTest {
        seedPage(pageNumber = 2, fetchedAt = NOW - 30 * 60 * 1000L)
        var offline = false
        val repository = createRepository(
            pageHandler = {
                if (offline) throw IOException("offline")
                """<div class="serials-list"></div>"""
            },
        )
        val empty = repository.loadPage(2) as PageState.Content
        assertEquals(emptyList<Any>(), empty.items)
        assertFalse(empty.hasNextPage)
        assertEquals(0, releaseDao.getPageMetadata(2)?.itemCount)
        offline = true
        val fallback = repository.loadPage(2) as PageState.Content
        assertEquals(2, fallback.pageNumber)
        assertFalse(fallback.hasNextPage)
        assertEquals("Не удалось загрузить следующую страницу", fallback.pagingErrorMessage)
    }
}
