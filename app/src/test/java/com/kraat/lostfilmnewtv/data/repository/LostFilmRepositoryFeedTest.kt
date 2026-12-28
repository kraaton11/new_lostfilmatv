package com.kraat.lostfilmnewtv.data.repository

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.data.db.LostFilmDatabase
import com.kraat.lostfilmnewtv.data.db.PageCacheMetadataEntity
import com.kraat.lostfilmnewtv.data.db.ReleaseDao
import com.kraat.lostfilmnewtv.data.db.ReleaseSummaryEntity
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.parser.fixture
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepositoryImpl
import com.kraat.lostfilmnewtv.ui.home.createHomeViewModel
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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
class LostFilmRepositoryPagingTest : LostFilmRepositoryTestBase() {
    private fun feed(ids: String, next: Boolean = true, watched: Char? = null): String =
        buildString {
            append("<div class='serials-list'>")
            for (id in ids) {
                append(
                    "<div class='row'><a href='/series/$id/'><span class='name-ru'>$id</span></a>",
                )
                if (id == watched) append("<div class='haveseen-btn checked'></div>")
                append("</div>")
            }
            append("</div>")
            append("<a href='/new/page_${if (next) 99 else 1}'>next</a>")
        }

    private suspend fun LostFilmRepository.openPage(number: Int) =
        observePage(number).last() as PageState.Content

    private fun PageState.Content.ids() = items.joinToString("") { it.titleRu }

    @Test
    fun shiftBetweenMetadataAndRowsRequiresRecheck() = runTest {
        val dao = releaseDao
        var shift: (suspend () -> Unit)? = null
        releaseDao = object : ReleaseDao by dao {
            override suspend fun getFeedPageInfo(pageNumber: Int) =
                dao.getFeedPageInfo(pageNumber).also { shift?.invoke() }
        }
        var pages = listOf("AB", "CD")
        val repository = createRepository(pageHandler = { feed(pages[it - 1], it == 1) })
        repository.openPage(1)
        repository.openPage(2)
        shift = {
            pages = listOf("XA", "BC")
            repository.loadPage(1)
        }
        val results = repository.observePage(2).toList()
        assertTrue((results.first() as PageState.Content).isStale)
        assertEquals("XABC", (results.last() as PageState.Content).ids())
    }

    @Test
    fun pagingReadParallel() = runTest {
        val reads = FeedReads(releaseDao)
        releaseDao = reads
        val gate = CompletableDeferred<Unit>()
        val repository = createRepository(pageHandler = {
            reads.http++
            if (it == 1) {
                feed("AB")
            } else {
                gate.await()
                feed("CD", false)
            }
        })
        repository.openPage(1)
        val requests = List(3) { async { repository.openPage(2) } }
        testScheduler.runCurrent()
        requests.first().cancel()
        gate.complete(Unit)
        val result = requests.last().await()
        assertEquals(result, requests[1].await())
        assertEquals("ABCD", result.ids())
        assertEquals(2, reads.http)
        reads.report("parallel", result)
    }

    @Test
    fun pagingReadOrphanRowsBeforeNetwork() = runTest {
        val repository = createRepository(pageHandler = { feed(if (it == 1) "AB" else "CD") })
        repository.openPage(1)
        repository.openPage(2)
        releaseDao.deleteExpiredPageMetadata(NOW + 1)
        val reads = FeedReads(releaseDao)
        releaseDao = reads
        val offline = createRepository(pageHandler = {
            reads.http++
            throw IOException("offline")
        })
        val emissions = offline.observePage(2).toList()
        val cached = emissions.first() as PageState.Content
        assertTrue(cached.isStale)
        assertEquals("ABCD", cached.ids())
        reads.report("orphan", cached)
    }

    private class FeedReads(private val dao: ReleaseDao) : ReleaseDao by dao {
        var http = 0
        var full = 0
        var metadata = 0
        var pages = 0
        var overlaps = 0
        var rows = 0
        val total get() = full + metadata + pages + overlaps

