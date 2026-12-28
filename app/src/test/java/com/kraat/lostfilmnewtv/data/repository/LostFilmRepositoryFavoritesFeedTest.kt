package com.kraat.lostfilmnewtv.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.data.db.FavoriteReleaseCacheEntity
import com.kraat.lostfilmnewtv.data.db.FavoriteReleaseCacheMetadataEntity
import com.kraat.lostfilmnewtv.data.db.LostFilmDatabase
import com.kraat.lostfilmnewtv.data.db.ReleaseDao
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.parser.fixture
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepositoryImpl
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LostFilmRepositoryFavoritesFeedTest : LostFilmRepositoryTestBase() {

    @Test
    fun retentionMemoryRespectsOlderRows() = runTest {
        seedFreshFavorites(NOW)
        val row = releaseDao.getFavoriteReleasesCache().single()
        releaseDao.replaceFavoriteReleasesCache(
            listOf(row.copy(fetchedAt = NOW - 899_000)),
            releaseDao.getFavoriteReleaseCacheMetadata()!!,
        )
        var requests = 0
        createRepository(
            pageHandler = { error("Unexpected request") },
            accountPageHandler = {
                requests++
                throw IOException("offline")
            },
            isAuthenticated = true,
        )
        assertTrue(
            favoritesRepository.observeFavoriteReleases().last() is FavoriteReleasesResult.Success,
        )
        advanceClockBy(1_000)
        favoritesRepository.observeFavoriteReleases(2).last()
        assertEquals(1, requests)
    }

    @Test
    fun retentionManualClearDropsMemoryAndRoom() = runTest {
        seedFreshFavorites(NOW)
        val repository = createRepository(
            pageHandler = { error("Unexpected request") },
            accountPageHandler = { throw IOException("offline") },
            isAuthenticated = true,
        )
        assertTrue(
            favoritesRepository.observeFavoriteReleases().last() is FavoriteReleasesResult.Success,
        )
        repository.clearCache()
        assertNull(releaseDao.getFavoriteReleaseCacheMetadata())
        assertTrue(releaseDao.getFavoriteReleasesCache().isEmpty())
        assertTrue(
            favoritesRepository.observeFavoriteReleases(
                2,
            ).last() is FavoriteReleasesResult.Unavailable,
        )
    }

    @Test
    fun retentionAfterReopeningOffline() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        fun reopen() {
            database.close()
            database =
                Room.databaseBuilder(context, LostFilmDatabase::class.java, "favorites-age.db")
                    .allowMainThreadQueries()
                    .build()
            releaseDao = database.releaseDao()
        }
        reopen()
        seedFreshFavorites(NOW)
        reopen()
        val dao = CountingFavoritesDao(releaseDao)
        releaseDao = dao
        var http = 0
        createRepository(
            pageHandler = { error("Unexpected request") },
            accountPageHandler = {
                http++
                throw IOException("offline")
            },
            isAuthenticated = true,
        )
        suspend fun read(age: Long): Int {
            advanceClockBy(NOW + age - currentNow)
            val result = favoritesRepository.observeFavoriteReleases().toList()
            return result.filterIsInstance<FavoriteReleasesResult.Partial>().sumOf { it.items.size }
        }
        val sizes = listOf(RETENTION_WINDOW_MS - 1, RETENTION_WINDOW_MS, RETENTION_WINDOW_MS + 1)
            .map { read(it) }
        assertEquals(3 to 3, http to dao.reads)
        assertEquals(3, dao.metadataReads)
        assertEquals(listOf(1, 0, 0), sizes)
    }

    @Test
    fun retentionMixedPartialRetry() = runTest {
        seedFreshFavorites(NOW)
        val row = releaseDao.getFavoriteReleasesCache().single()
        val old = row.copy(
            detailsUrl = "/old/",
            fetchedAt = NOW - RETENTION_WINDOW_MS,
            positionInList = 1,
        )
        releaseDao.replaceFavoriteReleasesCache(
            listOf(row, old),
            releaseDao.getFavoriteReleaseCacheMetadata()!!.copy(itemCount = 2),
        )
        createRepository(
            pageHandler = { error("Unexpected request") },
            accountPageHandler = { batchAccount(2) },
            detailsHandler = {
                if (it.endsWith("show2/seasons")) throw IOException("offline")
                batchSeason(it)
            },
            isAuthenticated = true,
        )
        val states = favoritesRepository.observeFavoriteReleases().toList()
        val partial = states.filterIsInstance<FavoriteReleasesResult.Partial>()
        assertTrue(partial.isNotEmpty())
        assertTrue(partial.all { state -> state.items.none { it.detailsUrl == "/old/" } })
        assertTrue(partial.last().items.any { it.titleRu == "Alpha" })
        advanceClockBy(RETENTION_WINDOW_MS)
        val retry = favoritesRepository.observeFavoriteReleases().toList()
        assertTrue(
            retry.filterIsInstance<FavoriteReleasesResult.Partial>().all { state ->
                state.items.none { it.titleRu == "Alpha" }
            },
        )
    }

    @Test
    fun retentionFreshBoundaryAndRollback() = runTest {
        seedFreshFavorites(NOW)
        var http = 0
        createRepository(
            pageHandler = { error("Unexpected request") },
            accountPageHandler = {
                http++
                throw IOException("offline")
            },
            isAuthenticated = true,
        )
        advanceClockBy(899_000)
        assertTrue(
            favoritesRepository.observeFavoriteReleases().last() is FavoriteReleasesResult.Success,
        )
        assertEquals(0, http)
        advanceClockBy(1_000)
        val emissions = favoritesRepository.observeFavoriteReleases().toList()
        assertTrue(emissions.first() is FavoriteReleasesResult.Partial)
        assertEquals(1, http)
        advanceClockBy(NOW - 1 - currentNow)
        favoritesRepository.observeFavoriteReleases(2).last()
        assertEquals(2, http)
    }

    @Test
    fun duplicateEpisodesUseFirstSeriesAndPromoteUnchangedRowsWithMetadataOnly() = runTest {
        val dao = CountingFavoritesDao(releaseDao)
        releaseDao = dao
        createRepository(
            pageHandler = { error("Unexpected request") },
            accountPageHandler = { batchAccount(2) },
            detailsHandler = { batchSeason(it.replace("show2", "show1")) },
            favoriteDispatcher = StandardTestDispatcher(testScheduler),
            isAuthenticated = true,
        )
        val results = favoritesRepository.observeFavoriteReleases().toList()
        assertEquals(2, results.size)
        val partial = results.first() as FavoriteReleasesResult.Partial
        val final = results.last() as FavoriteReleasesResult.Success
        assertEquals("Show1", partial.items.single().titleRu)
        assertEquals(partial.items, final.items)
        assertEquals(2, final.favoriteSeriesCount)
        assertEquals(1, dao.writes)
        assertEquals(NOW, dao.getFavoriteReleaseCacheMetadata()!!.fetchedAt)
    }

    @Test
    fun slowFavoritesPublishPeriodicallyAndFlushPendingOnTimeout() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dao = CountingFavoritesDao(releaseDao)
        releaseDao = dao
        createRepository(
            pageHandler = { error("Unexpected request") },
            accountPageHandler = { batchAccount(4) },
            detailsHandler = { url ->
                when {
                    url.endsWith("show2/seasons") -> delay(100)
                    url.endsWith("show3/seasons") -> delay(450)
                    url.endsWith("show4/seasons") -> awaitCancellation()
                }
                batchSeason(url)
            },
            isAuthenticated = true,
            refreshTimeoutMillis = 500,
            favoriteDispatcher = dispatcher,
        )
        val publications = mutableListOf<Pair<Long, Int>>()
        favoritesRepository.observeFavoriteReleases().collect {
            val partial = it as FavoriteReleasesResult.Partial
            val persisted = dao.getFavoriteReleasesCache()
            assertEquals(
                partial.items.map { item ->
                    item.detailsUrl
                },
                persisted.map { row -> row.detailsUrl },
            )
            publications += testScheduler.currentTime to partial.items.size
        }
        assertEquals(listOf(0L to 1, 350L to 2, 500L to 3), publications)
        assertEquals(3, dao.writes)
        assertTrue(dao.getFavoriteReleaseCacheMetadata()!!.fetchedAt < NOW)
    }

    @Test
    fun cancellationAndInvalidationPreventLateCommits() = runTest {
        for (operation in listOf("cancel", "invalidate", "session", "parallel")) {
            val started = CompletableDeferred<Unit>()
            val resume = CompletableDeferred<Unit>()
            val calls = AtomicInteger()
            createRepository(
                pageHandler = { error("Unexpected request") },
                accountPageHandler = {
                    if (calls.incrementAndGet() == 1) {
                        started.complete(Unit)
                        resume.await()
                        batchAccount(2)
                    } else {
                        batchAccount(1)
                    }
                },
                detailsHandler = { batchSeason(it) },
                isAuthenticated = true,
            )
            favoritesRepository.invalidateCache()
            val first = async { favoritesRepository.observeFavoriteReleases().last() }
            started.await()
            when (operation) {
                "cancel" -> first.cancelAndJoin()
                "session" -> favoritesRepository.changeSession {}
                "invalidate" -> favoritesRepository.invalidateCache()
            }
            val fresh = favoritesRepository.observeFavoriteReleases().last()
            assertTrue(fresh is FavoriteReleasesResult.Success)
            resume.complete(Unit)
            if (operation != "cancel") {
                val late = first.await()
                if (operation == "parallel") {
                    assertEquals(fresh, late)
                } else {
                    assertTrue(late is FavoriteReleasesResult.Unavailable)
                }
            }
            assertEquals(listOf("Show1"), releaseDao.getFavoriteReleasesCache().map { it.titleRu })
        }
    }

    @Test
    fun failedSeriesKeepsOldRowsUntilCompleteRetry() = runTest {
        val dao = CountingFavoritesDao(releaseDao)
        releaseDao = dao
        seedStaleFavorite("https://www.lostfilm.today/series/old/season_1/episode_1/")
        var fail = true
        createRepository(
            pageHandler = { error("Unexpected request") },
            accountPageHandler = { batchAccount(2) },
            detailsHandler = {
                if (fail && it.endsWith("show2/seasons")) throw IOException("offline")
                batchSeason(it)
            },
            isAuthenticated = true,
        )
        val partial = favoritesRepository.observeFavoriteReleases().last()
            as FavoriteReleasesResult.Partial
        assertEquals(1, dao.reads)
        assertTrue(partial.items.any { "/old/" in it.detailsUrl })
        assertTrue(partial.items.any { "/show1/" in it.detailsUrl })
        fail = false
        val complete = favoritesRepository.observeFavoriteReleases().last()
            as FavoriteReleasesResult.Success
        assertEquals(listOf("Show1", "Show2"), complete.items.map { it.titleRu })
        assertEquals(
            listOf("Show1", "Show2"),
            releaseDao.getFavoriteReleasesCache().map {
                it.titleRu
            },
        )
        assertEquals(NOW, releaseDao.getFavoriteReleaseCacheMetadata()!!.fetchedAt)
    }

    // Keep real Room work outside virtual time, so a slow database cannot advance the batch clock.
    private class CountingFavoritesDao(private val delegate: ReleaseDao) : ReleaseDao by delegate {
        var reads = 0
        var metadataReads = 0
        var writes = 0

        override suspend fun getFavoriteReleaseCacheMetadata() =
            runBlocking { delegate.getFavoriteReleaseCacheMetadata() }.also { metadataReads++ }

        override suspend fun getFavoriteReleasesCache(): List<FavoriteReleaseCacheEntity> {
            reads++
            return runBlocking { delegate.getFavoriteReleasesCache() }
        }

        override suspend fun replaceFavoriteReleasesCache(
            items: List<FavoriteReleaseCacheEntity>,
            metadata: FavoriteReleaseCacheMetadataEntity,
        ) {
            writes++
            runBlocking { delegate.replaceFavoriteReleasesCache(items, metadata) }
        }

        override suspend fun upsertFavoriteReleasesCacheMetadata(
            metadata: FavoriteReleaseCacheMetadataEntity,
        ) = runBlocking { delegate.upsertFavoriteReleasesCacheMetadata(metadata) }
    }

    @Test
    fun overlappingRefreshesShareOnlyTheSeasonPage() = runTest {
        releaseDao = CountingFavoritesDao(releaseDao)
        val gate = CompletableDeferred<Unit>()
        var accounts = 0
        var seasons = 0
        createRepository(
            pageHandler = { error("Unexpected page") },
            accountPageHandler = {
                accounts++
                batchAccount(1)
            },
            favoriteDispatcher = StandardTestDispatcher(testScheduler),
            detailsHandler = {
                if (it.endsWith("/seasons")) {
                    seasons++
                    gate.await()
                }
                batchSeason(it)
            },
            isAuthenticated = true,
        )
        val home = async { favoritesRepository.observeFavoriteReleases().last() }
        val channel = async { favoritesRepository.observeFavoriteReleases().last() }
        testScheduler.runCurrent()
        gate.complete(Unit)
        assertTrue(home.await() is FavoriteReleasesResult.Success)
        assertEquals(home.await(), channel.await())
        assertEquals(2, accounts)
        assertEquals(1, seasons)
        assertEquals(listOf("Show1"), releaseDao.getFavoriteReleasesCache().map { it.titleRu })
    }

    @Test
    fun fastFavoriteBatch() = runTest {
        val delegate = releaseDao
        val dao = CountingFavoritesDao(delegate)
        releaseDao = dao
        createRepository(
            pageHandler = { error("Unexpected request") },
            accountPageHandler = { batchAccount(60) },
            favoriteDispatcher = StandardTestDispatcher(testScheduler),
            detailsHandler = { batchSeason(it) },
            isAuthenticated = true,
        )
        val results = favoritesRepository.observeFavoriteReleases().toList()
        val partials = results.filterIsInstance<FavoriteReleasesResult.Partial>()
        val successes = results.filterIsInstance<FavoriteReleasesResult.Success>()
        val rows = delegate.getFavoriteReleasesCache()
        assertEquals(60, rows.size)
        assertEquals((1..60).map { "Show$it" }, rows.map { it.titleRu })
        assertTrue(results.last() is FavoriteReleasesResult.Success)
        assertEquals(
            listOf(0, 2, 1, 1),
            listOf(dao.reads, dao.writes, partials.size, successes.size),
        )
    }

    @Test
    fun unrelatedMarkKeepsThreeShows() = checkMarkRequests(3)

    @Test
    fun unrelatedMarkKeepsThirtyShows() = checkMarkRequests(30)

    @Test
    fun favoriteMarkAndRemovalKeepOtherShows() = checkMarkRequests(3, favorite = true)

    private fun checkMarkRequests(count: Int, favorite: Boolean = false) = runTest {
        val requests = ConcurrentLinkedQueue<String>()
        val repository = createRepository(
            pageHandler = { error("Unexpected request") },
            accountPageHandler = {
                requests += it
                batchAccount(count)
            },
            detailsHandler = {
                requests += it
                if (it.endsWith(
                        "/seasons",
                    )
                ) {
                    batchSeason(it)
                } else {
                    seriesDetailsWithFavoriteState(false, true)
                }
            },
            watchedEpisodeMarksHandler = {
                requests += it
                """["${it}001002"]"""
            },
            markEpisodeHandler = { _, _, _, _ -> true },
            isAuthenticated = true,
        )
        suspend fun read(): FavoriteReleasesResult.Success {
            requests.clear()
            val results = favoritesRepository.observeFavoriteReleases().toList()
            return results.last() as FavoriteReleasesResult.Success
        }
        val first = read().items.first()
        assertEquals(1 + 2 * count, requests.size)
        read()
        assertEquals(0, requests.size)
        val url = if (favorite) first.detailsUrl else "/series/other/season_1/episode_1/"
        val id = if (favorite) "1001001001" else "9999001001"
        advanceClockBy(60_000L)
        for (target in listOf(true, false)) {
            assertEquals(target, repository.setEpisodeWatched(url, id, target))
            val result = read()
            assertEquals(0, requests.size)
            assertEquals(first.copy(isWatched = favorite && target), result.items.first())
            assertEquals(NOW, releaseDao.getFavoriteReleaseCacheMetadata()!!.fetchedAt)
            val filtered = favoritesRepository.observeFavoriteReleases(
                filter = ReleaseWatchFilter.Unwatched,
                latestOnly = true,
            ).last() as FavoriteReleasesResult.Success
            assertEquals(!(favorite && target), first in filtered.items)
            assertEquals(0, requests.size)
        }
    }

    @Test
    fun secondPageKeepsChangesInMemoryAndUnmarkOverridesOlderSeasonMarkup() = runTest {
        val dao = CountingFavoritesDao(releaseDao)
        releaseDao = dao
        val repository = createRepository(
            pageHandler = { error("Unexpected request") },
            accountPageHandler = { batchAccount(31) },
            detailsHandler = {
                when {
                    !it.endsWith("/seasons") -> seriesDetailsWithFavoriteState(false, true)
                    "show31/" in it -> batchSeason(
                        it,
                    ).replace("haveseen-btn", "haveseen-btn checked")
                    else -> batchSeason(it)
                }
            },
            watchedEpisodeMarksHandler = { """["${it}001001"]""" },
            markEpisodeHandler = { _, _, _, _ -> true },
            isAuthenticated = true,
        )
        suspend fun secondPage() = (
            favoritesRepository.observeFavoriteReleases(2).last()
                as FavoriteReleasesResult.Success
            ).items.single()

        val episode = secondPage()
        assertTrue(episode.isWatched)
        val reads = dao.reads
        for (target in listOf(false, true, false)) {
            assertEquals(
                target,
                repository.setEpisodeWatched(episode.detailsUrl, "1031001001", target),
            )
            assertEquals(target, secondPage().isWatched)
            assertEquals(reads, dao.reads)
        }
        advanceClockBy(15 * 60_000L)
        assertFalse(secondPage().isWatched)
    }

    @Test
    fun lateMarksCannotUndoConfirmedChange() = runTest {
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val repository = createRepository(
            pageHandler = { error("Unexpected request") },
            accountPageHandler = { batchAccount(1) },
            detailsHandler = {
                if (it.endsWith(
                        "/seasons",
                    )
                ) {
                    batchSeason(it)
                } else {
                    seriesDetailsWithFavoriteState(false, true)
                }
            },
            watchedEpisodeMarksHandler = {
                if (releaseDao.getFavoriteReleaseCacheMetadata() != null) {
                    started.complete(Unit)
                    finish.await()
                }
                """["1001001002"]"""
            },
            markEpisodeHandler = { _, _, _, _ -> true },
            isAuthenticated = true,
        )
        favoritesRepository.observeFavoriteReleases().last()
        val url = releaseDao.getFavoriteReleasesCache().single().detailsUrl
        advanceClockBy(31 * 60_000L)
        val refresh = async { favoritesRepository.observeFavoriteReleases().last() }
        started.await()
        assertEquals(true, repository.setEpisodeWatched(url, "1001001001", true))
        finish.complete(Unit)
        assertTrue(refresh.await() is FavoriteReleasesResult.Unavailable)
        assertTrue(releaseDao.getFavoriteReleasesCache().single().isWatched)
    }

    @Test
    fun lateConfirmationAfterClearCannotChangeReplacementRows() = runTest {
        seedFreshFavorites(NOW)
        val repository = createRepository(
            pageHandler = { error("Unexpected request") },
            detailsHandler = { seriesDetailsWithFavoriteState(false, true) },
            markEpisodeHandler = { _, _, _, _ ->
                val rows = releaseDao.getFavoriteReleasesCache()
                val metadata = releaseDao.getFavoriteReleaseCacheMetadata()!!
                favoritesRepository.invalidateCache()
                releaseDao.replaceFavoriteReleasesCache(rows, metadata)
                true
            },
            isAuthenticated = true,
        )
        val url = releaseDao.getFavoriteReleasesCache().first().detailsUrl
        assertNull(repository.setEpisodeWatched(url, "1001001001", true))
        assertTrue(!releaseDao.getFavoriteReleasesCache().first().isWatched)
    }

    private fun batchAccount(count: Int) = (1..count).joinToString(
        prefix = """<div class="serials-list-box">""",
        postfix = "</div>",
    ) {
        """<div class="serial-box"><div class="subscribe-box active"></div>
            <a class="body" href="/series/show$it"><span class="title-ru">Show$it</span></a></div>"""
    }

    private fun batchSeason(url: String): String {
        if (!url.endsWith("/seasons")) return "<html></html>"
        val slug = url.substringBeforeLast('/').substringAfterLast('/')
        val id = (1000 + slug.removePrefix("show").toInt()).toString()
        return favoriteSeriesSeasonsPageHtml(
            slug,
            id,
            listOf(SeasonEpisodeRow(1, 1, "Episode", "12.03.2026", "${id}001001")),
        )
    }

    @Test
    fun loadFavoriteReleases_returnsEmptySuccess_whenFavoriteSeriesPageHasNoActiveFavorites() =
        runTest {
            val accountRequests = mutableListOf<String>()
            val repository = createRepository(
                pageHandler = { fixture("new-page-1.html") },
                accountPageHandler = { path ->
                    accountRequests += path
                    when (path) {
                        "/my/type_1" -> """
                        <html>
                            <body>
                                <div class="serials-list-box">
                                    <div class="serial-box">
                                        <div class="subscribe-box" title="Добавить сериал в избранное" id="fav_1"></div>
                                        <a class="body" href="/series/example_show">
                                            <div class="title-ru">Пример шоу</div>
                                        </a>
                                    </div>
                                </div>
                            </body>
                        </html>
                        """.trimIndent()
                        else -> error("Unexpected account path $path")
                    }
                },
                isAuthenticated = true,
            )

            val result = favoritesRepository.observeFavoriteReleases().last()

            assertTrue(result is FavoriteReleasesResult.Success)
            result as FavoriteReleasesResult.Success
            assertTrue(result.items.isEmpty())
            assertEquals(0, result.favoriteSeriesCount)
            assertEquals(listOf("/my/type_1"), accountRequests)
        }

    @Test
    fun loadSeriesCatalog_favoritesExcludesUnfavoritedRows() = runTest {
        val requests = mutableListOf<Triple<Int, CatalogSort, SeriesStatus>>()
        val repository = createRepository(
            pageHandler = { error("Unexpected releases request") },
            seriesCatalogPageHandler = { pageNumber, sort, status ->
                requests += Triple(pageNumber, sort, status)
                """
                {"data":[
                    {"title":"Alpha","link":"/series/alpha","not_favorited":false},
                    {"title":"Other","link":"/series/other","not_favorited":true}
                ]}
                """.trimIndent()
            },
            isAuthenticated = true,
        )

        val result = repository.loadSeriesCatalog(
            2,
            CatalogSort.Alphabetical,
            SeriesStatus.Favorites,
        )

        assertEquals(
            listOf(Triple(2, CatalogSort.Alphabetical, SeriesStatus.Favorites)),
            requests,
        )
        assertEquals(listOf("Alpha"), (result as PageState.Content).items.map { it.titleRu })
    }

    @Test
    fun loadSeriesCatalog_favoritesRequiresSession() = runTest {
        val repository = createRepository(pageHandler = { error("Unexpected releases request") })

        val result = repository.loadSeriesCatalog(1, CatalogSort.Added, SeriesStatus.Favorites)

        assertTrue((result as PageState.Error).loginRequired)
    }

    @Test
    fun loadFavoriteReleases_buildsFeedFromFavoriteSeriesSeasons() = runTest {
        val accountRequests = mutableListOf<String>()
        val detailsRequests = ConcurrentLinkedQueue<String>()
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            accountPageHandler = { path ->
                accountRequests += path
                when (path) {
                    "/my/type_1" -> favoriteSeriesAccountPageHtml()
                    else -> error("Unexpected account path $path")
                }
            },
            detailsHandler = { requestedUrl ->
                detailsRequests += requestedUrl
                when (requestedUrl) {
                    "https://www.lostfilm.today/series/alpha" -> "<html><body></body></html>"

                    "https://www.lostfilm.today/series/alpha/seasons" ->
                        favoriteSeriesSeasonsPageHtml(
                            seriesSlug = "alpha",
                            serialId = "1001",
                            episodes = listOf(
                                SeasonEpisodeRow(
                                    seasonNumber = 1,
                                    episodeNumber = 2,
                                    episodeTitle = "Alpha Episode",
                                    releaseDateRu = "15.03.2026",
                                    episodeId = "1001001002",
                                ),
                                SeasonEpisodeRow(
                                    seasonNumber = null,
                                    episodeNumber = 3,
                                    episodeTitle = "Alpha Special",
                                    releaseDateRu = "",
                                    episodeId = "1001000003",
                                ),
                            ),
                        )
                    "https://www.lostfilm.today/series/alpha/season_1/episode_2/" ->
                        seriesEpisodeDetailsHtml(
                            playEpisodeId = "1001001002",
                        )

                    "https://www.lostfilm.today/series/beta" -> "<html><body></body></html>"

                    "https://www.lostfilm.today/series/beta/seasons" ->
                        favoriteSeriesSeasonsPageHtml(
                            seriesSlug = "beta",
                            serialId = "2003",
                            episodes = listOf(
                                SeasonEpisodeRow(
                                    seasonNumber = 3,
                                    episodeNumber = 1,
                                    episodeTitle = "Beta Episode",
                                    releaseDateRu = "14.03.2026",
                                    episodeId = "2003003001",
                                ),
                            ),
                        )

                    else -> error("Unexpected details request: $requestedUrl")
                }
            },
            isAuthenticated = true,
        )

        val result = favoritesRepository.observeFavoriteReleases().last()

        assertTrue(result is FavoriteReleasesResult.Success)
        result as FavoriteReleasesResult.Success
        assertEquals(listOf("/my/type_1"), accountRequests)
        assertEquals(
            listOf(
                "https://www.lostfilm.today/series/alpha/seasons",
                "https://www.lostfilm.today/series/alpha",
                "https://www.lostfilm.today/series/beta/seasons",
                "https://www.lostfilm.today/series/beta",
                "https://www.lostfilm.today/series/alpha/season_1/episode_2/",
            ).sorted(),
            detailsRequests.sorted(),
        )
        val feedDetails = result.items.map { it.detailsUrl }
        assertEquals(3, feedDetails.size)
        assertEquals(2, result.favoriteSeriesCount)
        assertTrue(
            feedDetails.contains("https://www.lostfilm.today/series/alpha/season_1/episode_2/"),
        )
        assertTrue(
            feedDetails.contains("https://www.lostfilm.today/series/beta/season_3/episode_1/"),
        )
        assertEquals(listOf("Alpha", "Beta", "Alpha"), result.items.map { it.titleRu })
        assertEquals(
            "https://www.lostfilm.today/series/alpha/additional/episode_3/",
            result.items.last().detailsUrl,
        )
        assertEquals("", result.items.last().releaseDateRu)
    }

    @Test
    fun loadFavoriteReleases_includesPublishedEpisodeAndExcludesFutureEpisodeAtMoscowMidnight() =
        runTest {
            val repository = createRepository(
                pageHandler = { fixture("new-page-1.html") },
                accountPageHandler = { path ->
                    when (path) {
                        "/my/type_1" -> favoriteSeriesAccountPageHtml()
                        else -> error("Unexpected account path $path")
                    }
                },
                detailsHandler = { requestedUrl ->
                    when (requestedUrl) {
                        "https://www.lostfilm.today/series/alpha" -> "<html><body></body></html>"

                        "https://www.lostfilm.today/series/alpha/seasons" ->
                            favoriteSeriesSeasonsPageHtml(
                                seriesSlug = "alpha",
                                serialId = "1001",
                                episodes = listOf(
                                    SeasonEpisodeRow(
                                        seasonNumber = 1,
                                        episodeNumber = 3,
                                        episodeTitle = "Future Episode",
                                        releaseDateRu = "16.03.2026",
                                        episodeId = "1001001003",
                                    ),
                                    SeasonEpisodeRow(
                                        seasonNumber = 1,
                                        episodeNumber = 2,
                                        episodeTitle = "Released Episode",
                                        releaseDateRu = "15.03.2026",
                                        episodeId = "1001001002",
                                    ),
                                ),
                            )
                        "https://www.lostfilm.today/series/alpha/season_1/episode_2/" ->
                            seriesEpisodeDetailsHtml(
                                playEpisodeId = "1001001002",
                            )

                        "https://www.lostfilm.today/series/beta" -> "<html><body></body></html>"

                        "https://www.lostfilm.today/series/beta/seasons" ->
                            favoriteSeriesSeasonsPageHtml(
                                seriesSlug = "beta",
                                serialId = "2003",
                                episodes = listOf(
                                    SeasonEpisodeRow(
                                        seasonNumber = 3,
                                        episodeNumber = 1,
                                        episodeTitle = "Beta Episode",
                                        releaseDateRu = "13.03.2026",
                                        episodeId = "2003003001",
                                    ),
                                ),
                            )

                        else -> error("Unexpected details request: $requestedUrl")
                    }
                },
                isAuthenticated = true,
                now = Instant.parse("2026-03-14T21:00:00Z").toEpochMilli(),
            )

            val results = favoritesRepository.observeFavoriteReleases().toList()
            val streamed = results.filterIsInstance<FavoriteReleasesResult.Partial>().flatMap {
                it.items
            }
            assertEquals(
                listOf("https://www.lostfilm.today/series/beta/season_3/episode_1/"),
                streamed.map {
                    it.detailsUrl
                },
            )
            val result = results.last()

            assertTrue(result is FavoriteReleasesResult.Success)
            result as FavoriteReleasesResult.Success
            assertEquals(
                listOf(
                    "https://www.lostfilm.today/series/alpha/season_1/episode_2/",
                    "https://www.lostfilm.today/series/beta/season_3/episode_1/",
                ),
                result.items.map { it.detailsUrl },
            )
        }

    @Test
    fun loadFavoriteReleases_ignoresEpisodesWithUnparseableReleaseDate() = runTest {
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            accountPageHandler = { path ->
                when (path) {
                    "/my/type_1" -> favoriteSeriesAccountPageHtml()
                    else -> error("Unexpected account path $path")
                }
            },
            detailsHandler = { requestedUrl ->
                when (requestedUrl) {
                    "https://www.lostfilm.today/series/alpha" -> "<html><body></body></html>"
                    "https://www.lostfilm.today/series/alpha/seasons" ->
                        favoriteSeriesSeasonsPageHtml(
                            seriesSlug = "alpha",
                            serialId = "1001",
                            episodes = listOf(
                                SeasonEpisodeRow(
                                    seasonNumber = 1,
                                    episodeNumber = 2,
                                    episodeTitle = "Unknown Date Episode",
                                    releaseDateRu = "скоро",
                                    episodeId = "1001001002",
                                ),
                            ),
                        )
                    "https://www.lostfilm.today/series/beta" -> "<html><body></body></html>"
                    "https://www.lostfilm.today/series/beta/seasons" ->
                        favoriteSeriesSeasonsPageHtml(
                            seriesSlug = "beta",
                            serialId = "2003",
                            episodes = listOf(
                                SeasonEpisodeRow(
                                    seasonNumber = 3,
                                    episodeNumber = 1,
                                    episodeTitle = "Beta Episode",
                                    releaseDateRu = "14.03.2026",
                                    episodeId = "2003003001",
                                ),
                            ),
                        )
                    else -> error("Unexpected details request: $requestedUrl")
                }
            },
            isAuthenticated = true,
        )

        val result = favoritesRepository.observeFavoriteReleases().last()

        assertTrue(result is FavoriteReleasesResult.Success)
        result as FavoriteReleasesResult.Success
        assertEquals(
            listOf("https://www.lostfilm.today/series/beta/season_3/episode_1/"),
            result.items.map { it.detailsUrl },
        )
    }

    @Test
    fun loadFavoriteReleases_ignoresSameDayEpisodesWithoutPlayEpisodeId() = runTest {
        val detailsRequests = mutableListOf<String>()
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            accountPageHandler = { path ->
                when (path) {
                    "/my/type_1" -> favoriteSeriesAccountPageHtml()
                    else -> error("Unexpected account path $path")
                }
            },
            detailsHandler = { requestedUrl ->
                detailsRequests += requestedUrl
                when (requestedUrl) {
                    "https://www.lostfilm.today/series/alpha" -> "<html><body></body></html>"
                    "https://www.lostfilm.today/series/alpha/seasons" ->
                        favoriteSeriesSeasonsPageHtml(
                            seriesSlug = "alpha",
                            serialId = "1001",
                            episodes = listOf(
                                SeasonEpisodeRow(
                                    seasonNumber = 1,
                                    episodeNumber = 2,
                                    episodeTitle = "Not Yet Released Today",
                                    releaseDateRu = "15.03.2026",
                                    episodeId = "1001001002",
                                ),
                            ),
                        )
                    "https://www.lostfilm.today/series/alpha/season_1/episode_2/" ->
                        seriesEpisodeDetailsHtml(
                            playEpisodeId = null,
                        )
                    "https://www.lostfilm.today/series/beta" -> "<html><body></body></html>"
                    "https://www.lostfilm.today/series/beta/seasons" ->
                        favoriteSeriesSeasonsPageHtml(
                            seriesSlug = "beta",
                            serialId = "2003",
                            episodes = listOf(
                                SeasonEpisodeRow(
                                    seasonNumber = 3,
                                    episodeNumber = 1,
                                    episodeTitle = "Released Episode",
                                    releaseDateRu = "14.03.2026",
                                    episodeId = "2003003001",
                                ),
                            ),
                        )
                    else -> error("Unexpected details request: $requestedUrl")
                }
            },
            isAuthenticated = true,
        )

        val result = favoritesRepository.observeFavoriteReleases().last()

        assertTrue(result is FavoriteReleasesResult.Success)
        result as FavoriteReleasesResult.Success
        assertEquals(
            listOf("https://www.lostfilm.today/series/beta/season_3/episode_1/"),
            result.items.map { it.detailsUrl },
        )
        assertTrue(
            detailsRequests.contains("https://www.lostfilm.today/series/alpha/season_1/episode_2/"),
        )
        assertFalse(
            detailsRequests.contains("https://www.lostfilm.today/series/beta/season_3/episode_1/"),
        )
    }

    @Test
    fun loadFavoriteReleases_marksWatchedEpisodesFromSeasonMarksResponse() = runTest {
        var pilotWatched = false
        val watchedMarksRequests = ConcurrentLinkedQueue<String>()
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            accountPageHandler = { path ->
                when (path) {
                    "/my/type_1" -> favoriteSeriesAccountPageHtml()
                    else -> error("Unexpected account path $path")
                }
            },
            detailsHandler = { requestedUrl ->
                when (requestedUrl) {
                    "https://www.lostfilm.today/series/alpha" -> "<html><body></body></html>"

                    "https://www.lostfilm.today/series/alpha/seasons" ->
                        favoriteSeriesSeasonsPageHtml(
                            seriesSlug = "alpha",
                            serialId = "1072",
                            episodes = listOf(
                                SeasonEpisodeRow(
                                    seasonNumber = 1,
                                    episodeNumber = 2,
                                    episodeTitle = "Alpha Episode",
                                    releaseDateRu = "15.03.2026",
                                    episodeId = "1072001002",
                                ),
                                SeasonEpisodeRow(
                                    seasonNumber = 1,
                                    episodeNumber = 1,
                                    episodeTitle = "Pilot",
                                    releaseDateRu = "14.03.2026",
                                    episodeId = "1072001001",
                                ),
                            ),
                        )
                    "https://www.lostfilm.today/series/alpha/season_1/episode_2/" ->
                        seriesEpisodeDetailsHtml(
                            playEpisodeId = "1072001002",
                        )

                    "https://www.lostfilm.today/series/beta" -> "<html><body></body></html>"

                    "https://www.lostfilm.today/series/beta/seasons" ->
                        favoriteSeriesSeasonsPageHtml(
                            seriesSlug = "beta",
                            serialId = "2088",
                            episodes = listOf(
                                SeasonEpisodeRow(
                                    seasonNumber = 3,
                                    episodeNumber = 1,
                                    episodeTitle = "Beta Episode",
                                    releaseDateRu = "13.03.2026",
                                    episodeId = "2088003001",
                                ),
                            ),
                        )

                    else -> error("Unexpected details request: $requestedUrl")
                }
            },
            watchedEpisodeMarksHandler = { serialId ->
                watchedMarksRequests += serialId
                when (serialId) {
                    "1072" -> if (pilotWatched) {
                        """["1072001002","1072001001"]"""
                    } else {
                        """["1072001002"]"""
                    }
                    "2088" -> "[]"
                    else -> error("Unexpected serial id $serialId")
                }
            },
            isAuthenticated = true,
        )

        val result = favoritesRepository.observeFavoriteReleases().last()

        assertTrue(result is FavoriteReleasesResult.Success)
        result as FavoriteReleasesResult.Success
        assertEquals(setOf("1072", "2088"), watchedMarksRequests.toSet())
        assertTrue(result.items.first { it.detailsUrl.endsWith("/season_1/episode_2/") }.isWatched)
        assertFalse(result.items.first { it.detailsUrl.endsWith("/season_1/episode_1/") }.isWatched)
        assertFalse(result.items.first { it.detailsUrl.endsWith("/season_3/episode_1/") }.isWatched)
        assertTrue(result.items.any { it.detailsUrl.endsWith("/season_1/episode_1/") })

        pilotWatched = true
        favoritesRepository.invalidateCache()

        val refreshed = favoritesRepository.observeFavoriteReleases().last()
            as FavoriteReleasesResult.Success
        assertTrue(
            refreshed.items.first {
                it.detailsUrl.endsWith("/season_1/episode_1/")
            }.isWatched,
        )
    }

    @Test
    fun loadFavoriteReleases_loadsWatchedMarksForOlderReleasesWithoutSeriesRootRequest() = runTest {
        val detailsRequests = mutableListOf<String>()
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            accountPageHandler = { path ->
                when (path) {
                    "/my/type_1" -> """
                        <html>
                            <body>
                                <div class="serials-list-box">
                                    <div class="serial-box">
                                        <img src="/Static/Images/1/Posters/icon.jpg" class="avatar" />
                                        <div class="subscribe-box active" id="fav_1"></div>
                                        <a class="body" href="/series/marshals">
                                            <div class="title-ru">Маршалы</div>
                                        </a>
                                    </div>
                                </div>
                            </body>
                        </html>
                    """.trimIndent()
                    else -> error("Unexpected account path $path")
                }
            },
            detailsHandler = { requestedUrl ->
                detailsRequests += requestedUrl
                when (requestedUrl) {
                    "https://www.lostfilm.today/series/marshals/seasons" ->
                        favoriteSeriesSeasonsPageHtml(
                            seriesSlug = "marshals",
                            serialId = "1072",
                            episodes = listOf(
                                SeasonEpisodeRow(
                                    seasonNumber = 1,
                                    episodeNumber = 4,
                                    episodeTitle = "The Gathering Storm",
                                    releaseDateRu = "15.02.2026",
                                    episodeId = "1072001004",
                                ),
                            ),
                        )
                    "https://www.lostfilm.today/series/marshals" -> error(
                        "Series root request should be skipped when marks exist",
                    )
                    else -> error("Unexpected details request: $requestedUrl")
                }
            },
            watchedEpisodeMarksHandler = { serialId ->
                assertEquals("1072", serialId)
                """["1072001004"]"""
            },
            isAuthenticated = true,
        )

        val result = favoritesRepository.observeFavoriteReleases().last()

        assertTrue(result is FavoriteReleasesResult.Success)
        result as FavoriteReleasesResult.Success
        assertEquals(
            listOf(
                "https://www.lostfilm.today/series/marshals/seasons",
            ),
            detailsRequests,
        )
        assertTrue(result.items.single().isWatched)
    }

    @Test
    fun loadFavoriteReleases_marksWatchedEpisodesFromSeriesRootGuide_whenSeasonMarksAreEmpty() =
        runTest {
            val detailsRequests = mutableListOf<String>()
            val repository = createRepository(
                pageHandler = { fixture("new-page-1.html") },
                accountPageHandler = { path ->
                    when (path) {
                        "/my/type_1" -> """
                        <html>
                            <body>
                                <div class="serials-list-box">
                                    <div class="serial-box">
                                        <img src="/Static/Images/1/Posters/icon.jpg" class="avatar" />
                                        <div class="subscribe-box active" id="fav_1"></div>
                                        <a class="body" href="/series/marshals">
                                            <div class="title-ru">Маршалы</div>
                                        </a>
                                    </div>
                                </div>
                            </body>
                        </html>
                        """.trimIndent()

                        else -> error("Unexpected account path $path")
                    }
                },
                detailsHandler = { requestedUrl ->
                    detailsRequests += requestedUrl
                    when (requestedUrl) {
                        "https://www.lostfilm.today/series/marshals" -> favoriteSeriesRootPageHtml(
                            seriesSlug = "marshals",
                            watchedEpisodeIds = setOf(
                                "1072001004",
                                "1072001003",
                                "1072001002",
                                "1072001001",
                            ),
                        )

                        "https://www.lostfilm.today/series/marshals/seasons" ->
                            favoriteSeriesSeasonsPageHtml(
                                seriesSlug = "marshals",
                                serialId = "1072",
                                episodes = listOf(
                                    SeasonEpisodeRow(
                                        seasonNumber = 1,
                                        episodeNumber = 4,
                                        episodeTitle = "The Gathering Storm",
                                        releaseDateRu = "15.03.2026",
                                        episodeId = "1072001004",
                                    ),
                                    SeasonEpisodeRow(
                                        seasonNumber = 1,
                                        episodeNumber = 3,
                                        episodeTitle = "Road to Nowhere",
                                        releaseDateRu = "14.03.2026",
                                        episodeId = "1072001003",
                                    ),
                                    SeasonEpisodeRow(
                                        seasonNumber = 1,
                                        episodeNumber = 2,
                                        episodeTitle = "Zone of Death",
                                        releaseDateRu = "10.03.2026",
                                        episodeId = "1072001002",
                                    ),
                                    SeasonEpisodeRow(
                                        seasonNumber = 1,
                                        episodeNumber = 1,
                                        episodeTitle = "Riya Wicioni",
                                        releaseDateRu = "04.03.2026",
                                        episodeId = "1072001001",
                                    ),
                                ),
                            )

                        "https://www.lostfilm.today/series/marshals/season_1/episode_4/" ->
                            seriesEpisodeDetailsHtml(
                                playEpisodeId = "1072001004",
                            )
                        else -> error("Unexpected details request: $requestedUrl")
                    }
                },
                watchedEpisodeMarksHandler = { "[]" },
                isAuthenticated = true,
            )

            val result = favoritesRepository.observeFavoriteReleases().last()

            assertTrue(result is FavoriteReleasesResult.Success)
            result as FavoriteReleasesResult.Success
            assertEquals(
                listOf(
                    "https://www.lostfilm.today/series/marshals/seasons",
                    "https://www.lostfilm.today/series/marshals",
                    "https://www.lostfilm.today/series/marshals/season_1/episode_4/",
                ),
                detailsRequests,
            )
            assertEquals(
                listOf(
                    "https://www.lostfilm.today/series/marshals/season_1/episode_4/",
                    "https://www.lostfilm.today/series/marshals/season_1/episode_3/",
                    "https://www.lostfilm.today/series/marshals/season_1/episode_2/",
                    "https://www.lostfilm.today/series/marshals/season_1/episode_1/",
                ),
                result.items.map { it.detailsUrl },
            )
            assertTrue(result.items.all { it.isWatched })
        }

    @Test
    fun loadFavoriteReleases_keepsOnlyLatestSeasonPerSeries() = runTest {
        val dateFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
        val alphaEpisodes = buildList {
            addAll(
                (1..5).map { episodeNumber ->
                    SeasonEpisodeRow(
                        seasonNumber = 1,
                        episodeNumber = episodeNumber,
                        episodeTitle = "Alpha Season 1 Episode $episodeNumber",
                        releaseDateRu = LocalDate.of(2026, 1, episodeNumber).format(dateFormatter),
                        episodeId = "1001001${episodeNumber.toString().padStart(3, '0')}",
                    )
                },
            )
            addAll(
                (1..5).map { episodeNumber ->
                    SeasonEpisodeRow(
                        seasonNumber = 2,
                        episodeNumber = episodeNumber,
                        episodeTitle = "Alpha Season 2 Episode $episodeNumber",
                        releaseDateRu = LocalDate.of(2026, 2, episodeNumber).format(dateFormatter),
                        episodeId = "1001002${episodeNumber.toString().padStart(3, '0')}",
                    )
                },
            )
        }
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            accountPageHandler = { path ->
                when (path) {
                    "/my/type_1" -> favoriteSeriesAccountPageHtml()
                    else -> error("Unexpected account path $path")
                }
            },
            detailsHandler = { requestedUrl ->
                when (requestedUrl) {
                    "https://www.lostfilm.today/series/alpha" -> "<html><body></body></html>"
                    "https://www.lostfilm.today/series/alpha/seasons" ->
                        favoriteSeriesSeasonsPageHtml(
                            seriesSlug = "alpha",
                            serialId = "1001",
                            episodes = alphaEpisodes,
                        )
                    "https://www.lostfilm.today/series/beta" -> "<html><body></body></html>"
                    "https://www.lostfilm.today/series/beta/seasons" ->
                        favoriteSeriesSeasonsPageHtml(
                            seriesSlug = "beta",
                            serialId = "2003",
                            episodes = emptyList(),
                        )
                    else -> error("Unexpected details request: $requestedUrl")
                }
            },
            isAuthenticated = true,
        )

        val result = favoritesRepository.observeFavoriteReleases().last()

        assertTrue(result is FavoriteReleasesResult.Success)
        result as FavoriteReleasesResult.Success
        assertEquals(
            listOf(
                "https://www.lostfilm.today/series/alpha/season_2/episode_5/",
                "https://www.lostfilm.today/series/alpha/season_2/episode_4/",
                "https://www.lostfilm.today/series/alpha/season_2/episode_3/",
                "https://www.lostfilm.today/series/alpha/season_2/episode_2/",
                "https://www.lostfilm.today/series/alpha/season_2/episode_1/",
            ),
            result.items.map { it.detailsUrl },
        )
        assertEquals(listOf(0, 1, 2, 3, 4), result.items.map { it.positionInPage })
    }

    @Test
    fun loadFavoriteReleases_limitsMostRecentItems() = runTest {
        val favoritesLimit = 30
        val totalSeries = favoritesLimit + 5
        val dateFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
        val startDate = LocalDate.of(2026, 2, 1)
        val accountPageHtml = buildString {
            appendLine("<html>")
            appendLine("  <body>")
            appendLine("    <div class=\"serials-list-box\">")
            repeat(totalSeries) { index ->
                appendLine("      <div class=\"serial-box\">")
                appendLine(
                    "        <img src=\"/Static/Images/$index/Posters/icon.jpg\" class=\"avatar\" />",
                )
                appendLine(
                    "        <div class=\"subscribe-box active\" title=\"Сериал добавлен в избранное\" id=\"fav_$index\"></div>",
                )
                appendLine("        <a class=\"body\" href=\"/series/series$index\">")
                appendLine("          <div class=\"title-ru\">Series $index</div>")
                appendLine("        </a>")
                appendLine("      </div>")
            }
            appendLine("    </div>")
            appendLine("  </body>")
            appendLine("</html>")
        }
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            accountPageHandler = { path ->
                when (path) {
                    "/my/type_1" -> accountPageHtml
                    else -> error("Unexpected account path $path")
                }
            },
            detailsHandler = { requestedUrl ->
                when {
                    requestedUrl.startsWith("https://www.lostfilm.today/series/series") &&
                        requestedUrl.endsWith("/seasons") -> {
                        val slug = requestedUrl
                            .removePrefix("https://www.lostfilm.today/series/")
                            .removeSuffix("/seasons")
                        val index = slug.removePrefix("series").toInt()
                        favoriteSeriesSeasonsPageHtml(
                            seriesSlug = slug,
                            serialId = (1001 + index).toString(),
                            episodes = listOf(
                                SeasonEpisodeRow(
                                    seasonNumber = 1,
                                    episodeNumber = 1,
                                    episodeTitle = "Series $index Episode 1",
                                    releaseDateRu = startDate.plusDays(
                                        index.toLong(),
                                    ).format(dateFormatter),
                                    episodeId = "${1001 + index}001001",
                                ),
                            ),
                        )
                    }
                    requestedUrl.startsWith(
                        "https://www.lostfilm.today/series/series",
                    ) -> "<html><body></body></html>"
                    else -> error("Unexpected details request: $requestedUrl")
                }
            },
            watchedEpisodeMarksHandler = { serialId -> """["$serialId"]""" },
            isAuthenticated = true,
        )

        val result = favoritesRepository.observeFavoriteReleases().last()

        assertTrue(result is FavoriteReleasesResult.Success)
        result as FavoriteReleasesResult.Success
        assertEquals(favoritesLimit, result.items.size)
        val latestIndex = totalSeries - 1
        val oldestIndex = totalSeries - favoritesLimit
        assertEquals(
            "https://www.lostfilm.today/series/series$latestIndex/season_1/episode_1/",
            result.items.first().detailsUrl,
        )
        assertEquals(
            "https://www.lostfilm.today/series/series$oldestIndex/season_1/episode_1/",
            result.items.last().detailsUrl,
        )
        assertFalse(
            result.items.any {
                it.detailsUrl.endsWith("/series${oldestIndex - 1}/season_1/episode_1/")
            },
        )
    }

    @Test
    fun loadFavoriteReleases_returnsUnavailable_whenFavoriteSeriesPageFails() = runTest {
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            accountPageHandler = { throw IOException("offline") },
            isAuthenticated = true,
        )

        val result = favoritesRepository.observeFavoriteReleases().last()

        assertTrue(result is FavoriteReleasesResult.Unavailable)
    }

    @Test
    fun loadFavoriteReleases_cancelsTimedOutRefreshWithoutPersistingIt() = runTest {
        var cancelled = false
        createRepository(
            pageHandler = { fixture("new-page-1.html") },
            accountPageHandler = {
                try {
                    awaitCancellation()
                } finally {
                    cancelled = true
                }
            },
            isAuthenticated = true,
            refreshTimeoutMillis = 250,
        )

        assertTrue(
            favoritesRepository.observeFavoriteReleases().last() is
                FavoriteReleasesResult.Unavailable,
        )
        assertTrue(cancelled)
        assertNull(releaseDao.getFavoriteReleaseCacheMetadata())
    }

    @Test
    fun loadFavoriteReleases_timeoutPersistsNewAndCachedItems() = runTest {
        val existingUrl = "https://www.lostfilm.today/series/previous/season_1/episode_1/"
        seedStaleFavorite(existingUrl)
        val slowSeriesCancelled = CompletableDeferred<Unit>()
        createRepository(
            pageHandler = { fixture("new-page-1.html") },
            accountPageHandler = { path ->
                assertEquals("/my/type_1", path)
                favoriteSeriesAccountPageHtml()
            },
            detailsHandler = { url ->
                when {
                    url.endsWith("/alpha/seasons") -> favoriteSeriesSeasonsPageHtml(
                        seriesSlug = "alpha",
                        serialId = "1001",
                        episodes = listOf(
                            SeasonEpisodeRow(1, 2, "Alpha Episode", "01.03.2026", "1001001002"),
                        ),
                    )
                    url.endsWith("/beta/seasons") -> try {
                        awaitCancellation()
                    } finally {
                        slowSeriesCancelled.complete(Unit)
                    }
                    url.endsWith("/alpha") -> "<html><body></body></html>"
                    else -> error("Unexpected URL $url")
                }
            },
            watchedEpisodeMarksHandler = { "[]" },
            isAuthenticated = true,
            refreshTimeoutMillis = 3_000,
        )

        var persistedDuringRefresh = false
        val results = favoritesRepository.observeFavoriteReleases().onEach { result ->
            if (result is FavoriteReleasesResult.Partial &&
                result.items.any { it.titleRu == "Alpha" } &&
                !slowSeriesCancelled.isCompleted
            ) {
                persistedDuringRefresh =
                    releaseDao.getFavoriteReleasesCache().any { it.titleRu == "Alpha" }
            }
        }.toList()
        assertTrue(persistedDuringRefresh)
        val visible = (results.last() as FavoriteReleasesResult.Partial).items

        assertTrue(visible.any { it.titleRu == "Alpha" })
        val persisted = releaseDao.getFavoriteReleasesCache().map { it.detailsUrl }
        assertTrue(existingUrl in persisted)
        assertTrue(persisted.any { it.contains("/alpha/season_1/episode_2/") })

        createRepository(
            pageHandler = { error("Unexpected list fetch") },
            accountPageHandler = { """<div class="serials-list-box"></div>""" },
            isAuthenticated = true,
        )
        val refreshed = favoritesRepository.observeFavoriteReleases().last()
        assertTrue(refreshed is FavoriteReleasesResult.Success)
        refreshed as FavoriteReleasesResult.Success
        assertTrue(refreshed.items.isEmpty())
    }

    @Test
    fun loadFavoriteReleases_servesFromRoomCache_whenCacheIsFresh() = runTest {
        seedFreshFavorites(NOW - 5 * 60 * 1000L)
    }

    @Test
    fun loadFavoriteReleases_keepsOriginalFetchedAt_whenPagingFromMemory() = runTest {
        val fetchedAt = NOW - 60_000L
        seedFreshFavorites(fetchedAt)

        val result = favoritesRepository.observeFavoriteReleases(pageNumber = 2).last()
        assertTrue(result is FavoriteReleasesResult.Success)
        assertEquals(fetchedAt, releaseDao.getFavoriteReleaseCacheMetadata()?.fetchedAt)
    }

    private suspend fun seedFreshFavorites(cachedFetchedAt: Long) {
        releaseDao.replaceFavoriteReleasesCache(
            items = listOf(
                FavoriteReleaseCacheEntity(
                    detailsUrl = "https://www.lostfilm.today/series/alpha/season_1/episode_2/",
                    kind = "SERIES",
                    titleRu = "Alpha",
                    episodeTitleRu = "Alpha Episode",
                    seasonNumber = 1,
                    episodeNumber = 2,
                    releaseDateRu = "14.03.2026",
                    posterUrl = "",
                    positionInList = 0,
                    fetchedAt = cachedFetchedAt,
                    isWatched = false,
                ),
            ),
            metadata = FavoriteReleaseCacheMetadataEntity(
                fetchedAt = cachedFetchedAt,
                favoriteSeriesCount = 1,
                itemCount = 1,
            ),
        )
        // Network should NOT be touched — account page handler would error if called.
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            accountPageHandler = { error("Room cache should prevent network fan-out") },
            isAuthenticated = true,
        )

        val result = favoritesRepository.observeFavoriteReleases().last()

        assertTrue(result is FavoriteReleasesResult.Success)
        result as FavoriteReleasesResult.Success
        assertEquals(1, result.items.size)
        assertEquals("Alpha", result.items.first().titleRu)
        assertEquals(1, result.favoriteSeriesCount)
    }

    @Test
    fun loadFavoriteReleases_refreshesCacheCreatedBeforeWatchedInvalidationFix() = runTest {
        val preferences = ApplicationProvider.getApplicationContext<android.content.Context>()
            .getSharedPreferences(
                "favorite-cache-upgrade-test",
                android.content.Context.MODE_PRIVATE,
            )
        preferences.edit().clear().putBoolean("session_cache_initialized", true).commit()
        releaseDao.replaceFavoriteReleasesCache(
            items = emptyList(),
            metadata = FavoriteReleaseCacheMetadataEntity(
                fetchedAt = NOW,
                favoriteSeriesCount = 1,
                itemCount = 0,
            ),
        )
        createRepository(
            pageHandler = { error("Unexpected page request") },
            accountPageHandler = { """<div class="serials-list-box"></div>""" },
            isAuthenticated = true,
            cachePreferences = preferences,
        )

        val result = favoritesRepository.observeFavoriteReleases().last()
            as FavoriteReleasesResult.Success

        assertEquals(0, result.favoriteSeriesCount)
    }

    @Test
    fun latestFavoriteEpisodesApplyToPartialAndFinalFeedWithoutDroppingCachedEpisodes() = runTest {
        createRepository(
            pageHandler = { error("Unexpected request") },
            accountPageHandler = { favoriteSeriesAccountPageHtml() },
            detailsHandler = { url ->
                if (url.endsWith("/seasons")) {
                    val slug = url.substringBeforeLast('/').substringAfterLast('/')
                    val id = if (slug == "alpha") "1001" else "2003"
                    favoriteSeriesSeasonsPageHtml(
                        slug,
                        id,
                        listOf(
                            SeasonEpisodeRow(1, 1, "Первый", "12.03.2026", "${id}001001"),
                            SeasonEpisodeRow(1, 2, "Второй", "14.03.2026", "${id}001002"),
                        ),
                    )
                } else {
                    "<html></html>"
                }
            },
            isAuthenticated = true,
        )

        val results = favoritesRepository.observeFavoriteReleases(latestOnly = true).toList()
        val partials = results.filterIsInstance<FavoriteReleasesResult.Partial>()
        assertTrue(partials.isNotEmpty())
        partials.forEach { partial ->
            assertTrue(partial.items.isNotEmpty())
            assertTrue(partial.items.all { it.episodeNumber == 2 })
            assertEquals(partial.items.size, partial.items.distinctBy { it.titleRu }.size)
        }
        val result = results.last() as FavoriteReleasesResult.Success
        assertEquals(listOf(2, 2), result.items.map { it.episodeNumber })
        val all = favoritesRepository.observeFavoriteReleases().last()
            as FavoriteReleasesResult.Success
        assertEquals(listOf(2, 2, 1, 1), all.items.map { it.episodeNumber })
    }

    @Test
    fun latestFavoriteEpisodesGroupAfterWatchFilterAndBeforePaging() = runTest {
        createRepository(pageHandler = { error("Unexpected request") }, isAuthenticated = true)
        val items = (1..31).flatMap { series ->
            listOf(2, 1).map { episode ->
                FavoriteReleaseCacheEntity(
                    detailsUrl = "/series/show$series/season_1/episode_$episode/",
                    kind = "SERIES", titleRu = "Одно название", episodeTitleRu = null,
                    seasonNumber = 1, episodeNumber = episode, releaseDateRu = "14.03.2026",
                    posterUrl = "", positionInList = series * 2 - episode, fetchedAt = NOW,
                    isWatched = episode == 2,
                )
            }
        }
        releaseDao.replaceFavoriteReleasesCache(
            items,
            FavoriteReleaseCacheMetadataEntity(
                fetchedAt = NOW,
                favoriteSeriesCount = 31,
                itemCount = items.size,
            ),
        )

        val first = favoritesRepository.observeFavoriteReleases(latestOnly = true)
            .last() as FavoriteReleasesResult.Success
        val second = favoritesRepository.observeFavoriteReleases(2, latestOnly = true)
            .last() as FavoriteReleasesResult.Success
        assertTrue(first.hasNextPage)
        assertFalse(second.hasNextPage)
        assertEquals(30, first.items.size)
        assertEquals(30, second.items.single().positionInPage)
        assertEquals(
            items.filter { it.isWatched }.map { it.detailsUrl },
            (first.items + second.items).map { it.detailsUrl },
        )

        val unwatched = favoritesRepository.observeFavoriteReleases(
            filter = ReleaseWatchFilter.Unwatched,
            latestOnly = true,
        ).last() as FavoriteReleasesResult.Success
        assertEquals(
            items.filterNot { it.isWatched }.take(30).map { it.detailsUrl },
            unwatched.items.map { it.detailsUrl },
        )
        val all = favoritesRepository.observeFavoriteReleases().last()
            as FavoriteReleasesResult.Success
        assertEquals(items.take(30).map { it.detailsUrl }, all.items.map { it.detailsUrl })
    }

    @Test
    fun loadFavoriteReleases_filtersWatchedBeforePaging() = runTest {
        createRepository(pageHandler = { error("Unexpected request") }, isAuthenticated = true)
        val items = (1..61).map { episode ->
            FavoriteReleaseCacheEntity(
                detailsUrl = "https://www.lostfilm.today/series/alpha/season_1/episode_$episode/",
                kind = "SERIES", titleRu = "Alpha", episodeTitleRu = null,
                seasonNumber = 1, episodeNumber = episode, releaseDateRu = "14.03.2026",
                posterUrl = "", positionInList = episode - 1, fetchedAt = NOW,
                isWatched =
                episode <= 30,
            )
        }
        releaseDao.replaceFavoriteReleasesCache(
            items,
            FavoriteReleaseCacheMetadataEntity(
                fetchedAt = NOW,
                favoriteSeriesCount = 1,
                itemCount = items.size,
            ),
        )

        val first = favoritesRepository.observeFavoriteReleases(
            filter = ReleaseWatchFilter.Unwatched,
        ).last() as FavoriteReleasesResult.Success
        val second = favoritesRepository.observeFavoriteReleases(
            2,
            filter = ReleaseWatchFilter.Unwatched,
        ).last() as FavoriteReleasesResult.Success
        assertEquals((31..60).toList(), first.items.map { it.episodeNumber })
        assertTrue(first.hasNextPage)
        assertEquals(listOf(61), second.items.map { it.episodeNumber })
        assertFalse(second.hasNextPage)
        val all = favoritesRepository.observeFavoriteReleases().last()
            as FavoriteReleasesResult.Success
        assertEquals((1..30).toList(), all.items.map { it.episodeNumber })
        val watched = favoritesRepository.observeFavoriteReleases(
            filter = ReleaseWatchFilter.Watched,
        )
            .last() as FavoriteReleasesResult.Success
        assertEquals((1..30).toList(), watched.items.map { it.episodeNumber })
        assertFalse(watched.hasNextPage)
    }

    @Test
    fun switchingSessions_doesNotServeFreshFavoritesFromPreviousAccount() = runTest {
        createRepository(
            pageHandler = { fixture("new-page-1.html") },
            accountPageHandler = { """<div class="serials-list-box"></div>""" },
            isAuthenticated = true,
        )
        releaseDao.replaceFavoriteReleasesCache(
            items = emptyList(),
            metadata = FavoriteReleaseCacheMetadataEntity(
                fetchedAt = NOW,
                favoriteSeriesCount = 7,
                itemCount = 0,
            ),
        )
        val previous = favoritesRepository.observeFavoriteReleases().last()
            as FavoriteReleasesResult.Success
        assertEquals(7, previous.favoriteSeriesCount)

        favoritesRepository.changeSession {}

        assertEquals(null, releaseDao.getFavoriteReleaseCacheMetadata())
        val current = favoritesRepository.observeFavoriteReleases().last()
            as FavoriteReleasesResult.Success
        assertEquals(0, current.favoriteSeriesCount)
        assertTrue(current.items.isEmpty())
    }

    @Test
    fun loadFavoriteReleases_refreshesFreshLegacyCache() = runTest {
        releaseDao.replaceFavoriteReleasesCache(
            items = listOf(
                FavoriteReleaseCacheEntity(
                    detailsUrl = "https://www.lostfilm.today/series/alpha/season_1/episode_2/",
                    kind = ReleaseKind.SERIES.name,
                    titleRu = "Alpha",
                    episodeTitleRu = null,
                    seasonNumber = 1,
                    episodeNumber = 2,
                    releaseDateRu = "14.03.2026",
                    posterUrl = "https://image.tmdb.org/t/p/w500/legacy.jpg",
                    positionInList = 0,
                    fetchedAt = NOW,
                    isWatched = false,
                ),
            ),
            metadata = FavoriteReleaseCacheMetadataEntity(
                fetchedAt = NOW,
                favoriteSeriesCount = 1,
                itemCount = 1,
            ),
        )
        createRepository(
            pageHandler = { error("Unexpected list fetch") },
            accountPageHandler = { """<div class="serials-list-box"></div>""" },
            isAuthenticated = true,
        )

        val results = favoritesRepository.observeFavoriteReleases().toList()

        assertTrue(results.first() is FavoriteReleasesResult.Partial)
        assertTrue((results.last() as FavoriteReleasesResult.Success).items.isEmpty())
        assertTrue(releaseDao.getFavoriteReleasesCache().isEmpty())
    }

    @Test
    fun loadFavoriteReleases_persistsToRoomCache_afterSuccessfulFanOut() = runTest {
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            accountPageHandler = { path ->
                when (path) {
                    "/my/type_1" -> favoriteSeriesAccountPageHtml()
                    else -> error("Unexpected account path $path")
                }
            },
            detailsHandler = { requestedUrl ->
                when (requestedUrl) {
                    "https://www.lostfilm.today/series/alpha" -> "<html><body></body></html>"
                    "https://www.lostfilm.today/series/alpha/seasons" ->
                        favoriteSeriesSeasonsPageHtml(
                            seriesSlug = "alpha",
                            serialId = "1001",
                            episodes = listOf(
                                SeasonEpisodeRow(
                                    seasonNumber = 1,
                                    episodeNumber = 2,
                                    episodeTitle = "Alpha Episode",
                                    releaseDateRu = "14.03.2026",
                                    episodeId = "1001001002",
                                ),
                            ),
                        )
                    "https://www.lostfilm.today/series/beta" -> "<html><body></body></html>"
                    "https://www.lostfilm.today/series/beta/seasons" ->
                        favoriteSeriesSeasonsPageHtml(
                            seriesSlug = "beta",
                            serialId = "2003",
                            episodes = listOf(
                                SeasonEpisodeRow(
                                    seasonNumber = 3,
                                    episodeNumber = 1,
                                    episodeTitle = "Beta Episode",
                                    releaseDateRu = "13.03.2026",
                                    episodeId = "2003003001",
                                ),
                            ),
                        )
                    else -> error("Unexpected details request: $requestedUrl")
                }
            },
            isAuthenticated = true,
        )

        favoritesRepository.observeFavoriteReleases().last()

        // Verify data was persisted to Room.
        val roomMetadata = releaseDao.getFavoriteReleaseCacheMetadata()
        assertNotNull(roomMetadata)
        assertEquals(2, roomMetadata!!.favoriteSeriesCount)
        assertEquals(2, roomMetadata.itemCount)
        val roomItems = releaseDao.getFavoriteReleasesCache()
        assertEquals(2, roomItems.size)
        assertEquals(
            listOf(
                "https://www.lostfilm.today/series/alpha/season_1/episode_2/",
                "https://www.lostfilm.today/series/beta/season_3/episode_1/",
            ),
            roomItems.map { it.detailsUrl },
        )
    }

    // Shared scenario for the published-today cache tests: Alpha has a same-day episode whose
    // publication check is served by [todayHandler]; Beta has a regular earlier episode.
    private fun publishedTodayCacheRepository(
        todayDetailRequests: AtomicInteger,
        todayHandler: () -> String,
        recordRequest: (String) -> Unit = {},
    ) = createRepository(
        pageHandler = { fixture("new-page-1.html") },
        accountPageHandler = { path ->
            recordRequest(path)
            when (path) {
                "/my/type_1" -> favoriteSeriesAccountPageHtml()
                else -> error("Unexpected account path $path")
            }
        },
        detailsHandler = { requestedUrl ->
            recordRequest(requestedUrl.removePrefix("https://www.lostfilm.today"))
            when (requestedUrl) {
                "https://www.lostfilm.today/series/alpha" -> "<html><body></body></html>"
                "https://www.lostfilm.today/series/alpha/seasons" ->
                    favoriteSeriesSeasonsPageHtml(
                        seriesSlug = "alpha",
                        serialId = "1001",
                        episodes = listOf(
                            SeasonEpisodeRow(
                                seasonNumber = 1,
                                episodeNumber = 2,
                                episodeTitle = "Alpha Episode",
                                releaseDateRu = "15.03.2026",
                                episodeId = "1001001002",
                            ),
                        ),
                    )
                "https://www.lostfilm.today/series/alpha/season_1/episode_2/" -> {
                    todayDetailRequests.incrementAndGet()
                    todayHandler()
                }
                "https://www.lostfilm.today/series/beta" -> "<html><body></body></html>"
                "https://www.lostfilm.today/series/beta/seasons" ->
                    favoriteSeriesSeasonsPageHtml(
                        seriesSlug = "beta",
                        serialId = "2003",
                        episodes = listOf(
                            SeasonEpisodeRow(
                                seasonNumber = 3,
                                episodeNumber = 1,
                                episodeTitle = "Beta Episode",
                                releaseDateRu = "14.03.2026",
                                episodeId = "2003003001",
                            ),
                        ),
                    )
                else -> error("Unexpected details request: $requestedUrl")
            }
        },
        watchedEpisodeMarksHandler = { serialId ->
            recordRequest("marks/$serialId")
            "[]"
        },
        isAuthenticated = true,
    )

    private fun FavoriteReleasesResult.Success.todayItemOrNull() = items.firstOrNull {
        it.detailsUrl == "https://www.lostfilm.today/series/alpha/season_1/episode_2/"
    }

    @Test
    fun switchingSessions_rechecksTodaysPublicationBeforeCacheExpiry() = runTest {
        val requests = AtomicInteger(0)
        var released = false
        publishedTodayCacheRepository(
            todayDetailRequests = requests,
            todayHandler = {
                seriesEpisodeDetailsHtml(playEpisodeId = if (released) "1001001002" else null)
            },
        )
        val previous = favoritesRepository.observeFavoriteReleases().last()
            as FavoriteReleasesResult.Success
        assertNull(previous.todayItemOrNull())

        favoritesRepository.changeSession { released = true }

        val current = favoritesRepository.observeFavoriteReleases().last()
            as FavoriteReleasesResult.Success
        assertNotNull(current.todayItemOrNull())
        assertEquals(2, requests.get())
    }

    @Test
    fun favorites_refreshesSeasonPagesBeforeMarksAndPublicationChecksExpire() = runTest {
        val requests = ConcurrentLinkedQueue<String>()
        publishedTodayCacheRepository(
            todayDetailRequests = AtomicInteger(),
            todayHandler = { seriesEpisodeDetailsHtml(playEpisodeId = null) },
            recordRequest = { requests.add(it) },
        )
        val pages = listOf("/my/type_1", "/series/alpha/seasons", "/series/beta/seasons")
        // Empty marks trigger a fallback to each series page. Only Alpha airs today.
        val fullRefresh = pages + listOf(
            "marks/1001",
            "marks/2003",
            "/series/alpha",
            "/series/beta",
            "/series/alpha/season_1/episode_2/",
        )

        suspend fun checkRequests(expected: List<String>) {
            requests.clear()
            val result = favoritesRepository.observeFavoriteReleases().last()
                as FavoriteReleasesResult.Success
            assertNull(result.todayItemOrNull())
            assertEquals(expected.sorted(), requests.sorted())
        }

        checkRequests(fullRefresh)
        checkRequests(emptyList())
        advanceClockBy(60_000L)
        val beta = releaseDao.getFavoriteReleasesCache().single()
        assertTrue(
            favoritesRepository.applyWatched(
                favoritesRepository.readRevision(),
                EpisodeWatchedChange(beta.detailsUrl, "2003003001", true),
            ),
        )
        advanceClockBy(14 * 60 * 1000L)
        checkRequests(pages)
        assertTrue(releaseDao.getFavoriteReleasesCache().single().isWatched)
        advanceClockBy(15 * 60 * 1000L)
        checkRequests(fullRefresh)
    }

    @Test
    fun loadFavoriteReleases_refetchesPublishedTodayAfterTtlExpires() = runTest {
        val todayDetailRequests = AtomicInteger(0)
        var released = false
        publishedTodayCacheRepository(
            todayDetailRequests = todayDetailRequests,
            todayHandler = {
                seriesEpisodeDetailsHtml(
                    playEpisodeId = if (released) "1001001002" else null,
                )
            },
        )

        val first = favoritesRepository.observeFavoriteReleases().last()
            as FavoriteReleasesResult.Success
        assertNull(first.todayItemOrNull())
        assertEquals(1, todayDetailRequests.get())

        released = true
        val tooEarly = favoritesRepository.observeFavoriteReleases().last()
            as FavoriteReleasesResult.Success
        assertNull(tooEarly.todayItemOrNull())
        assertEquals(1, todayDetailRequests.get())

        advanceClockBy(31 * 60 * 1000L)
        val afterExpiry = favoritesRepository.observeFavoriteReleases().last()
            as FavoriteReleasesResult.Success
        assertNotNull(afterExpiry.todayItemOrNull())
        assertEquals(2, todayDetailRequests.get())
    }

    @Test
    fun loadFavoriteReleases_publishedTodayNetworkErrorIsNotCached() = runTest {
        val todayDetailRequests = AtomicInteger(0)
        var released = false
        var networkFails = true
        publishedTodayCacheRepository(
            todayDetailRequests = todayDetailRequests,
            todayHandler = {
                if (networkFails) {
                    throw IOException("offline")
                }
                seriesEpisodeDetailsHtml(
                    playEpisodeId = if (released) "1001001002" else null,
                )
            },
        )

        val firstResults = favoritesRepository.observeFavoriteReleases().toList()
        val first = firstResults.last() as FavoriteReleasesResult.Partial
        assertNull(
            first.items.firstOrNull {
                it.detailsUrl == "https://www.lostfilm.today/series/alpha/season_1/episode_2/"
            },
        )
        assertEquals(1, todayDetailRequests.get())

        networkFails = false
        released = true
        val second = favoritesRepository.observeFavoriteReleases().last()
            as FavoriteReleasesResult.Success
        assertNotNull(second.todayItemOrNull())
        assertEquals(2, todayDetailRequests.get())
    }

    @Test
    fun loadFavoriteReleases_publishedTodayErrorKeepsPartialResultAndStaleRoomCache() = runTest {
        val previousUrl = "https://www.lostfilm.today/series/previous/season_1/episode_1/"
        seedStaleFavorite(previousUrl)
        val todayDetailRequests = AtomicInteger(0)
        publishedTodayCacheRepository(
            todayDetailRequests = todayDetailRequests,
            todayHandler = { throw IOException("offline") },
        )

        val results = favoritesRepository.observeFavoriteReleases().toList()
        val last = results.last()
        assertTrue(last is FavoriteReleasesResult.Partial)
        last as FavoriteReleasesResult.Partial
        assertTrue(last.items.any { it.detailsUrl == previousUrl })
        assertTrue(
            last.items.any {
                it.detailsUrl == "https://www.lostfilm.today/series/beta/season_3/episode_1/"
            },
        )
        // The incomplete pass must not refresh the Room cache timestamp to now: partial
        // persists write fetchedAt = now - ROOM_FRESH, so the snapshot stays stale and the
        // next observe() re-runs the fan-out instead of serving it as fresh.
        assertEquals(
            NOW - 15 * 60 * 1000L,
            releaseDao.getFavoriteReleaseCacheMetadata()?.fetchedAt,
        )
    }

    @Test
    fun invalidFavoriteSnapshotsKeepRoomCacheUntilValidEmptySnapshot() = runTest {
        val item = FavoriteReleaseCacheEntity(
            detailsUrl = "https://www.lostfilm.today/series/alpha/season_1/episode_2/",
            kind = ReleaseKind.SERIES.name,
            titleRu = "Alpha",
            episodeTitleRu = null,
            seasonNumber = 1,
            episodeNumber = 2,
            releaseDateRu = "14.03.2026",
            posterUrl = "https://image.tmdb.org/t/p/w500/legacy.jpg",
            positionInList = 0,
            fetchedAt = NOW,
            isWatched = true,
        )
        val metadata =
            FavoriteReleaseCacheMetadataEntity(
                fetchedAt = NOW,
                favoriteSeriesCount = 1,
                itemCount = 1,
            )
        releaseDao.replaceFavoriteReleasesCache(listOf(item), metadata)
        var html: String? = null
        createRepository(
            pageHandler = { error("Unexpected list fetch") },
            accountPageHandler = { html ?: throw IOException("offline") },
            isAuthenticated = true,
        )
        val invalidPages = listOf(
            null,
            "<main>Unknown</main>",
            "<form>Вход</form>",
            """
                <div class="serials-list-box">
                    <div class="serial-box">
                        <a class="body" href="/series/alpha"><span class="title-ru">Alpha</span></a>
                        <div class="subscribe-box active"></div>
                    </div>
                    <div class="serial-box"><div class="subscribe-box active"></div></div>
                </div>
            """.trimIndent(),
        )
        for (invalid in invalidPages) {
            html = invalid
            val result = favoritesRepository.observeFavoriteReleases().last()
            assertTrue(result is FavoriteReleasesResult.Unavailable)
            assertEquals(listOf(item), releaseDao.getFavoriteReleasesCache())
            assertEquals(metadata, releaseDao.getFavoriteReleaseCacheMetadata())
        }
        html = """<div class="serials-list-box"></div>"""
        val result = favoritesRepository.observeFavoriteReleases().last()
        val empty = result as FavoriteReleasesResult.Success
        assertEquals(emptyList<Any>(), empty.items)
        assertEquals(emptyList<FavoriteReleaseCacheEntity>(), releaseDao.getFavoriteReleasesCache())
    }

    @Test
    fun failedWatchedSourcesRetainRoomMarkAndSuccessfulRetryClearsIt() = runTest {
        var marks = """["1001001001"]"""
        var offline = false
        createRepository(
            pageHandler = { error("Unexpected list fetch") },
            accountPageHandler = {
                """
                    <div class="serials-list-box"><div class="serial-box">
                        <div class="subscribe-box active"></div>
                        <a class="body" href="/series/alpha"><div class="title-ru">Alpha</div></a>
                    </div></div>
                """.trimIndent()
            },
            detailsHandler = { url ->
                if (url.endsWith("/seasons")) {
                    favoriteSeriesSeasonsPageHtml(
                        seriesSlug = "alpha",
                        serialId = "1001",
                        episodes = listOf(
                            SeasonEpisodeRow(1, 1, "Pilot", "15.02.2026", "1001001001"),
                        ),
                    )
                } else {
                    "<form>Вход</form>"
                }
            },
            watchedEpisodeMarksHandler = {
                if (offline) throw IOException("offline")
                marks
            },
            isAuthenticated = true,
        )

        assertTrue(
            favoritesRepository.observeFavoriteReleases().last() is FavoriteReleasesResult.Success,
        )
        assertTrue(releaseDao.getFavoriteReleasesCache().single().isWatched)
        advanceClockBy(31 * 60 * 1000L)
        marks = "{"
        assertTrue(
            favoritesRepository.observeFavoriteReleases().last() is FavoriteReleasesResult.Partial,
        )
        assertTrue(releaseDao.getFavoriteReleasesCache().single().isWatched)
        offline = true
        assertTrue(
            favoritesRepository.observeFavoriteReleases().last() is FavoriteReleasesResult.Partial,
        )
        assertTrue(releaseDao.getFavoriteReleasesCache().single().isWatched)
        offline = false
        marks = "[]"
        assertTrue(
            favoritesRepository.observeFavoriteReleases().last() is FavoriteReleasesResult.Success,
        )
        assertFalse(releaseDao.getFavoriteReleasesCache().single().isWatched)
    }
}
