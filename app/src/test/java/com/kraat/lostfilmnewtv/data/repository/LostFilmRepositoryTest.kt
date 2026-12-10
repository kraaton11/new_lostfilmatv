package com.kraat.lostfilmnewtv.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.data.db.FavoriteReleaseCacheEntity
import com.kraat.lostfilmnewtv.data.db.FavoriteReleaseCacheMetadataEntity
import com.kraat.lostfilmnewtv.data.db.LostFilmDatabase
import com.kraat.lostfilmnewtv.data.db.PageCacheMetadataEntity
import com.kraat.lostfilmnewtv.data.db.ReleaseDao
import com.kraat.lostfilmnewtv.data.db.ReleaseDetailsEntity
import com.kraat.lostfilmnewtv.data.db.ReleaseSummaryEntity
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.FavoriteMutationResult
import com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult
import com.kraat.lostfilmnewtv.data.model.FavoriteTargetKind
import com.kraat.lostfilmnewtv.data.model.FavoriteToggleNetworkResult
import com.kraat.lostfilmnewtv.data.model.LostFilmSearchItem
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesGuide
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.model.TorrentLink
import com.kraat.lostfilmnewtv.data.model.WatchHistoryFilter
import com.kraat.lostfilmnewtv.data.network.LostFilmHttpClient
import com.kraat.lostfilmnewtv.data.parser.BASE_URL
import com.kraat.lostfilmnewtv.data.parser.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.parser.LostFilmDetailsParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmListParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmSeasonEpisodesParser
import com.kraat.lostfilmnewtv.data.parser.fixture
import com.kraat.lostfilmnewtv.data.parser.toEntity
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepositoryImpl
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val NOW = 1_773_576_000_000L
private const val SIX_HOURS_MS = 6 * 60 * 60 * 1000L
private const val SEVEN_DAYS_MS = 7 * 24 * 60 * 60 * 1000L

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LostFilmRepositoryTest {
    private val mirror = LostFilmBaseUrl()

    private lateinit var database: LostFilmDatabase
    private lateinit var releaseDao: ReleaseDao
    private lateinit var favoritesRepository: FavoritesRepository

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            LostFilmDatabase::class.java,
        )
            .allowMainThreadQueries()
            .build()
        releaseDao = database.releaseDao()
    }

    @After
    fun tearDown() {
        if (this::database.isInitialized) {
            database.close()
        }
    }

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
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            watchedEpisodeMarksHandler = { "[]" },
            isAuthenticated = true,
        )

        val result = repository.loadPage(1) as PageState.Content

        assertFalse(result.items.first { it.detailsUrl == watchedDetailsUrl }.isWatched)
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
    fun loadDetails_enrichesSeriesWithTorrentLinkFromRedirectPage() = runTest {
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = { requestedUrl ->
                when (requestedUrl) {
                    "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/" -> fixture(
                        "series-details.html",
                    )
                    "https://www.lostfilm.today/series/9-1-1/" -> seriesRootPageWithStatusHtml()
                    else -> error("Unexpected details request: $requestedUrl")
                }
            },
            torrentHandler = { episodeId ->
                assertEquals("362009013", episodeId)
                fixture("torrent-redirect.html")
            },
            torrentPageHandler = { throw IOException("options page unavailable") },
        )

        val result = repository.loadDetails(
            "/series/9-1-1/season_9/episode_13/",
        ) as DetailsResult.Success

        assertNotNull(result.details.torrentLinks.singleOrNull())
        assertEquals("Вариант 1", result.details.torrentLinks.single().label)
        assertEquals(
            "https://www.lostfilm.today/V/?c=1103&s=1&e=1&u=999999&h=fixturehash&n=1&newbie=&br=&ts=1773683822",
            result.details.torrentLinks.single().url,
        )
    }

    @Test
    fun loadDetails_enrichesSeriesWithStatusFromSeriesRoot() = runTest {
        val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = { requestedUrl ->
                when (requestedUrl) {
                    detailsUrl -> fixture("series-details.html")
                    "https://www.lostfilm.today/series/9-1-1/" -> seriesRootPageWithStatusHtml()
                    else -> error("Unexpected details request: $requestedUrl")
                }
            },
            torrentHandler = { fixture("torrent-redirect.html") },
            torrentPageHandler = { throw IOException("options page unavailable") },
        )

        val result = repository.loadDetails(detailsUrl) as DetailsResult.Success

        assertEquals(
            "Идет 9 сезон. Следующая серия: 21 марта 2026 года",
            result.details.seriesStatusRu,
        )
        assertEquals(
            "Идет 9 сезон. Следующая серия: 21 марта 2026 года",
            releaseDao.getReleaseDetails(detailsUrl)?.toModel()?.seriesStatusRu,
        )
    }

    @Test
    fun loadDetails_enrichesSeriesWithMultipleTorrentQualities() = runTest {
        seedPage(pageNumber = 1, fetchedAt = NOW - 1_000L)
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = { fixture("series-details.html") },
            torrentHandler = { fixture("torrent-redirect.html") },
            torrentPageHandler = { fixture("torrent-options-page.html") },
        )

        val result = repository.loadDetails(
            "/series/9-1-1/season_9/episode_13/",
        ) as DetailsResult.Success

        assertEquals("Маменькин сынок", result.details.episodeTitleRu)
        assertEquals(listOf("SD", "1080p", "720p"), result.details.torrentLinks.map { it.label })
        assertEquals(3, result.details.torrentLinks.size)
    }

    @Test
    fun loadDetails_refreshesFreshCachedDetailsWithTorrentLinkAfterLogin() = runTest {
        val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        val favoritePageUrl = "https://www.lostfilm.today/series/9-1-1/"
        seedDetails(detailsUrl = detailsUrl, fetchedAt = NOW - 1_000L)
        val detailsRequests = mutableListOf<String>()
        var torrentRequests = 0
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = { requestedUrl ->
                detailsRequests += requestedUrl
                when (requestedUrl) {
                    favoritePageUrl -> seriesFavoritePageHtml(
                        isFavorite = false,
                        includeSessionToken = false,
                    )
                    else -> error(
                        "Fresh cached details should not refetch episode HTML: $requestedUrl",
                    )
                }
            },
            torrentHandler = { episodeId ->
                torrentRequests += 1
                assertEquals("362009013", episodeId)
                fixture("torrent-redirect.html")
            },
            torrentPageHandler = { fixture("torrent-options-page.html") },
            isAuthenticated = true,
        )

        val result = repository.loadDetails(detailsUrl) as DetailsResult.Success

        assertEquals(listOf(favoritePageUrl), detailsRequests)
        assertEquals(1, torrentRequests)
        assertEquals(listOf("SD", "1080p", "720p"), result.details.torrentLinks.map { it.label })
        assertEquals(
            listOf("SD", "1080p", "720p"),
            releaseDao.getReleaseDetails(detailsUrl)?.toModel()?.torrentLinks?.map {
                it.label
            },
        )
    }

    @Test
    fun loadDetails_refreshesFreshCachedDetailsWithFavoriteMetadataAfterLogin() = runTest {
        val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        val favoritePageUrl = "https://www.lostfilm.today/series/9-1-1/"
        seedDetails(detailsUrl = detailsUrl, fetchedAt = NOW - 1_000L)
        val detailsRequests = mutableListOf<String>()
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = { requestedUrl ->
                detailsRequests += requestedUrl
                when (requestedUrl) {
                    favoritePageUrl -> seriesFavoritePageHtml(
                        isFavorite = false,
                        includeSessionToken = false,
                    )
                    else -> error(
                        "Fresh cached details should not refetch episode HTML: $requestedUrl",
                    )
                }
            },
            torrentHandler = { fixture("torrent-redirect.html") },
            torrentPageHandler = { fixture("torrent-options-page.html") },
            isAuthenticated = true,
        )

        val result = repository.loadDetails(detailsUrl) as DetailsResult.Success

        assertEquals(listOf(favoritePageUrl), detailsRequests)
        assertEquals(915, result.details.favoriteTargetId)
        assertEquals(
            true,
            releaseDao.getReleaseDetails(detailsUrl)?.toModel()?.favoriteTargetId == 915,
        )
        assertEquals(false, result.details.isFavorite)
    }

    @Test
    fun loadDetailsPreview_fallsBackToCachedDetailsAfterSwitchingMirrors() = runTest {
        val originalMirror = mirror.get()
        val cachedUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        val mirrorUrl = cachedUrl.replace("lostfilm.today", "lostfilm.download")
        seedDetails(cachedUrl, fetchedAt = NOW)
        val repository = createRepository(
            pageHandler = { error("Unexpected list fetch") },
            detailsHandler = { requestedUrl ->
                assertEquals(mirrorUrl, requestedUrl)
                throw IOException("offline")
            },
        )

        mirror.set("https://www.lostfilm.download")
        try {
            val result = repository.loadDetailsPreview(cachedUrl) as DetailsResult.Success
            assertEquals("/Static/Images/362/Posters/icon_s9.jpg", result.details.posterUrl)
            assertTrue(result.isStale)
        } finally {
            mirror.set(originalMirror)
        }
    }

    @Test
    fun loadDetailsPreview_refreshesAndCachesEpisodeDescriptionFromLostFilm() = runTest {
        val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        val html = fixture("series-details.html")
        val parsed = LostFilmDetailsParser { BASE_URL }.parseSeries(html, detailsUrl, NOW)
        releaseDao.upsertDetails(parsed.copy(episodeOverviewSource = null).toEntity())
        var requests = 0
        val repository = createRepository(
            pageHandler = { error("Unexpected list fetch") },
            detailsHandler = {
                requests++
                html.replace(
                    "</body>",
                    """<div class="text-block description"><div class="body"><div class="body">
                        |Герои узнают правду.
                        |</div></div></div></body>
                    """.trimMargin(),
                )
            },
        )

        val first = repository.loadDetailsPreview(detailsUrl) as DetailsResult.Success
        val second = repository.loadDetailsPreview(detailsUrl) as DetailsResult.Success

        assertEquals("Герои узнают правду.", first.details.episodeOverviewRu)
        assertEquals(first.details.episodeOverviewRu, second.details.episodeOverviewRu)
        assertEquals(1, requests)
    }

    @Test
    fun loadDetailsPreview_addsMovieMetadataWithoutReplacingCachedPlaybackLinks() = runTest {
        val url = "https://www.lostfilm.today/movies/Irreversible"
        val film = fixture("movie-details.html")
        val torrent = TorrentLink("1080p", "https://example.test/movie.torrent")
        val cached = LostFilmDetailsParser { BASE_URL }.parseMovie(film, url, NOW)
            .copy(torrentLinks = listOf(torrent))
        releaseDao.upsertDetails(ReleaseDetailsEntity.fromModel(cached))
        var fetches = 0
        val repository = createRepository(
            pageHandler = { error("Unexpected list request") },
            detailsHandler = {
                fetches++
                film
            },
        )

        repository.loadDetailsPreview(url)
        assertEquals(0, fetches)
        repeat(2) {
            val preview = repository.loadMovieDetailsPreview(url) as DetailsResult.Success
            assertEquals(97, preview.details.movieMetadata?.durationMinutes)
            assertEquals(listOf(torrent), preview.details.torrentLinks)
        }
        assertEquals(1, fetches)
        assertEquals(listOf(torrent), releaseDao.getReleaseDetails(url)?.toModel()?.torrentLinks)
    }

    @Test
    fun loadDetailsPreview_replacesFreshCachedTmdbArtwork() = runTest {
        val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        val html = fixture("series-details.html")
        val parsed = LostFilmDetailsParser { BASE_URL }.parseSeries(html, detailsUrl, NOW)
        releaseDao.upsertDetails(
            parsed.copy(
                posterUrl = "https://image.tmdb.org/t/p/w500/legacy.jpg",
                backdropUrl = "https://auth.bazuka.pp.ua/api/tmdb/t/p/w780/legacy.jpg",
            ).toEntity(),
        )
        val repository = createRepository(
            pageHandler = { error("Unexpected list fetch") },
            detailsHandler = { html },
        )

        val result = repository.loadDetailsPreview(detailsUrl) as DetailsResult.Success

        assertEquals("/Static/Images/362/Posters/icon_s9.jpg", result.details.posterUrl)
        assertEquals("/Static/Images/362/Posters/e_9_13.jpg", result.details.backdropUrl)
        assertEquals(result.details.posterUrl, releaseDao.getReleaseDetails(detailsUrl)?.posterUrl)
    }

    @Test
    fun loadSeriesGuide_normalizesEpisodeUrl_fetchesSeriesRootAndSeasons_andMergesWatchedIds() =
        runTest {
            val detailsRequests = mutableListOf<String>()
            val repository = createRepository(
                pageHandler = { fixture("new-page-1.html") },
                detailsHandler = { requestedUrl ->
                    detailsRequests += requestedUrl
                    when (requestedUrl) {
                        "https://www.lostfilm.today/series/Ted/" -> fixture(
                            "series-guide-ted-seasons.html",
                        )
                        "https://www.lostfilm.today/series/Ted/seasons" ->
                            org.jsoup.Jsoup.parse(fixture("series-guide-ted-seasons.html")).apply {
                                select(".main_poster").remove()
                            }.outerHtml()
                        else -> error("Unexpected details request: $requestedUrl")
                    }
                },
                watchedEpisodeMarksHandler = { serialId ->
                    assertEquals("810", serialId)
                    """["810002007"]"""
                },
                isAuthenticated = true,
            )

            val result = repository.loadSeriesGuide(
                "https://www.lostfilm.today/series/Ted/season_2/episode_8/",
            )

            assertTrue(result is SeriesGuideResult.Success)
            result as SeriesGuideResult.Success
            assertEquals(
                listOf(
                    "https://www.lostfilm.today/series/Ted/",
                    "https://www.lostfilm.today/series/Ted/seasons",
                ),
                detailsRequests,
            )
            assertEquals(expectedTedGuide(), result.guide)
        }

    @Test
    fun loadSeriesGuide_returnsError_whenSeasonsPageFails() = runTest {
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = { requestedUrl ->
                when (requestedUrl) {
                    "https://www.lostfilm.today/series/Ted/" -> fixture(
                        "series-guide-ted-seasons.html",
                    )
                    "https://www.lostfilm.today/series/Ted/seasons" -> throw IOException("offline")
                    else -> error("Unexpected details request: $requestedUrl")
                }
            },
            isAuthenticated = true,
        )

        val result = repository.loadSeriesGuide(
            "https://www.lostfilm.today/series/Ted/season_2/episode_8/",
        )

        assertEquals(SeriesGuideResult.Error("offline"), result)
    }

    @Test
    fun search_normalizesQuery_fetchesLostFilmSearchPage_andParsesResults() = runTest {
        val detailsRequests = mutableListOf<String>()
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = { requestedUrl ->
                detailsRequests += requestedUrl
                when (requestedUrl) {
                    "/search/?q=house%20dragon" -> fixture("search-dragon.html")
                    else -> error("Unexpected details request: $requestedUrl")
                }
            },
        )

        val result = repository.search("  house   dragon ")

        assertEquals(
            listOf("/search/?q=house%20dragon"),
            detailsRequests,
        )
        assertEquals(
            SearchResultsResult.Success(
                query = "house dragon",
                items = expectedSearchItems(),
            ),
            result,
        )
    }

    @Test
    fun search_returnsError_whenLostFilmSearchFails() = runTest {
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = { requestedUrl ->
                when (requestedUrl) {
                    "/search/?q=dragon" -> throw IOException("offline")
                    else -> error("Unexpected details request: $requestedUrl")
                }
            },
        )

        val result = repository.search("dragon")

        assertEquals(
            SearchResultsResult.Error(
                query = "dragon",
                message = "offline",
            ),
            result,
        )
    }

    @Test
    fun loadDetails_refreshesFreshCachedDetailsWhenFavoriteStateIsUnknown() = runTest {
        val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        val favoritePageUrl = "https://www.lostfilm.today/series/9-1-1/"
        seedDetails(detailsUrl = detailsUrl, fetchedAt = NOW - 1_000L)
        val cachedDetails = checkNotNull(releaseDao.getReleaseDetails(detailsUrl))
        releaseDao.upsertDetails(
            cachedDetails.copy(
                favoriteTargetId = 915,
                favoriteTargetKind = FavoriteTargetKind.SERIES.name,
                isFavorite = null,
            ),
        )
        val detailsRequests = mutableListOf<String>()
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = { requestedUrl ->
                detailsRequests += requestedUrl
                when (requestedUrl) {
                    favoritePageUrl -> seriesFavoritePageHtml(
                        isFavorite = false,
                        includeSessionToken = false,
                    )
                    else -> error(
                        "Fresh cached details should not refetch episode HTML: $requestedUrl",
                    )
                }
            },
            torrentHandler = { fixture("torrent-redirect.html") },
            torrentPageHandler = { fixture("torrent-options-page.html") },
            isAuthenticated = true,
        )

        val result = repository.loadDetails(detailsUrl) as DetailsResult.Success

        assertEquals(listOf(favoritePageUrl), detailsRequests)
        assertEquals(915, result.details.favoriteTargetId)
        assertEquals(false, result.details.isFavorite)
    }

    @Test
    fun loadDetails_forSeriesWithoutEpisodeFavoriteMetadata_enrichesFromSeriesRootPage() = runTest {
        val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        val favoritePageUrl = "https://www.lostfilm.today/series/9-1-1/"
        val detailsRequests = mutableListOf<String>()
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = { requestedUrl ->
                detailsRequests += requestedUrl
                when (requestedUrl) {
                    detailsUrl -> fixture("series-details.html")
                    favoritePageUrl -> seriesFavoritePageHtml(
                        isFavorite = false,
                        includeSessionToken = false,
                    )
                    else -> error("Unexpected details request: $requestedUrl")
                }
            },
            torrentHandler = { fixture("torrent-redirect.html") },
            torrentPageHandler = { fixture("torrent-options-page.html") },
            isAuthenticated = true,
        )

        val result = repository.loadDetails(detailsUrl) as DetailsResult.Success

        assertEquals(listOf(detailsUrl, favoritePageUrl), detailsRequests)
        assertEquals(915, result.details.favoriteTargetId)
        assertEquals(false, result.details.isFavorite)
    }

    @Test
    fun loadDetails_refreshesGenericCachedVariantIntoMultipleQualities() = runTest {
        val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        val parsed = LostFilmDetailsParser { BASE_URL }.parseSeries(
            html = fixture("series-details.html"),
            detailsUrl = detailsUrl,
            fetchedAt = NOW - 1_000L,
        ).copy(
            torrentLinks = listOf(
                com.kraat.lostfilmnewtv.data.model.TorrentLink(
                    label = "Вариант 1",
                    url = "https://www.lostfilm.today/V/?c=1103&s=1&e=1&u=999999&h=fixturehash&n=1&newbie=&br=&ts=1773683822",
                ),
            ),
            seriesStatusRu = "Идет 9 сезон",
        )
        releaseDao.upsertDetails(ReleaseDetailsEntity.fromModel(parsed))

        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = { error("Fresh cached details should not refetch HTML") },
            torrentHandler = { error("Existing V link should be expanded directly") },
            torrentPageHandler = { fixture("torrent-options-page.html") },
            isAuthenticated = false,
        )

        val result = repository.loadDetails(detailsUrl) as DetailsResult.Success

        assertEquals(listOf("SD", "1080p", "720p"), result.details.torrentLinks.map { it.label })
    }

    @Test
    fun refreshDetailsExtras_loadsTorrentLinks() = runTest {
        val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        val previewDetails = LostFilmDetailsParser { BASE_URL }.parseSeries(
            html = fixture("series-details.html"),
            detailsUrl = detailsUrl,
            fetchedAt = NOW - 1_000L,
        )
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = { requestedUrl ->
                when (requestedUrl) {
                    "https://www.lostfilm.today/series/9-1-1/" -> seriesRootPageWithStatusHtml()
                    else -> error("Unexpected details request: $requestedUrl")
                }
            },
            torrentHandler = { episodeId ->
                assertEquals("362009013", episodeId)
                fixture("torrent-redirect.html")
            },
            torrentPageHandler = { fixture("torrent-options-page.html") },
            isAuthenticated = true,
        )

        val result = repository.refreshDetailsExtras(previewDetails) as DetailsResult.Success

        assertEquals(listOf("SD", "1080p", "720p"), result.details.torrentLinks.map { it.label })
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
                            oldValue = """<div class="isawthat-btn " title="Пометить серию как просмотренную"""",
                            newValue = """<div class="isawthat-btn checked" title="Серия просмотрена"""",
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
                            oldValue = """<div class="isawthat-btn " title="Пометить серию как просмотренную"""",
                            newValue = """<div class="isawthat-btn checked" title="Серия просмотрена"""",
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
                        oldValue = """<div class="isawthat-btn " title="Пометить серию как просмотренную"""",
                        newValue = """<div class="isawthat-btn checked" title="Серия просмотрена"""",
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
    fun loadFavoriteReleases_buildsFeedFromFavoriteSeriesSeasons_insteadOfGenericMyNewMoviesBlock() =
        runTest {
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

                        "https://www.lostfilm.today/series/alpha/seasons" -> favoriteSeriesSeasonsPageHtml(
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
                        "https://www.lostfilm.today/series/alpha/season_1/episode_2/" -> seriesEpisodeDetailsHtml(
                            playEpisodeId = "1001001002",
                        )

                        "https://www.lostfilm.today/series/beta" -> "<html><body></body></html>"

                        "https://www.lostfilm.today/series/beta/seasons" -> favoriteSeriesSeasonsPageHtml(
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

                        "https://www.lostfilm.today/series/alpha/seasons" -> favoriteSeriesSeasonsPageHtml(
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
                        "https://www.lostfilm.today/series/alpha/season_1/episode_2/" -> seriesEpisodeDetailsHtml(
                            playEpisodeId = "1001001002",
                        )

                        "https://www.lostfilm.today/series/beta" -> "<html><body></body></html>"

                        "https://www.lostfilm.today/series/beta/seasons" -> favoriteSeriesSeasonsPageHtml(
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
                    "https://www.lostfilm.today/series/alpha/seasons" -> favoriteSeriesSeasonsPageHtml(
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
                    "https://www.lostfilm.today/series/beta/seasons" -> favoriteSeriesSeasonsPageHtml(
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
                    "https://www.lostfilm.today/series/alpha/seasons" -> favoriteSeriesSeasonsPageHtml(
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
                    "https://www.lostfilm.today/series/alpha/season_1/episode_2/" -> seriesEpisodeDetailsHtml(
                        playEpisodeId = null,
                    )
                    "https://www.lostfilm.today/series/beta" -> "<html><body></body></html>"
                    "https://www.lostfilm.today/series/beta/seasons" -> favoriteSeriesSeasonsPageHtml(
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

                    "https://www.lostfilm.today/series/alpha/seasons" -> favoriteSeriesSeasonsPageHtml(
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
                    "https://www.lostfilm.today/series/alpha/season_1/episode_2/" -> seriesEpisodeDetailsHtml(
                        playEpisodeId = "1072001002",
                    )

                    "https://www.lostfilm.today/series/beta" -> "<html><body></body></html>"

                    "https://www.lostfilm.today/series/beta/seasons" -> favoriteSeriesSeasonsPageHtml(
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
                    "1072" -> if (pilotWatched) """["1072001002","1072001001"]""" else """["1072001002"]"""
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

        val refreshed = favoritesRepository.observeFavoriteReleases().last() as FavoriteReleasesResult.Success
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
                    "https://www.lostfilm.today/series/marshals/seasons" -> favoriteSeriesSeasonsPageHtml(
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

                        "https://www.lostfilm.today/series/marshals/seasons" -> favoriteSeriesSeasonsPageHtml(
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

                        "https://www.lostfilm.today/series/marshals/season_1/episode_4/" -> seriesEpisodeDetailsHtml(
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
                    "https://www.lostfilm.today/series/alpha/seasons" -> favoriteSeriesSeasonsPageHtml(
                        seriesSlug = "alpha",
                        serialId = "1001",
                        episodes = alphaEpisodes,
                    )
                    "https://www.lostfilm.today/series/beta" -> "<html><body></body></html>"
                    "https://www.lostfilm.today/series/beta/seasons" -> favoriteSeriesSeasonsPageHtml(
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
                            serialId = "serialId$index",
                            episodes = listOf(
                                SeasonEpisodeRow(
                                    seasonNumber = 1,
                                    episodeNumber = 1,
                                    episodeTitle = "Series $index Episode 1",
                                    releaseDateRu = startDate.plusDays(
                                        index.toLong(),
                                    ).format(dateFormatter),
                                    episodeId = "series${index}001",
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
            favoritesRepository.observeFavoriteReleases().last() is FavoriteReleasesResult.Unavailable,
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
            accountPageHandler = { "<html></html>" },
            isAuthenticated = true,
        )
        val refreshed = favoritesRepository.observeFavoriteReleases().last()
        assertTrue(refreshed is FavoriteReleasesResult.Success)
        refreshed as FavoriteReleasesResult.Success
        assertTrue(refreshed.items.isEmpty())
    }

    private suspend fun seedStaleFavorite(existingUrl: String) {
        releaseDao.replaceFavoriteReleasesCache(
            items = listOf(
                FavoriteReleaseCacheEntity(
                    detailsUrl = existingUrl,
                    kind = ReleaseKind.SERIES.name,
                    titleRu = "Previous",
                    episodeTitleRu = "Previous episode",
                    seasonNumber = 1,
                    episodeNumber = 1,
                    releaseDateRu = "12.03.2026",
                    posterUrl = "",
                    positionInList = 0,
                    fetchedAt = NOW - 20 * 60 * 1000L,
                    isWatched = false,
                ),
            ),
            metadata = FavoriteReleaseCacheMetadataEntity(
                fetchedAt = NOW - 20 * 60 * 1000L,
                favoriteSeriesCount = 1,
                itemCount = 1,
            ),
        )
    }

    @Test
    fun loadFavoriteReleases_servesFromRoomCache_whenCacheIsFresh() = runTest {
        // Seed Room with cached favorite releases (fetched 5 minutes ago — within 15-min TTL).
        val cachedFetchedAt = NOW - 5 * 60 * 1000L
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
            accountPageHandler = { "<html></html>" },
            isAuthenticated = true,
            cachePreferences = preferences,
        )

        val result = favoritesRepository.observeFavoriteReleases().last() as FavoriteReleasesResult.Success

        assertEquals(0, result.favoriteSeriesCount)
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
        val all = favoritesRepository.observeFavoriteReleases().last() as FavoriteReleasesResult.Success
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
            accountPageHandler = { "<html></html>" },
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
        val previous = favoritesRepository.observeFavoriteReleases().last() as FavoriteReleasesResult.Success
        assertEquals(7, previous.favoriteSeriesCount)

        favoritesRepository.changeSession {}

        assertEquals(null, releaseDao.getFavoriteReleaseCacheMetadata())
        val current = favoritesRepository.observeFavoriteReleases().last() as FavoriteReleasesResult.Success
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
            accountPageHandler = { "<html></html>" },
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
                    "https://www.lostfilm.today/series/alpha/seasons" -> favoriteSeriesSeasonsPageHtml(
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
                    "https://www.lostfilm.today/series/beta/seasons" -> favoriteSeriesSeasonsPageHtml(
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

    @Test
    fun observePage_emitsError_whenNetworkFailsWithoutCache() = runTest {
        val repository = createRepository(
            pageHandler = { throw IOException("offline") },
        )

        val emissions = repository.observePage(1).toList()

        assertEquals(1, emissions.size)
        val error = emissions.single() as PageState.Error
        assertEquals("offline", error.message)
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
        assertEquals(cachedAt, releaseDao.getPageMetadata(1)?.fetchedAt)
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

    private suspend fun seedPage(pageNumber: Int, fetchedAt: Long) {
        val parsed = LostFilmListParser { BASE_URL }.parse(
            html = fixture("new-page-1.html"),
            pageNumber = pageNumber,
            fetchedAt = fetchedAt,
        )

        releaseDao.replacePage(
            pageNumber = pageNumber,
            summaries = parsed.map(ReleaseSummaryEntity::fromModel),
            metadata = PageCacheMetadataEntity(
                pageNumber = pageNumber,
                fetchedAt = fetchedAt,
                itemCount = parsed.size,
            ),
        )
    }

    private suspend fun seedDetails(detailsUrl: String, fetchedAt: Long) {
        val parsed = LostFilmDetailsParser { BASE_URL }.parseSeries(
            html = fixture("series-details.html"),
            detailsUrl = detailsUrl,
            fetchedAt = fetchedAt,
        )

        releaseDao.upsertDetails(ReleaseDetailsEntity.fromModel(parsed))
    }

    private fun createRepository(
        pageHandler: suspend (Int) -> String,
        detailsHandler: suspend (String) -> String = { error("Unexpected details request: $it") },
        torrentHandler: suspend (String) -> String = { error("Unexpected torrent request: $it") },
        torrentPageHandler: suspend (
            String,
        ) -> String = { error("Unexpected torrent page request: $it") },
        markEpisodeHandler: suspend (String, String, String, Boolean) -> Boolean = { _, _, _, _ ->
            error("Unexpected mark episode request")
        },
        watchedEpisodeMarksHandler: suspend (String) -> String = { "[]" },
        favoriteToggleHandler: suspend (
            String,
            Int,
            String,
        ) -> FavoriteToggleNetworkResult = { _, _, _ ->
            error("Unexpected favorite toggle request")
        },
        accountPageHandler: suspend (
            String,
        ) -> String = { error("Unexpected account page request: $it") },
        moviesPageHandler: suspend (Int, CatalogSort) -> String =
            { pageNumber, sort -> error("Unexpected movies request: page=$pageNumber sort=$sort") },
        seriesCatalogPageHandler: suspend (Int, CatalogSort, SeriesStatus) -> String =
            { pageNumber, sort, status ->
                error(
                    "Unexpected series catalog request: page=$pageNumber sort=$sort status=$status",
                )
            },
        schedulePageHandler: suspend () -> String = { error("Unexpected schedule request") },
        isAuthenticated: Boolean = false,
        cachePreferences: android.content.SharedPreferences? = null,
        now: Long = NOW,
        refreshTimeoutMillis: Long = 60_000L,
    ): LostFilmRepository {
        val fakeHttpClient = FakeLostFilmHttpClient(
            pageHandler = pageHandler,
            detailsHandler = detailsHandler,
            torrentHandler = torrentHandler,
            torrentPageHandler = torrentPageHandler,
            markEpisodeHandler = markEpisodeHandler,
            watchedEpisodeMarksHandler = watchedEpisodeMarksHandler,
            favoriteToggleHandler = favoriteToggleHandler,
            accountPageHandler = accountPageHandler,
            moviesPageHandler = moviesPageHandler,
            seriesCatalogPageHandler = seriesCatalogPageHandler,
            schedulePageHandler = schedulePageHandler,
        )
        favoritesRepository = FavoritesRepositoryImpl(
            refreshTimeoutMillis = refreshTimeoutMillis,
            httpClient = fakeHttpClient,
            mirror = mirror,
            releaseDao = releaseDao,
            cachePreferences = cachePreferences,
            hasAuthenticatedSession = { isAuthenticated },
            clock = { now },
        )
        return LostFilmRepositoryImpl(
            httpClient = fakeHttpClient,
            mirror = mirror,
            releaseDao = releaseDao,
            listParser = LostFilmListParser(mirror::get),
            detailsParser = LostFilmDetailsParser(mirror::get),
            seasonEpisodesParser = LostFilmSeasonEpisodesParser(mirror::get),
            hasAuthenticatedSession = { isAuthenticated },
            favoritesRepository = dagger.internal.DoubleCheck.lazy { favoritesRepository },
            clock = { now },
        )
    }
}

private class FakeLostFilmHttpClient(
    private val pageHandler: suspend (Int) -> String,
    private val detailsHandler: suspend (String) -> String,
    private val torrentHandler: suspend (String) -> String,
    private val torrentPageHandler: suspend (String) -> String,
    private val markEpisodeHandler: suspend (String, String, String, Boolean) -> Boolean,
    private val watchedEpisodeMarksHandler: suspend (String) -> String,
    private val favoriteToggleHandler: suspend (String, Int, String) -> FavoriteToggleNetworkResult,
    private val accountPageHandler: suspend (String) -> String,
    private val moviesPageHandler: suspend (Int, CatalogSort) -> String =
        { pageNumber, sort -> error("Unexpected movies request: page=$pageNumber sort=$sort") },
    private val seriesCatalogPageHandler:
    suspend (Int, CatalogSort, SeriesStatus) -> String =
        { pageNumber, sort, status ->
            error("Unexpected series catalog request: page=$pageNumber sort=$sort status=$status")
        },
    private val schedulePageHandler: suspend () -> String =
        { error("Unexpected schedule request") },
) : LostFilmHttpClient {
    override suspend fun fetchNewPage(pageNumber: Int): String = pageHandler(pageNumber)

    override suspend fun fetchMoviesPage(pageNumber: Int, sort: CatalogSort): String =
        moviesPageHandler(pageNumber, sort)

    override suspend fun fetchSeriesCatalogPage(
        pageNumber: Int,
        sort: CatalogSort,
        status: SeriesStatus,
    ): String = seriesCatalogPageHandler(pageNumber, sort, status)

    override suspend fun fetchSchedulePage(): String = schedulePageHandler()

    override suspend fun fetchDetails(detailsUrl: String): String = detailsHandler(detailsUrl)

    override suspend fun fetchSeasonWatchedEpisodeMarks(
        refererUrl: String,
        serialId: String,
    ): String = watchedEpisodeMarksHandler(serialId)

    override suspend fun fetchTorrentRedirect(playEpisodeId: String): String =
        torrentHandler(playEpisodeId)

    override suspend fun fetchTorrentPage(url: String): String = torrentPageHandler(url)

    override suspend fun setEpisodeWatched(
        detailsUrl: String,
        playEpisodeId: String,
        ajaxSessionToken: String,
        targetWatched: Boolean,
    ): Boolean = markEpisodeHandler(detailsUrl, playEpisodeId, ajaxSessionToken, targetWatched)

    override suspend fun toggleFavorite(
        refererUrl: String,
        favoriteTargetId: Int,
        ajaxSessionToken: String,
    ): FavoriteToggleNetworkResult =
        favoriteToggleHandler(refererUrl, favoriteTargetId, ajaxSessionToken)

    override suspend fun fetchAccountPage(path: String): String = accountPageHandler(path)
}

private fun seriesDetailsWithFavoriteState(
    isFavorite: Boolean,
    includeSessionToken: Boolean,
): String {
    val favoriteBlock = if (isFavorite) {
        """
        <div class="favorites-btn" title="Сериал в избранном" onClick="FollowSerial(915, false)">
            <div class="icon"></div>убрать из избранного
        </div>
        """.trimIndent()
    } else {
        """
        <div class="favorites-btn2" title="Добавить сериал в избранное" onClick="FollowSerial(915, false)">
            <div class="icon"></div>добавить в избранное
        </div>
        """.trimIndent()
    }
    val withFavoriteButton = fixture("series-details.html").replace(
        oldValue = """<div class="breadcrumbs-pane">""",
        newValue = "$favoriteBlock\n\t\t<div class=\"breadcrumbs-pane\">",
    )

    if (!includeSessionToken) {
        return withFavoriteButton
    }

    return withFavoriteButton.replace(
        oldValue = "let UserData = {};",
        newValue = """
            let UserData = {};
            UserData.id = 42;
            UserData.session = 'ajax-session-token';
        """.trimIndent(),
    )
}

private fun seriesEpisodeDetailsHtml(playEpisodeId: String?): String {
    val playButton = playEpisodeId?.let {
        """<div title="" class="external-btn" onClick="PlayEpisode('$it')"></div>"""
    }.orEmpty()
    return fixture("series-details.html").replace(
        oldValue = """<div title="" class="external-btn" onClick="PlayEpisode('362009013')"></div>""",
        newValue = playButton,
    )
}

private fun seriesFavoritePageHtml(isFavorite: Boolean, includeSessionToken: Boolean): String {
    val favoriteBlock = if (isFavorite) {
        """
        <div class="favorites-btn" title="Сериал в избранном" onClick="FollowSerial(915, false)">
            <div class="icon"></div>убрать из избранного
        </div>
        """.trimIndent()
    } else {
        """
        <div class="favorites-btn2" title="Добавить сериал в избранное" onClick="FollowSerial(915, false)">
            <div class="icon"></div>добавить в избранное
        </div>
        """.trimIndent()
    }

    val userData = if (includeSessionToken) {
        """
        <script>
            let UserData = {};
            UserData.id = 42;
            UserData.session = 'ajax-session-token';
        </script>
        """.trimIndent()
    } else {
        "<script>let UserData = {};</script>"
    }

    return """
        <html>
            <body>
                $favoriteBlock
                $userData
            </body>
        </html>
    """.trimIndent()
}

private fun seriesRootPageWithStatusHtml(): String = """
    <html>
        <body>
            <div class="title-block">
                <div class="status">
                    Статус:
                    Идет 9 сезон. Следующая серия: 21 марта 2026 года
                </div>
            </div>
        </body>
    </html>
""".trimIndent()

private fun expectedTedGuide(): SeriesGuide = SeriesGuide(
    seriesTitleRu = "Третий лишний",
    posterUrl = "/Static/Images/810/Posters/image.jpg",
    selectedEpisodeDetailsUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_8/",
    seasons = listOf(
        com.kraat.lostfilmnewtv.data.model.SeriesGuideSeason(
            seasonNumber = 2,
            episodes = listOf(
                com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode(
                    detailsUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_8/",
                    episodeId = "810002008",
                    seasonNumber = 2,
                    episodeNumber = 8,
                    episodeTitleRu = "Левые новости",
                    releaseDateRu = "24.03.2026",
                    isWatched = false,
                ),
                com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode(
                    detailsUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_7/",
                    episodeId = "810002007",
                    seasonNumber = 2,
                    episodeNumber = 7,
                    episodeTitleRu = "Сьюзен мотает срок",
                    releaseDateRu = "21.03.2026",
                    isWatched = true,
                ),
            ),
        ),
        com.kraat.lostfilmnewtv.data.model.SeriesGuideSeason(
            seasonNumber = 1,
            episodes = listOf(
                com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode(
                    detailsUrl = "https://www.lostfilm.today/series/Ted/season_1/episode_3/",
                    episodeId = "810001003",
                    seasonNumber = 1,
                    episodeNumber = 3,
                    episodeTitleRu = "Эяктильная дисфункция",
                    releaseDateRu = "27.01.2024",
                    isWatched = true,
                ),
                com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode(
                    detailsUrl = "https://www.lostfilm.today/series/Ted/season_1/episode_1/",
                    episodeId = "810001001",
                    seasonNumber = 1,
                    episodeNumber = 1,
                    episodeTitleRu = "Просто скажи «да»",
                    releaseDateRu = "15.01.2024",
                    isWatched = false,
                ),
            ),
        ),
    ),
)

private fun redirectWrapperHtml(): String = """
    <html>
        <head>
            <script type="text/javascript">
                top.location.replace("/");
            </script>
        </head>
        <body></body>
    </html>
""".trimIndent()

private fun partialFavoriteFeedHtml(): String = """
    <html>
        <body>
            <a class="new-movie" href="/series/example_show/season_4/episode_7/" title="Пример шоу">
                <div class="title">4 сезон 7 серия</div>
            </a>
        </body>
    </html>
""".trimIndent()

private fun favoriteSeriesAccountPageHtml(): String = """
    <html>
        <body>
            <div class="serials-list-box">
                <div class="serial-box">
                    <img src="/Static/Images/1/Posters/icon.jpg" class="avatar" />
                    <div class="subscribe-box active" title="Сериал добавлен в избранное. Удалить из избранного?" id="fav_1"></div>
                    <a class="body" href="/series/alpha">
                        <div class="title-ru">Alpha</div>
                    </a>
                </div>
                <div class="serial-box">
                    <img src="/Static/Images/2/Posters/icon.jpg" class="avatar" />
                    <div class="subscribe-box active" title="Сериал добавлен в избранное. Удалить из избранного?" id="fav_2"></div>
                    <a class="body" href="/series/beta">
                        <div class="title-ru">Beta</div>
                    </a>
                </div>
                <div class="serial-box">
                    <img src="/Static/Images/3/Posters/icon.jpg" class="avatar" />
                    <div class="subscribe-box" title="Добавить сериал в избранное" id="fav_3"></div>
                    <a class="body" href="/series/outsider">
                        <div class="title-ru">Outsider</div>
                    </a>
                </div>
            </div>
            <div class="new_episodes">
                <a class="new-movie" href="/series/outsider/season_9/episode_9/" title="Outsider">
                    <div class="date">17.03.2026</div>
                    <img src="/Static/Images/3/Posters/image_s9.jpg" />
                </a>
            </div>
        </body>
    </html>
""".trimIndent()

private fun favoriteSeriesSeasonsPageHtml(
    seriesSlug: String,
    serialId: String,
    episodes: List<SeasonEpisodeRow>,
): String {
    val rows = episodes.joinToString(separator = "\n") { episode ->
        val seasonPath = episode.seasonNumber?.let { "season_$it" } ?: "additional"
        val episodeLabel = episode.seasonNumber?.let { "$it сезон ${episode.episodeNumber} серия" }
            ?: "Спецэпизод ${episode.episodeNumber}"
        """
        <tr>
            <td class="alpha">
                <div class="haveseen-btn" data-episode="${episode.episodeId}"></div>
            </td>
            <td class="beta" onClick="goTo('/series/$seriesSlug/$seasonPath/episode_${episode.episodeNumber}/',false)">
                $episodeLabel
            </td>
            <td class="gamma" onClick="goTo('/series/$seriesSlug/$seasonPath/episode_${episode.episodeNumber}/',false)">
                ${episode.episodeTitle}
            </td>
            <td class="delta">
                Ru: ${episode.releaseDateRu}<br />
            </td>
        </tr>
        """.trimIndent()
    }

    return """
        <html>
            <head>
                <script>
                    var serial_id = '$serialId';
                </script>
            </head>
            <body>
                <table class="movie-details-block">
                    $rows
                </table>
            </body>
        </html>
    """.trimIndent()
}

private fun favoriteSeriesRootPageHtml(
    seriesSlug: String,
    watchedEpisodeIds: Set<String>,
): String {
    val rows = listOf(
        Triple("1072001004", "1 сезон 4 серия", false),
        Triple("1072001003", "1 сезон 3 серия", true),
        Triple("1072001002", "1 сезон 2 серия", true),
        Triple("1072001001", "1 сезон 1 серия", true),
    ).joinToString(separator = "\n") { (episodeId, label, available) ->
        val checkedClass = if (watchedEpisodeIds.contains(episodeId)) " checked" else ""
        val title = when {
            !available -> "Пометить серию как просмотренную можно только после выхода серии"
            watchedEpisodeIds.contains(episodeId) -> "Серия просмотрена"
            else -> "Пометить серию как просмотренную"
        }
        val rowClass = if (available) "" else """ class="not-available""""
        """
        <tr$rowClass>
            <td class="alpha">
                <div class="haveseen-btn$checkedClass" title="$title" data-episode="$episodeId"></div>
            </td>
            <td class="beta" onClick="goTo('/series/$seriesSlug/season_1/episode_${episodeId.takeLast(
            1,
        )}/',false)">$label</td>
        </tr>
        """.trimIndent()
    }

    return """
        <html>
            <body>
                <table class="movie-parts-list">
                    $rows
                </table>
            </body>
        </html>
    """.trimIndent()
}

private fun expectedSearchItems(): List<LostFilmSearchItem> = listOf(
    LostFilmSearchItem(
        titleRu = "Дом дракона",
        titleEn = "House of the Dragon",
        subtitle = "Статус: Идет • Год выхода: 2022 • Канал: HBO",
        posterUrl = "/Static/Images/676/Posters/image.jpg",
        targetUrl = "https://www.lostfilm.today/series/House_of_the_Dragon",
        kind = ReleaseKind.SERIES,
    ),
    LostFilmSearchItem(
        titleRu = "Путь дракона",
        titleEn = "The Way of the Dragon",
        subtitle = "Год выхода: 1972 • Жанр: Боевик",
        posterUrl = "/Static/Images/1112/Posters/image.jpg",
        targetUrl = "https://www.lostfilm.today/movies/The_Way_of_the_Dragon",
        kind = ReleaseKind.MOVIE,
    ),
)

private data class SeasonEpisodeRow(
    val seasonNumber: Int?,
    val episodeNumber: Int,
    val episodeTitle: String,
    val releaseDateRu: String,
    val episodeId: String,
)