        override suspend fun getSummariesUpToPage(pageNumber: Int) =
            dao.getSummariesUpToPage(pageNumber).also {
                full++
                rows += it.size
            }

        override suspend fun getFeedPageInfo(pageNumber: Int) =
            dao.getFeedPageInfo(pageNumber).also {
                metadata++
                if (it != null) rows++
            }

        override suspend fun getPageMetadata(pageNumber: Int) =
            dao.getPageMetadata(pageNumber).also {
                metadata++
                if (it != null) rows++
            }

        override suspend fun getPageSummaries(pageNumber: Int) =
            dao.getPageSummaries(pageNumber).also {
                pages++
                rows += it.size
            }

        override suspend fun earlierPageUrls(pageNumber: Int, urls: List<String>) =
            dao.earlierPageUrls(pageNumber, urls).also {
                overlaps++
                rows += it.size
            }

        fun report(label: String, result: PageState.Content) {
            val unique = result.items.distinctBy { it.detailsUrl }.size
            assertEquals(result.items.size, unique)
            println("feed7 $label $http $total $full $metadata $pages $overlaps $rows $unique")
        }
    }

    @Test
    fun pagingReadBudget() = runTest {
        val dao = releaseDao
        val excess = mutableListOf<String>()
        for (count in listOf(10, 20, 50)) {
            dao.clearReleaseCache()
            val ids = (1..count * 10).map { "Show$it" }
            for (fresh in listOf(false, true)) {
                val reads = FeedReads(dao)
                releaseDao = reads
                val repository = createRepository(pageHandler = { page ->
                    reads.http++
                    buildString {
                        append("<div class='serials-list'>")
                        for (id in ids.subList((page - 1) * 10, page * 10)) {
                            append(
                                "<div class='row'><a href='/series/$id/'><span class='name-ru'>$id</span></a></div>",
                            )
                        }
                        append("</div><a href='/new/page_$count'>next</a>")
                    }
                })
                for (page in 1..count) {
                    val result = repository.openPage(page)
                    assertEquals(ids.take(page * 10), result.items.map { it.titleRu })
                    assertEquals(page < count, result.hasNextPage)
                    if (page == count) reads.report("$count-$fresh", result)
                }
                assertEquals(if (fresh) 0 else count, reads.http)
                assertEquals(count, reads.metadata)
                assertEquals(if (fresh) 2 * count else 4 * count - 2, reads.total)
                val budget = if (fresh) 5 * count * (count + 1) + count else 5 * count * (count - 1)
                if (reads.full > (if (fresh) count else count - 1) || reads.rows > budget) {
                    excess += "$count pages: ${reads.full} full, ${reads.rows} rows"
                }
            }
        }
        assertTrue(excess.toString(), excess.isEmpty())
    }

    @Test
    fun pagingReadScenarios() = runTest {
        val dao = releaseDao
        var pages = listOf("AB", "CD", "EF", "")
        var offline = false
        var watched: Char? = null
        var now = NOW
        suspend fun measure(
            label: String,
            expected: String,
            vararg numbers: Int,
        ): PageState.Content {
            val reads = FeedReads(dao)
            releaseDao = reads
            val repository = createRepository(now = now, pageHandler = {
                reads.http++
                if (offline) throw IOException("offline")
                feed(pages[it - 1], it < 3, watched)
            })
            val result = numbers.map { repository.openPage(it) }.last()
            reads.report(label, result)
            assertEquals(expected, result.ids())
            return result
        }
        measure("partial", "AB", 1)
        offline = true
        assertTrue(measure("error", "AB", 2).pagingErrorMessage != null)
        offline = false
        measure("retry", "ABCD", 2)
        assertFalse(measure("last", "ABCDEF", 3).hasNextPage)
        assertFalse(measure("empty", "ABCDEF", 4).hasNextPage)
        now += NEW_RELEASES_ROOM_FRESH_MS
        measure("stale", "ABCDEF", 1, 2, 3)
        watched = 'A'
        dao.upsertPageMetadata(
            PageCacheMetadataEntity(1, now - NEW_RELEASES_ROOM_FRESH_MS, 2, true),
        )
        assertTrue(measure("watch", "ABCDEF", 1, 2, 3).items.first().isWatched)
        favoritesRepository.changeSession {}
        watched = null
        assertFalse(measure("account", "ABCDEF", 1, 2, 3).items.first().isWatched)
        pages = listOf("XA", "BC", "DE")
        now += NEW_RELEASES_ROOM_FRESH_MS
        measure("shift", "XABCDE", 1, 2, 3)
        createRepository(pageHandler = { error("unexpected") }).clearCache()
        measure("clear", "XA", 1)
    }

