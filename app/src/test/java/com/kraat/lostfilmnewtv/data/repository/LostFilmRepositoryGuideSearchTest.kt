package com.kraat.lostfilmnewtv.data.repository

import com.kraat.lostfilmnewtv.data.parser.fixture
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepositoryImpl
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LostFilmRepositoryGuideSearchTest : LostFilmRepositoryTestBase() {

    @Test
    fun loadSeriesGuide_normalizesEpisodeUrl_fetchesSeriesRootAndSeasons_andMergesWatchedIds() =
        runTest {
            val detailsRequests = java.util.Collections.synchronizedList(mutableListOf<String>())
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
                detailsRequests.sorted(),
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

        assertEquals(SeriesGuideResult.Error("Не удалось загрузить гид по сериям"), result)
    }

    @Test
    fun resolveSeriesEntryUrl_returnsFirstUnwatchedEpisode() = runTest {
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = tedDetailsHandler(),
            watchedEpisodeMarksHandler = { """["810001001"]""" },
            isAuthenticated = true,
        )

        val entryUrl = repository.resolveSeriesEntryUrl(
            "https://www.lostfilm.today/series/Ted/",
        )

        assertEquals(
            "https://www.lostfilm.today/series/Ted/season_2/episode_7/",
            entryUrl,
        )
    }

    @Test
    fun resolveSeriesEntryUrl_returnsLatestEpisode_whenEverythingIsWatched() = runTest {
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = tedDetailsHandler(),
            watchedEpisodeMarksHandler = { """["810001001","810002007","810002008"]""" },
            isAuthenticated = true,
        )

        val entryUrl = repository.resolveSeriesEntryUrl(
            "https://www.lostfilm.today/series/Ted/",
        )

        assertEquals(
            "https://www.lostfilm.today/series/Ted/season_2/episode_8/",
            entryUrl,
        )
    }

    @Test
    fun resolveSeriesEntryUrl_returnsLatestEpisode_forAnonymousViewer() = runTest {
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = tedDetailsHandler(),
            isAuthenticated = false,
        )

        val entryUrl = repository.resolveSeriesEntryUrl(
            "https://www.lostfilm.today/series/Ted/",
        )

        assertEquals(
            "https://www.lostfilm.today/series/Ted/season_2/episode_8/",
            entryUrl,
        )
    }

    @Test
    fun resolveSeriesEntryUrl_returnsNull_whenGuideFails() = runTest {
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = { throw IOException("offline") },
            isAuthenticated = true,
        )

        val entryUrl = repository.resolveSeriesEntryUrl(
            "https://www.lostfilm.today/series/Ted/",
        )

        assertNull(entryUrl)
    }

    @Test
    fun markingEpisodeWatchedInvalidatesPrefetchedEpisode() = runTest {
        val root = "https://www.lostfilm.today/series/Ted/"
        val episode = "${root}season_2/episode_7/"
        var watched = false
        var marksRequests = 0
        val repository = createRepository(
            pageHandler = { fixture("new-page-1.html") },
            detailsHandler = { url ->
                if (url == episode) {
                    fixture("series-details.html").replace(
                        "let UserData = {};",
                        "let UserData = {}; UserData.id = 42; UserData.session = 'test-token';",
                    )
                } else {
                    tedDetailsHandler()(url)
                }
            },
            watchedEpisodeMarksHandler = {
                marksRequests++
                if (watched) """["810001001","810002007"]""" else """["810001001"]"""
            },
            markEpisodeHandler = { _, _, _, target ->
                watched = target
                true
            },
            isAuthenticated = true,
        )
        assertEquals(episode, repository.resolveSeriesEntryUrl(root))
        assertEquals(episode, repository.resolveSeriesEntryUrl(root))
        assertEquals(1, marksRequests)
        assertEquals(true, repository.setEpisodeWatched(episode, "810002007", true))
        assertEquals("${root}season_2/episode_8/", repository.resolveSeriesEntryUrl(root))
        assertEquals(2, marksRequests)
    }

    private fun tedDetailsHandler(): suspend (String) -> String = { requestedUrl ->
        when (requestedUrl) {
            "https://www.lostfilm.today/series/Ted/" -> fixture("series-guide-ted-seasons.html")
            "https://www.lostfilm.today/series/Ted/seasons" ->
                org.jsoup.Jsoup.parse(fixture("series-guide-ted-seasons.html")).apply {
                    select(".main_poster").remove()
                }.outerHtml()
            else -> error("Unexpected details request: $requestedUrl")
        }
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
                message = "Не удалось выполнить поиск",
            ),
            result,
        )
    }
}
