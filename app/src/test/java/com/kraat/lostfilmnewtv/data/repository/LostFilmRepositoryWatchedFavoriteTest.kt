package com.kraat.lostfilmnewtv.data.repository

import com.kraat.lostfilmnewtv.data.db.FavoriteReleaseCacheEntity
import com.kraat.lostfilmnewtv.data.db.FavoriteReleaseCacheMetadataEntity
import com.kraat.lostfilmnewtv.data.model.FavoriteMutationResult
import com.kraat.lostfilmnewtv.data.model.FavoriteToggleNetworkResult
import com.kraat.lostfilmnewtv.data.parser.fixture
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepositoryImpl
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

        assertEquals(FavoriteMutationResult.RequiresLogin(), result)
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
    fun setEpisodeWatched_invalidatesRoomFavoriteReleasesCache() = runTest {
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

        // Room cache should have been cleared.
        assertTrue(releaseDao.getFavoriteReleasesCache().isEmpty())
        assertTrue(releaseDao.getFavoriteReleaseCacheMetadata() == null)
    }
}
