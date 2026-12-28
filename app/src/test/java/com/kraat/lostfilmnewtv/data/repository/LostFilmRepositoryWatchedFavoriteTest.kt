package com.kraat.lostfilmnewtv.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.data.db.FavoriteReleaseCacheEntity
import com.kraat.lostfilmnewtv.data.db.FavoriteReleaseCacheMetadataEntity
import com.kraat.lostfilmnewtv.data.db.LostFilmDatabase
import com.kraat.lostfilmnewtv.data.model.FavoriteMutationResult
import com.kraat.lostfilmnewtv.data.model.FavoriteToggleNetworkResult
import com.kraat.lostfilmnewtv.data.parser.fixture
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepositoryImpl
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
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
class LostFilmRepositoryWatchedFavoriteTest : LostFilmRepositoryTestBase() {
    private val firstUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
    private val secondUrl = firstUrl.replace("season_9", "season_8")

    private suspend fun seedPair() {
        seedDetails(firstUrl, NOW - 500)
        val first = releaseDao.getReleaseDetails(firstUrl)!!.copy(
            favoriteTargetKind = "SERIES",
            favoriteTargetId = 915,
            isFavorite = false,
        )
        releaseDao.upsertDetails(first)
        releaseDao.upsertDetails(first.copy(detailsUrl = secondUrl, seasonNumber = 8))
    }

    @Test
    fun favoriteAcrossSeasons() = checkEpisodes(2)

    @Test
    fun favoriteThirtyEpisodes() = checkEpisodes(30)