    @Test
    fun cachedResumeAfter31Minutes() = checkResume(31)

    @Test
    fun cachedResumeAtBoundary() = checkResume(30)

    @Test
    fun cachedResumeAfterWorker() = checkResume(31, worker = true)

    private fun checkResume(minute: Int, worker: Boolean = false) = runTest {
        var now = NOW
        val dao = releaseDao
        var reads = FeedReads(dao)
        releaseDao = reads
        fun atNow() = createRepository(now = now, pageHandler = {
            reads.http++
            feed(if (now == NOW) "AB" else "AC", false)
        })
        val initial = atNow()
        initial.loadPage(1)
        val repository = object :
            LostFilmRepository by initial,
            FavoritesRepository by favoritesRepository {
            override fun observePage(pageNumber: Int) = flow {
                val states = runBlocking { atNow().observePage(pageNumber).toList() }
                states.forEach { emit(it) }
            }
        }
        now += 29 * 60_000
        reads = FeedReads(dao)
        releaseDao = reads
        val home = createHomeViewModel(
            repository,
            SavedStateHandle(),
            ioDispatcher = StandardTestDispatcher(testScheduler),
            clock = { now },
        )
        home.onStart()
        advanceUntilIdle()
        now += 59_000
        repeat(4) {
            home.onResume()
            advanceUntilIdle()
        }
        assertEquals(0 to 2, reads.http to reads.total)
        now = NOW + 30 * 60_000
        if (worker) atNow().loadPage(1)
        reads = FeedReads(dao)
        releaseDao = reads
        now = NOW + minute * 60_000
        repeat(4) { home.onResume() }
        advanceUntilIdle()
        home.onResume()
        advanceUntilIdle()
        assertEquals(if (worker) 0 to 2 else 1 to 3, reads.http to reads.total)
        assertEquals("AC", home.uiState.value.items.joinToString("") { it.titleRu })
        home.viewModelScope.cancel()
    }

    @Test
    fun futureFeedTimestampRequiresRefresh() = runTest {
        createRepository(pageHandler = { feed("AB") }).loadPage(1)
        val repo = createRepository(now = NOW - 1, pageHandler = { feed("AC") })
        assertEquals("AC", repo.openPage(1).ids())
    }

    @Test
    fun overlapKeepsFirstOccurrenceOnItsOriginalPage() = runTest {
        val repository = createRepository(pageHandler = {
            if (it == 1) feed("AB") else feed("BC", false)
        })
        repository.openPage(1)
        assertEquals("ABC", repository.openPage(2).ids())
        assertEquals("AB", repository.openPage(1).ids())
    }

