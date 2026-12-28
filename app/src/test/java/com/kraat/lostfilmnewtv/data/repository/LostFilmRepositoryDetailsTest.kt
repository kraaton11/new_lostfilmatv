package com.kraat.lostfilmnewtv.data.repository

import com.kraat.lostfilmnewtv.data.db.ReleaseDetailsEntity
import com.kraat.lostfilmnewtv.data.model.FavoriteTargetKind
import com.kraat.lostfilmnewtv.data.model.TorrentLink
import com.kraat.lostfilmnewtv.data.parser.BASE_URL
import com.kraat.lostfilmnewtv.data.parser.LostFilmDetailsParser
import com.kraat.lostfilmnewtv.data.parser.fixture
import com.kraat.lostfilmnewtv.data.parser.toEntity
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepositoryImpl
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val GENERIC_TORRENT_URL =
    "https://www.lostfilm.today/V/?c=1103&s=1&e=1&u=999999" +
        "&h=fixturehash&n=1&newbie=&br=&ts=1773683822"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LostFilmRepositoryEpisodeOpeningTest : LostFilmRepositoryTestBase() {

    private val episodeUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"

    private suspend fun LostFilmRepository.openEpisode(): Boolean? {
        val preview = openDetailsPreview(episodeUrl) as DetailsResult.Success
        val result = if (preview.isStale) checkNotNull(refreshOpenDetails(episodeUrl)) else preview
        val details = result.details
        assertEquals("362009013", details.playEpisodeId)
        return result.watchedOnOpen ?: loadWatchedState(details.detailsUrl)
    }

    @Test
    fun episodeOpeningWatched() = runTest { checkOpening(watched = true) }

    @Test
    fun episodeOpeningUnwatched() = runTest { checkOpening(watched = false) }

    @Test
    fun episodeOpeningStale() = runTest { checkOpening(watched = true, stale = true) }

    @Test
    fun episodeOpeningMissingState() = runTest { checkOpening(watched = false, missing = true) }

    private suspend fun checkOpening(
        watched: Boolean,
        stale: Boolean = false,
        missing: Boolean = false,
    ) {
        val html = fixture("series-details.html")
        val checked = html.replace("isawthat-btn ", "isawthat-btn checked")
        var requests = 0
        val repository = createRepository(
            isAuthenticated = true,
            pageHandler = { error("Unexpected list") },
            detailsHandler = {
                assertEquals(episodeUrl, it)
                requests++
                when {
                    requests == 1 && missing -> html.replace("isawthat-btn", "other")
                    watched -> checked
                    else -> html
                }
            },
        )
        if (stale) {
            val cached = LostFilmDetailsParser { BASE_URL }.parseSeries(
                html,
                episodeUrl,
                NOW - 86_400_000,
            )
            releaseDao.upsertDetails(cached.toEntity())
        }
        assertEquals(watched, repository.openEpisode())
        assertEquals(if (missing) 2 else 1, requests)
        val beforeReopen = requests
        assertEquals(watched, repository.openEpisode())
        assertEquals(1, requests - beforeReopen)
    }

    @Test
    fun episodeOpeningAnonymousUsesOnlyPreview() = runTest {
        var calls = 0
        val repository = createRepository(
            pageHandler = { error("Unexpected list") },
            detailsHandler = {
                calls++
                fixture("series-details.html")
            },
        )
        val result = repository.openDetailsPreview(episodeUrl) as DetailsResult.Success
        assertEquals(null, result.watchedOnOpen)
        assertEquals(1, calls)
    }

    @Test
    fun episodeOpeningAfterHomePreviewReadsCurrentState() = runTest {
        var calls = 0
        val repository = createRepository(
            isAuthenticated = true,
            pageHandler = { error("Unexpected list") },
            detailsHandler = {
                calls++
                val html = fixture("series-details.html")
                if (calls == 1) html else html.replace("isawthat-btn ", "isawthat-btn checked")
            },
        )
        val home = repository.loadDetailsPreview(episodeUrl) as DetailsResult.Success
        assertEquals(null, home.watchedOnOpen)
        assertEquals(1, calls)
        assertEquals(true, repository.openEpisode())
        assertEquals(2, calls)
    }

    @Test
    fun episodeOpeningRetriesAndReusesTokenForBothMutations() = runTest {
        var calls = 0
        val changes = mutableListOf<Boolean>()
        val repository = createRepository(
            isAuthenticated = true,
            pageHandler = { error("Unexpected list") },
            detailsHandler = {
                if (++calls == 1) throw IOException("Offline")
                seriesDetailsWithFavoriteState(isFavorite = false, includeSessionToken = true)
            },
            markEpisodeHandler = { _, _, token, target ->
                assertTrue(token.isNotBlank())
                changes.add(target)
            },
        )
        assertTrue(repository.openDetailsPreview(episodeUrl) is DetailsResult.Error)
        assertEquals(false, repository.openEpisode())
        for (target in listOf(true, false)) {
            assertEquals(target, repository.setEpisodeWatched(episodeUrl, "362009013", target))
        }
        assertEquals(listOf(true, false), changes)
        assertEquals(2, calls)
    }

    @Test
    fun episodeOpeningMissingTokenFetchesItOnlyOnMutation() = runTest {
        var calls = 0
        val repository = createRepository(
            isAuthenticated = true,
            pageHandler = { error("Unexpected list") },
            detailsHandler = {
                seriesDetailsWithFavoriteState(
                    isFavorite = false,
                    includeSessionToken = ++calls > 1,
                )
            },
            markEpisodeHandler = { _, _, token, target -> token.isNotBlank() && target },
        )
        assertEquals(false, repository.openEpisode())
        assertEquals(1, calls)
        assertEquals(true, repository.setEpisodeWatched(episodeUrl, "362009013", true))
        assertEquals(2, calls)
    }

    @Test
    fun episodeOpeningCountsExtrasSeparately() = runTest { countExtras(reuse = true) }

    @Test
    fun episodeOpeningSeparateStatusRequestControl() = runTest { countExtras(reuse = false) }

    private suspend fun countExtras(reuse: Boolean) {
        var episodes = 0
        var roots = 0
        var redirects = 0
        var options = 0
        val repository = createRepository(
            isAuthenticated = true,
            pageHandler = { error("Unexpected list") },
            detailsHandler = {
                if (it == episodeUrl) {
                    episodes++
                    fixture("series-details.html")
                } else {
                    assertEquals("https://www.lostfilm.today/series/9-1-1/", it)
                    roots++
                    seriesFavoritePageHtml(isFavorite = true, includeSessionToken = false)
                }
            },
            torrentHandler = {
                redirects++
                fixture("torrent-redirect.html")
            },
            torrentPageHandler = {
                options++
                fixture("torrent-options-page.html")
            },
        )
        val preview = if (reuse) {
            repository.openDetailsPreview(episodeUrl)
        } else {
            repository.loadDetailsPreview(episodeUrl)
        }
        val result = preview as DetailsResult.Success
        assertEquals(false, result.watchedOnOpen ?: repository.loadWatchedState(episodeUrl))
        repository.loadSeriesOverview(episodeUrl)
        val overview = roots
        assertEquals(true, repository.refreshDetailsMetadata(result.details).isFavorite)
        repository.refreshPlayback(result.details)
        assertEquals(
            listOf(if (reuse) 1 else 2, 1, 1, 1, 1),
            listOf(episodes, overview, roots - overview, redirects, options),
        )
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LostFilmRepositoryDetailsTest : LostFilmRepositoryTestBase() {
    @Test
    fun staleDetails_refreshOnceAndReuseFreshResult() = runTest {
        val url = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        val html = fixture("series-details.html")
        var requests = 0
        val repository = createRepository(
            pageHandler = { error("Unexpected list fetch") },
            detailsHandler = {
                requests++
                html
            },
        )
        val cached = LostFilmDetailsParser { BASE_URL }.parseSeries(html, url, NOW - 86_400_000)
        releaseDao.upsertDetails(cached.toEntity())

        assertEquals(NOW, repository.refreshStaleDetails(url)?.fetchedAt)
        assertEquals(NOW, repository.refreshStaleDetails(url)?.fetchedAt)
        assertEquals(1, requests)
    }

    @Test
    fun staleDetails_throttlesFailedRefresh() = runTest {
        val url = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        var requests = 0
        val repository = createRepository(
            pageHandler = { error("Unexpected list fetch") },
            detailsHandler = {
                requests++
                throw IOException("Offline")
            },
        )

        assertEquals(null, repository.refreshStaleDetails(url))
        assertEquals(null, repository.refreshStaleDetails(url))
        assertEquals(1, requests)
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
        assertEquals(null, result.details.torrentLinks.single().label)
        assertEquals(
            GENERIC_TORRENT_URL,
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
                TorrentLink(
                    label = "Вариант 1",
                    url = GENERIC_TORRENT_URL,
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
    fun refreshPlayback_propagatesCancellationWhileRecoveringEpisodeId() = runTest {
        val url = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        val preview = LostFilmDetailsParser { BASE_URL }.parseSeries(
            html = fixture("series-details.html"),
            detailsUrl = url,
            fetchedAt = NOW,
        ).copy(
            playEpisodeId = null,
            favoriteTargetId = 1,
            isFavorite = false,
            seriesStatusRu = "OK",
        )
        val cancelled = CancellationException("Episode request cancelled")
        val repository = createRepository(
            pageHandler = { error("Unexpected page request") },
            detailsHandler = { requested ->
                if (requested == url) throw cancelled
                seriesRootPageWithStatusHtml()
            },
            isAuthenticated = true,
        )

        val failure = runCatching { repository.refreshPlayback(preview) }.exceptionOrNull()

        assertTrue(failure is CancellationException)
        assertEquals(cancelled.message, failure?.message)
    }

    @Test
    fun feedPreviewUsesLocalSummaryWithoutNetworking() = runTest {
        seedPage(1, NOW)
        val summary = releaseDao.getPageSummaries(1).first()
        val repository = createRepository(pageHandler = { error("Unexpected network request") })
        val preview = requireNotNull(repository.loadFeedPreview(summary.detailsUrl))
        assertEquals(summary.titleRu, preview.titleRu)
        assertEquals(summary.posterUrl, preview.posterUrl)
        assertEquals(summary.episodeNumber, preview.episodeNumber)
        assertTrue(preview.torrentLinks.isEmpty())
    }

    @Test
    fun independentCacheUpdatesPreserveBothResultsAndIgnorePreviousVersion() = runTest {
        val url = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        seedDetails(url, NOW)
        val initial = requireNotNull(releaseDao.getReleaseDetails(url))
        val links = initial.copy(playEpisodeId = "42", torrentLinksJson = "[]")
        val metadata = initial.copy(isFavorite = true, seriesStatusRu = "OK")
        releaseDao.updatePlayback(links)
        releaseDao.updateMetadata(metadata)
        assertEquals("42", releaseDao.getReleaseDetails(url)?.playEpisodeId)
        releaseDao.updatePlayback(links.copy(playEpisodeId = "43"))
        assertEquals(true, releaseDao.getReleaseDetails(url)?.isFavorite)
        releaseDao.updateMetadata(initial.copy(fetchedAt = NOW - 1))
        releaseDao.updatePlayback(initial.copy(fetchedAt = NOW - 1))
        assertEquals("43", releaseDao.getReleaseDetails(url)?.playEpisodeId)
        assertEquals("OK", releaseDao.getReleaseDetails(url)?.seriesStatusRu)
    }

    @Test
    fun refreshPlayback_loadsTorrentLinks() = runTest {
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

        val result = repository.refreshPlayback(previewDetails)

        assertEquals(listOf("SD", "1080p", "720p"), result.torrentLinks.map { it.label })
    }
}