    private fun checkEpisodes(size: Int) = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sql = mutableListOf<String>()
        fun reopen() {
            database.close()
            database =
                Room.databaseBuilder(context, LostFilmDatabase::class.java, "favorite-$size.db")
                    .allowMainThreadQueries()
                    .setQueryCallback({ query, _ ->
                        if ("release_details" in query || "favorite_release_cache" in query) {
                            sql.add(query.trimStart().substringBefore(" "))
                        }
                    }, { it.run() })
                    .build()
            releaseDao = database.releaseDao()
        }
        reopen()
        seedPair()
        val row = releaseDao.getReleaseDetails(secondUrl)!!
        val others = listOf(
            row.copy(detailsUrl = "other", favoriteTargetId = 916),
            row.copy(detailsUrl = "movie", kind = "MOVIE", favoriteTargetKind = "MOVIE"),
            row.copy(detailsUrl = "missingId", favoriteTargetId = null),
            row.copy(detailsUrl = "missingKind", favoriteTargetKind = null),
        )
        others.forEach { releaseDao.upsertDetails(it) }
        var requests = 0
        var favorite = false
        fun repository() = createRepository(
            pageHandler = { error("Unexpected page") },
            detailsHandler = {
                requests++
                seriesFavoritePageHtml(favorite, true)
            },
            favoriteToggleHandler = { _, _, _ ->
                requests++
                favorite = !favorite
                if (favorite) {
                    FavoriteToggleNetworkResult.ToggledOn
                } else {
                    FavoriteToggleNetworkResult.ToggledOff
                }
            },
            isAuthenticated = true,
        )
        var repo = repository()
        suspend fun open(url: String) =
            (repo.loadDetailsPreview(url) as DetailsResult.Success).details
        assertEquals(false, open(firstUrl).isFavorite)
        assertEquals(false, open(secondUrl).isFavorite)
        for (i in 1..size - 2) releaseDao.upsertDetails(row.copy(detailsUrl = "extra$i"))
        for (target in listOf(true, false)) {
            requests = 0
            sql.clear()
            assertEquals(
                FavoriteMutationResult.Updated,
                favoritesRepository.setFavorite(firstUrl, target),
            )
            assertEquals(listOf("UPDATE", "DELETE", "DELETE"), sql)
            assertEquals(2, requests)
            assertEquals(target, open(secondUrl).isFavorite)
            assertEquals(target, open(firstUrl).isFavorite)
            reopen()
            repo = repository()
            assertEquals(target, open(secondUrl).isFavorite)
            assertEquals(target, open(firstUrl).isFavorite)
            assertEquals(2, requests)
            assertEquals(row.copy(isFavorite = target), releaseDao.getReleaseDetails(secondUrl))
            others.forEach { assertEquals(it, releaseDao.getReleaseDetails(it.detailsUrl)) }
            for (i in 1..size - 2) {
                assertEquals(
                    target,
                    releaseDao.getReleaseDetails("extra$i")!!.isFavorite,
                )
            }
        }
        database.close()
        context.deleteDatabase("favorite-$size.db")
    }

    @Test
    fun favoriteNoOpRepairsOtherEpisodes() = runTest {
        seedPair()
        seedStaleFavorite(firstUrl)
        createRepository({ "" }, { seriesFavoritePageHtml(true, true) }, isAuthenticated = true)
        assertEquals(FavoriteMutationResult.NoOp, favoritesRepository.setFavorite(firstUrl, true))
        assertTrue(releaseDao.getFavoriteReleasesCache().isEmpty())
        assertEquals(null, releaseDao.getFavoriteReleaseCacheMetadata())
        assertEquals(true, releaseDao.getReleaseDetails(secondUrl)!!.isFavorite)
    }

    @Test
    fun favoriteFailureDoesNotChangeCards() = runTest {
        seedPair()
        for (fail in listOf(true, false)) {
            createRepository(
                pageHandler = { "" },
                detailsHandler = { seriesFavoritePageHtml(false, true) },
                favoriteToggleHandler = { _, _, _ ->
                    if (fail) throw IOException()
                    FavoriteToggleNetworkResult.Unknown
                },
                isAuthenticated = true,
            )
            assertTrue(
                favoritesRepository.setFavorite(firstUrl, true) is FavoriteMutationResult.Error,
            )
            assertEquals(false, releaseDao.getReleaseDetails(firstUrl)!!.isFavorite)
            assertEquals(false, releaseDao.getReleaseDetails(secondUrl)!!.isFavorite)
        }
    }

    @Test
    fun favoriteAccountChangeBeforeToggle() = runTest {
        seedPair()
        createRepository(
            pageHandler = { "" },
            detailsHandler = {
                favoritesRepository.changeSession {}
                seriesFavoritePageHtml(false, true)
            },
            isAuthenticated = true,
        )
        assertEquals(
            FavoriteMutationResult.RequiresLogin,
            favoritesRepository.setFavorite(firstUrl, true),
        )
    }

    @Test
    fun favoriteLateToggleAfterAccountChange() = runTest {
        seedPair()
        createRepository(
            pageHandler = { "" },
            detailsHandler = { seriesFavoritePageHtml(false, true) },
            favoriteToggleHandler = { _, _, _ ->
                favoritesRepository.changeSession {}
                FavoriteToggleNetworkResult.ToggledOn
            },
            isAuthenticated = true,
        )
        assertEquals(
            FavoriteMutationResult.RequiresLogin,
            favoritesRepository.setFavorite(firstUrl, true),
        )
        assertEquals(null, releaseDao.getReleaseDetails(secondUrl)!!.isFavorite)
        assertEquals(null, releaseDao.getReleaseDetails(firstUrl)!!.isFavorite)
    }

    @Test
    fun favoriteLateMetadataPreservesConfirmedState() = runTest {
        seedPair()
        val row = releaseDao.getReleaseDetails(secondUrl)!!
        val metadataStarted = CompletableDeferred<Unit>()
        val playbackStarted = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val repo = createRepository(
            pageHandler = { "" },
            detailsHandler = {
                if (metadataStarted.complete(Unit)) resume.await()
                seriesFavoritePageHtml(false, true)
            },
            torrentHandler = {
                playbackStarted.complete(Unit)
                resume.await()
                fixture("torrent-redirect.html")
            },
            torrentPageHandler = { fixture("torrent-options-page.html") },
            favoriteToggleHandler = { _, _, _ -> FavoriteToggleNetworkResult.ToggledOn },
            isAuthenticated = true,
        )
        val metadata = async { repo.refreshDetailsMetadata(row.toModel().copy(isFavorite = null)) }
        val playback = async { repo.refreshPlayback(row.toModel()) }
        metadataStarted.await()
        playbackStarted.await()
        assertEquals(
            FavoriteMutationResult.Updated,
            favoritesRepository.setFavorite(firstUrl, true),
        )
        releaseDao.updateDetailsOverview(secondUrl, "New description", "new", row.fetchedAt)
        resume.complete(Unit)
        assertEquals(true, metadata.await().isFavorite)
        val refreshed = playback.await()
        assertEquals(true, refreshed.isFavorite)
        assertTrue(refreshed.torrentLinks.isNotEmpty())
        val saved = releaseDao.getReleaseDetails(secondUrl)!!
        assertEquals(true, saved.isFavorite)
        assertEquals(refreshed.torrentLinks, saved.toModel().torrentLinks)
        assertEquals("New description", saved.episodeOverviewRu)
        assertEquals(row.fetchedAt, saved.fetchedAt)
    }

    @Test
    fun markEpisodeWatched_updatesCachedSummaryWhenRemoteMarkSucceeds() = runTest {
        val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        seedPage(pageNumber = 1, fetchedAt = NOW - 1_000L)
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = {
                fixture("series-details.html").replace(
                    oldValue = "let UserData = {};",
                    newValue = """
                        let UserData = {};
                        UserData.id = 42;
                        UserData.session = 'ajax-session-token';
                    """.trimIndent(),
                )
            },
            markEpisodeHandler = {
                    markedDetailsUrl,
                    playEpisodeId,
                    ajaxSessionToken,
                    targetWatched,
                ->
                assertEquals(detailsUrl, markedDetailsUrl)
                assertEquals("362009013", playEpisodeId)
                assertEquals("ajax-session-token", ajaxSessionToken)
                assertTrue(targetWatched)
                true
            },
            isAuthenticated = true,
        )

        val marked = repository.setEpisodeWatched(
            detailsUrl = detailsUrl,
            playEpisodeId = "362009013",
            targetWatched = true,
        )

        assertTrue(marked == true)
        assertTrue(releaseDao.getSummary(detailsUrl)?.isWatched == true)
        assertEquals(
            EpisodeWatchedChange(
                detailsUrl = detailsUrl,
                playEpisodeId = "362009013",
                isWatched = true,
            ),
            repository.observeEpisodeWatchedChanges().first(),
        )
    }

    @Test
    fun markEpisodeWatched_treatsRefetchedWatchedPageAsSuccessWhenAjaxResponseIsEmpty() = runTest {
        val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        seedPage(pageNumber = 1, fetchedAt = NOW - 1_000L)
        var detailsRequestCount = 0
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = {
                detailsRequestCount += 1
                when (detailsRequestCount) {
                    1 -> fixture("series-details.html").replace(
                        oldValue = "let UserData = {};",
                        newValue = """
                            let UserData = {};
                            UserData.id = 42;
                            UserData.session = 'ajax-session-token';
                        """.trimIndent(),
                    )

                    2 -> fixture("series-details.html")
                        .replace(
                            oldValue = """<div class="isawthat-btn " title="Пометить серию """ +
                                """как просмотренную""",
                            newValue = """<div class="isawthat-btn checked" title="Серия """ +
                                """просмотрена""",
                        )
                        .replace(
                            oldValue = "Серия не просмотрена</div>",
                            newValue = "Серия просмотрена</div>",
                        )

                    else -> error("Unexpected details request #$detailsRequestCount")
                }
            },
            markEpisodeHandler = { _, _, _, _ -> false },
            isAuthenticated = true,
        )

        val marked = repository.setEpisodeWatched(
            detailsUrl = detailsUrl,
            playEpisodeId = "362009013",
            targetWatched = true,
        )

        assertTrue(marked == true)
        assertTrue(releaseDao.getSummary(detailsUrl)?.isWatched == true)
    }

    @Test
    fun setEpisodeWatched_updatesCachedSummaryWhenRemoteUnmarkSucceeds() = runTest {
        val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        seedPage(pageNumber = 1, fetchedAt = NOW - 1_000L)
        releaseDao.updateSummaryWatched(detailsUrl, true)
        var detailsRequestCount = 0
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = {
                detailsRequestCount += 1
                when (detailsRequestCount) {
                    1 -> fixture("series-details.html")
                        .replace(
                            oldValue = "let UserData = {};",
                            newValue = """
                                let UserData = {};
                                UserData.id = 42;
                                UserData.session = 'ajax-session-token';
                            """.trimIndent(),
                        )
                        .replace(
                            oldValue = """<div class="isawthat-btn " title="Пометить серию """ +
                                """как просмотренную""",
                            newValue = """<div class="isawthat-btn checked" title="Серия """ +
                                """просмотрена""",
                        )
                        .replace(
                            oldValue = "Серия не просмотрена</div>",
                            newValue = "Серия просмотрена</div>",
                        )

                    2 -> fixture("series-details.html").replace(
                        oldValue = "let UserData = {};",
                        newValue = """
                            let UserData = {};
                            UserData.id = 42;
                            UserData.session = 'ajax-session-token';
                        """.trimIndent(),
                    )

                    else -> error("Unexpected details request #$detailsRequestCount")
                }
            },
            markEpisodeHandler = { _, _, _, targetWatched ->
                assertFalse(targetWatched)
                true
            },
            isAuthenticated = true,
        )

        val watched = repository.setEpisodeWatched(
            detailsUrl = detailsUrl,
            playEpisodeId = "362009013",
            targetWatched = false,
        )

        assertFalse(watched!!)
        assertTrue(releaseDao.getSummary(detailsUrl)?.isWatched == false)
    }

    @Test
    fun loadWatchedState_readsCurrentStateFromSiteAndUpdatesCache() = runTest {
        val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        seedPage(pageNumber = 1, fetchedAt = NOW - 1_000L)
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = {
                fixture("series-details.html")
                    .replace(
                        oldValue = """<div class="isawthat-btn " title="Пометить серию """ +
                            """как просмотренную""",
                        newValue = """<div class="isawthat-btn checked" title="Серия """ +
                            """просмотрена""",
                    )
                    .replace(
                        oldValue = "Серия не просмотрена</div>",
                        newValue = "Серия просмотрена</div>",
                    )
            },
            isAuthenticated = true,
        )

        val watched = repository.loadWatchedState(detailsUrl)

        assertTrue(watched == true)
        assertTrue(releaseDao.getSummary(detailsUrl)?.isWatched == true)
    }

    @Test
    fun setFavorite_returnsNoOp_whenCurrentStateAlreadyMatchesTarget() = runTest {
        val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        var toggleCalls = 0
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = {
                seriesDetailsWithFavoriteState(isFavorite = true, includeSessionToken = true)
            },
            favoriteToggleHandler = { _, _, _ ->
                toggleCalls += 1
                FavoriteToggleNetworkResult.ToggledOn
            },
            isAuthenticated = true,
        )

        val result = favoritesRepository.setFavorite(detailsUrl = detailsUrl, targetFavorite = true)

        assertEquals(FavoriteMutationResult.NoOp, result)
        assertEquals(0, toggleCalls)
    }

    @Test
    fun setFavorite_forSeries_readsAndTogglesAgainstSeriesRootPage() = runTest {
        val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        val favoritePageUrl = "https://www.lostfilm.today/series/9-1-1/"
        seedDetails(detailsUrl = detailsUrl, fetchedAt = NOW - 1_000L)
        var detailsRequestCount = 0
        val detailsRequests = mutableListOf<String>()
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = { requestedUrl ->
                detailsRequests += requestedUrl
                assertEquals(favoritePageUrl, requestedUrl)
                detailsRequestCount += 1
                seriesFavoritePageHtml(isFavorite = false, includeSessionToken = true)
            },
            favoriteToggleHandler = { refererUrl, favoriteTargetId, ajaxSessionToken ->
                assertEquals(favoritePageUrl, refererUrl)
                assertEquals(915, favoriteTargetId)
                assertEquals("ajax-session-token", ajaxSessionToken)
                FavoriteToggleNetworkResult.ToggledOn
            },
            isAuthenticated = true,
        )

        val result = favoritesRepository.setFavorite(detailsUrl = detailsUrl, targetFavorite = true)

        assertEquals(FavoriteMutationResult.Updated, result)
        assertEquals(listOf(favoritePageUrl), detailsRequests)
        assertTrue(releaseDao.getReleaseDetails(detailsUrl)?.toModel()?.isFavorite == true)
        assertTrue(releaseDao.getReleaseDetails(detailsUrl)?.toModel()?.favoriteTargetId == 915)
    }

    @Test
    fun setFavorite_forSeriesFallsBackToEpisodePage_whenRootHasNoFavoriteButton() = runTest {
        val detailsUrl = "https://www.lostfilm.today/series/New_Show/season_1/episode_1/"
        val favoritePageUrl = "https://www.lostfilm.today/series/New_Show/"
        seedDetails(detailsUrl = detailsUrl, fetchedAt = NOW - 1_000L)
        val detailsRequests = mutableListOf<String>()
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = { requestedUrl ->
                detailsRequests += requestedUrl
                when (requestedUrl) {
                    favoritePageUrl -> seriesRootPageWithStatusHtml()
                    detailsUrl -> seriesDetailsWithFavoriteState(
                        isFavorite = false,
                        includeSessionToken = true,
                    )
                    else -> error("Unexpected details request: $requestedUrl")
                }
            },
            favoriteToggleHandler = { refererUrl, favoriteTargetId, ajaxSessionToken ->
                assertEquals(detailsUrl, refererUrl)
                assertEquals(915, favoriteTargetId)
                assertEquals("ajax-session-token", ajaxSessionToken)
                FavoriteToggleNetworkResult.ToggledOn
            },
            isAuthenticated = true,
        )

        val result = favoritesRepository.setFavorite(detailsUrl = detailsUrl, targetFavorite = true)

        assertEquals(FavoriteMutationResult.Updated, result)
        assertEquals(listOf(favoritePageUrl, detailsUrl), detailsRequests)
        assertTrue(releaseDao.getReleaseDetails(detailsUrl)?.toModel()?.isFavorite == true)
    }

    @Test
    fun setFavorite_returnsRequiresLogin_whenSessionMissing() = runTest {
        val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            isAuthenticated = false,
        )

        val result = favoritesRepository.setFavorite(detailsUrl = detailsUrl, targetFavorite = true)

        assertEquals(FavoriteMutationResult.RequiresLogin, result)
    }

    @Test
    fun setFavorite_invalidatesRoomFavoriteReleasesCache() = runTest {
        // Seed Room cache.
        val cachedFetchedAt = NOW - 1_000L
        releaseDao.replaceFavoriteReleasesCache(
            items = listOf(
                FavoriteReleaseCacheEntity(
                    detailsUrl = "https://www.lostfilm.today/series/alpha/season_1/episode_2/",
                    kind = "SERIES",
                    titleRu = "Alpha",
                    episodeTitleRu = null,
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
        val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        val favoritePageUrl = "https://www.lostfilm.today/series/9-1-1/"
        seedDetails(detailsUrl = detailsUrl, fetchedAt = NOW - 1_000L)
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = { requestedUrl ->
                assertEquals(favoritePageUrl, requestedUrl)
                seriesFavoritePageHtml(isFavorite = false, includeSessionToken = true)
            },
            favoriteToggleHandler = { _, _, _ ->
                FavoriteToggleNetworkResult.ToggledOn
            },
            isAuthenticated = true,
        )

        val result = favoritesRepository.setFavorite(detailsUrl = detailsUrl, targetFavorite = true)

        assertEquals(FavoriteMutationResult.Updated, result)
        // Room cache should have been cleared.
        assertTrue(releaseDao.getFavoriteReleasesCache().isEmpty())
        assertTrue(releaseDao.getFavoriteReleaseCacheMetadata() == null)
    }

    @Test
    fun setEpisodeWatched_updatesRoomFavoriteReleasesCache() = runTest {
        // Seed Room cache.
        val cachedFetchedAt = NOW - 1_000L
        releaseDao.replaceFavoriteReleasesCache(
            items = listOf(
                FavoriteReleaseCacheEntity(
                    detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/",
                    kind = "SERIES",
                    titleRu = "Alpha",
                    episodeTitleRu = null,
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
        val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        seedPage(pageNumber = 1, fetchedAt = NOW - 1_000L)
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = {
                fixture("series-details.html").replace(
                    oldValue = "let UserData = {};",
                    newValue = """
                        let UserData = {};
                        UserData.id = 42;
                        UserData.session = 'ajax-session-token';
                    """.trimIndent(),
                )
            },
            markEpisodeHandler = { _, _, _, _ -> true },
            isAuthenticated = true,
        )

        repository.setEpisodeWatched(
            detailsUrl = detailsUrl,
            playEpisodeId = "362009013",
            targetWatched = true,
        )

        val row = releaseDao.getFavoriteReleasesCache().single()
        assertTrue(row.isWatched)
        assertEquals(cachedFetchedAt, row.fetchedAt)
        assertEquals(cachedFetchedAt, releaseDao.getFavoriteReleaseCacheMetadata()!!.fetchedAt)
    }
}
