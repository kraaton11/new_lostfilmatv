package com.kraat.lostfilmnewtv.data.repository

import com.kraat.lostfilmnewtv.data.db.ReleaseDao
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.parser.fixture
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConcurrentReadsTest : LostFilmRepositoryTestBase() {
    private val url = "/series/9-1-1/season_9/episode_13/"

    @Test
    fun simultaneousPreviewsShareParsedDetails() = runTest {
        releaseDao = object : ReleaseDao by releaseDao {
            override suspend fun getReleaseDetails(detailsUrl: String) = null
        }
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val repository = createRepository(
            pageHandler = { error("Unexpected page") },
            now = 1L,
            detailsHandler = {
                calls++
                gate.await()
                fixture("series-details.html")
            },
        )
        val results = List(10) { async { repository.loadDetailsPreview(url) } }
        testScheduler.runCurrent()
        gate.complete(Unit)
        val values = results.awaitAll()
        assertTrue(values.first() is DetailsResult.Success)
        assertEquals(1, values.distinct().size)
        assertEquals(1, calls)
    }

    @Test
    fun catalogSeparatesPageSortAndFilter() = runTest {
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val repository = createRepository(
            pageHandler = { error("Unexpected page") },
            seriesCatalogPageHandler = { _, _, _ ->
                calls++
                gate.await()
                "[]"
            },
        )
        fun load(
            page: Int = 1,
            sort: CatalogSort = CatalogSort.Added,
            status: SeriesStatus = SeriesStatus.All,
        ) = async { repository.loadSeriesCatalog(page, sort, status) }
        val results = listOf(
            load(),
            load(),
            load(2),
            load(sort = CatalogSort.Rating),
            load(status = SeriesStatus.New),
        )
        testScheduler.runCurrent()
        gate.complete(Unit)
        results.awaitAll()
        assertEquals(4, calls)
    }

    @Test
    fun openingContinuesAfterPreviewCancellation() = runTest {
        releaseDao = object : ReleaseDao by releaseDao {
            override suspend fun getReleaseDetails(detailsUrl: String) = null
        }
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        var redirects = 0
        val repository = createRepository(
            pageHandler = { error("Unexpected page") },
            now = 1L,
            detailsHandler = {
                if (it.endsWith(url)) {
                    calls++
                    gate.await()
                    fixture("series-details.html")
                } else {
                    seriesRootPageWithStatusHtml()
                }
            },
            torrentHandler = {
                redirects++
                fixture("torrent-redirect.html")
            },
            torrentPageHandler = { throw IOException() },
        )
        val preview = async { repository.loadDetailsPreview(url) }
        testScheduler.runCurrent()
        val opened = async { repository.loadDetails(url) }
        testScheduler.runCurrent()
        preview.cancelAndJoin()
        gate.complete(Unit)
        val details = (opened.await() as DetailsResult.Success).details
        assertEquals(1, details.torrentLinks.size)
        assertEquals(1, redirects)
        assertEquals(1, calls)
    }

    @Test
    fun openingKeepsWatchStateWhenHomePreviewIsCancelled() = runTest {
        releaseDao = object : ReleaseDao by releaseDao {
            override suspend fun getReleaseDetails(detailsUrl: String) = null
        }
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val repository = createRepository(
            pageHandler = { error("Unexpected page") },
            now = 1L,
            isAuthenticated = true,
            detailsHandler = {
                calls++
                gate.await()
                fixture("series-details.html")
            },
        )
        val home = async { repository.loadDetailsPreview(url) }
        testScheduler.runCurrent()
        val opening = async { repository.openDetailsPreview(url) }
        testScheduler.runCurrent()
        home.cancelAndJoin()
        gate.complete(Unit)
        assertEquals(false, (opening.await() as DetailsResult.Success).watchedOnOpen)
        assertEquals(1, calls)
    }

    @Test
    fun accountCacheMirrorAndUrlSeparateOverlappingReads() = runTest {
        releaseDao = object : ReleaseDao by releaseDao {
            override suspend fun getReleaseDetails(detailsUrl: String) = null
        }
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val repository = createRepository(
            pageHandler = { error("Unexpected page") },
            now = 1L,
            isAuthenticated = true,
            detailsHandler = {
                calls++
                gate.await()
                val html = fixture("series-details.html")
                if (it.endsWith(
                        "14/",
                    )
                ) {
                    html.replace("isawthat-btn ", "isawthat-btn checked")
                } else {
                    html
                }
            },
        )
        fun preview(path: String = url) = async { repository.openDetailsPreview(path) }
        val old = preview()
        testScheduler.runCurrent()
        favoritesRepository.changeSession {}
        val changed = preview()
        testScheduler.runCurrent()
        favoritesRepository.invalidateCache()
        val invalidated = preview()
        testScheduler.runCurrent()
        mirror.set(mirror.get())
        val current = preview()
        val other = preview(url.replace("13", "14"))
        testScheduler.runCurrent()
        gate.complete(Unit)
        assertTrue(old.await() is DetailsResult.Error)
        assertTrue(changed.await() is DetailsResult.Error)
        assertTrue(invalidated.await() is DetailsResult.Error)
        assertEquals(false, (current.await() as DetailsResult.Success).watchedOnOpen)
        assertEquals(true, (other.await() as DetailsResult.Success).watchedOnOpen)
        assertEquals(5, calls)
    }

    @Test
    fun concurrentNewPagesShareFetch() = runTest {
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val repository = createRepository(
            now = 1L,
            pageHandler = {
                calls++
                gate.await()
                fixture("new-page-1.html")
            },
        )
        val loads = List(2) { async { repository.loadPage(1) } }
        testScheduler.runCurrent()
        gate.complete(Unit)
        assertEquals(1, loads.awaitAll().distinct().size)
        assertEquals(1, calls)
    }

    @Test
    fun anonymousOverviewsShareOnlyWithEachOtherWhileGuideUsesAccountClient() = runTest {
        val root = "/series/Ted/"
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        val repository = createRepository(
            pageHandler = { error("Unexpected page") },
            isAuthenticated = true,
            detailsHandler = {
                if (it.endsWith(root)) {
                    if (calls.incrementAndGet() == 2) started.complete(Unit)
                    gate.await()
                }
                fixture("series-guide-ted-seasons.html")
            },
        )
        val overview = async { repository.loadSeriesOverview(root) }
        val another = async { repository.loadSeriesOverview(root + "season_2/episode_8/") }
        val guide = async { repository.loadSeriesGuide(root) }
        val selected = async { repository.loadSeriesGuide(root + "season_2/episode_8/") }
        testScheduler.runCurrent()
        started.await()
        gate.complete(Unit)
        assertTrue(overview.await() is SeriesOverviewResult.Success)
        assertEquals(overview.await(), another.await())
        assertTrue(guide.await() is SeriesGuideResult.Success)
        val result = (selected.await() as SeriesGuideResult.Success).guide
        assertEquals(mirror.get() + root + "season_2/episode_8/", result.selectedEpisodeDetailsUrl)
        assertEquals(2, calls.get())
    }

    @Test
    fun cancelledRefreshOwnerDoesNotRestartAnotherReadersFetch() = runTest {
        releaseDao = object : ReleaseDao by releaseDao {
            override suspend fun getReleaseDetails(detailsUrl: String) = null
        }
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val repository = createRepository(
            pageHandler = { error("Unexpected page") },
            detailsHandler = {
                calls++
                gate.await()
                fixture("series-details.html")
            },
        )
        val first = async { repository.refreshStaleDetails(url) }
        val second = async { repository.refreshStaleDetails(url) }
        testScheduler.runCurrent()
        first.cancelAndJoin()
        gate.complete(Unit)
        assertTrue(second.await() != null)
        assertEquals(1, calls)
    }

    @Test
    fun lateOverviewCannotReplaceNewerFullDetails() = runTest {
        val path = mirror.get() + url
        seedDetails(path, NOW - 1)
        val initial = requireNotNull(releaseDao.getReleaseDetails(path))
        releaseDao.upsertDetails(initial.copy(episodeOverviewSource = null))
        val full = initial.copy(fetchedAt = NOW, episodeOverviewRu = "New description")
        val repository = createRepository(
            pageHandler = { error("Unexpected page") },
            detailsHandler = {
                releaseDao.upsertDetails(full)
                fixture("series-details.html")
            },
        )
        val result = repository.loadDetailsPreview(path) as DetailsResult.Success
        assertEquals(full.episodeOverviewRu, releaseDao.getReleaseDetails(path)?.episodeOverviewRu)
        assertEquals(full.episodeOverviewRu, result.details.episodeOverviewRu)
    }

    @Test
    fun latePreviewDoesNotReplacePlaybackOrMetadata() = runTest {
        val path = mirror.get() + url
        seedDetails(path, NOW)
        val initial = requireNotNull(releaseDao.getReleaseDetails(path))
        val full = initial.copy(
            playEpisodeId = "42",
            torrentLinksJson = "[]",
            seriesStatusRu = "OK",
            isFavorite = true,
        )
        releaseDao.upsertDetails(full)
        val preview = initial.copy(playEpisodeId = null, torrentLinksJson = null, isFavorite = null)
        releaseDao.savePreview(preview, null)
        assertEquals(full, releaseDao.getReleaseDetails(path))
        releaseDao.savePreview(preview.copy(seriesStatusRu = null), NOW)
        assertEquals(full, releaseDao.getReleaseDetails(path))
    }
}