    @Test
    fun reopenedDatabaseKeepsTailOfflineAndRetriesWhenOnline() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "feed-boundary.db"
        fun reopen() {
            database.close()
            database = Room.databaseBuilder(context, LostFilmDatabase::class.java, name)
                .allowMainThreadQueries()
                .build()
            releaseDao = database.releaseDao()
        }
        reopen()
        var first = "AB"
        val repository = createRepository(pageHandler = {
            if (it == 1) feed(first) else feed("CD", false)
        })
        repository.openPage(1)
        repository.openPage(2)
        first = "XA"
        repository.loadPage(1)
        reopen()
        val reads = FeedReads(releaseDao)
        releaseDao = reads
        val offline = createRepository(pageHandler = {
            reads.http++
            throw IOException("offline")
        })
        val fallback = offline.openPage(2)
        reads.report("reopen", fallback)
        assertEquals("XACD", fallback.ids())
        assertTrue(fallback.isStale && fallback.pagingErrorMessage != null)
        reopen()
        val online = createRepository(pageHandler = { feed("BC") })
        assertEquals("XABC", online.openPage(2).ids())
        database.close()
        context.deleteDatabase(name)
    }

    @Test
    fun shiftedBoundaryRechecksOnlyOpenedPage() = runTest {
        val reads = FeedReads(releaseDao)
        releaseDao = reads
        val calls = mutableListOf<Int>()
        fun at(minute: Int) = createRepository(
            now = NOW + minute * 60_000L,
            pageHandler = { page ->
                calls += page
                reads.http++
                when (minute) {
                    0 -> feed("AB")
                    20 -> feed("CD", false)
                    else -> if (page == 1) feed("XA") else feed("BC")
                }
            },
        )
        at(0).openPage(1)
        at(20).openPage(2)
        assertEquals("XA", at(31).openPage(1).ids())
        assertEquals(listOf(1, 2, 1), calls)
        val result = at(31).openPage(2)
        reads.report("boundary", result)
        assertEquals("XABC", result.ids())
        assertTrue(result.hasNextPage)
        assertEquals("XABC", at(32).openPage(2).ids())
        assertEquals(listOf(1, 2, 1, 2), calls)
    }

    @Test
    fun multipleInsertionsDeletionAndReorderingExpireEntireTail() = runTest {
        var pages = listOf("AB", "CD", "EF")
        val calls = mutableListOf<Int>()
        val repository = createRepository(pageHandler = {
            calls += it
            feed(pages[it - 1], it < pages.size)
        })
        for (page in 1..3) repository.openPage(page)
        for (changed in listOf(
            listOf("XY", "AB", "CD"),
            listOf("YX", "AB", "CD"),
            listOf("XA", "BC", "D"),
        )) {
            pages = changed
            calls.clear()
            repository.loadPage(1)
            assertEquals(listOf(1), calls)
            assertEquals(pages.take(2).joinToString(""), repository.openPage(2).ids())
            assertEquals(listOf(1, 2), calls)
            val last = repository.openPage(3)
            assertEquals(pages.joinToString(""), last.ids())
            assertFalse(last.hasNextPage)
            assertEquals(listOf(1, 2, 3), calls)
        }
    }

    @Test
    fun watchedChangeKeepsFreshNeighbourAndOfflineShiftRetriesSamePage() = runTest {
        var first = "AB"
        var watched: Char? = null
        var offline = false
        var secondCalls = 0
        val repository = createRepository(pageHandler = {
            if (it == 1) {
                feed(first, watched = watched)
            } else {
                secondCalls++
                if (offline) throw IOException("offline")
                feed(if (first == "AB") "CD" else "DE", false)
            }
        })
        repository.openPage(1)
        repository.openPage(2)
        watched = 'A'
        repository.loadPage(1)
        assertTrue(repository.openPage(2).items.first().isWatched)
        assertEquals(1, secondCalls)
        first = "AC"
        repository.loadPage(1)
        offline = true
        val fallback = repository.openPage(2)
        assertEquals("ACD", fallback.ids())
        assertTrue(fallback.isStale && fallback.pagingErrorMessage != null)
        offline = false
        assertEquals("ACDE", repository.openPage(2).ids())
        assertEquals(3, secondCalls)
    }

    @Test
    fun lateSecondPageCannotUndoNewBoundary() = runTest {
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        var shifted = false
        val repository = createRepository(pageHandler = {
            when {
                it == 1 -> feed(if (shifted) "XA" else "AB")
                shifted -> feed("BC")
                else -> {
                    started.complete(Unit)
                    finish.await()
                    feed("CD")
                }
            }
        })
        repository.openPage(1)
        val late = async { repository.loadPage(2) }
        started.await()
        shifted = true
        repository.loadPage(1)
        assertEquals("XABC", repository.openPage(2).ids())
        finish.complete(Unit)
        late.await()
        assertEquals("XABC", repository.openPage(2).ids())
    }
}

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
