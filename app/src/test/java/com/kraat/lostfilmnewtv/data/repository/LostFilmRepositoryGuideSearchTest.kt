package com.kraat.lostfilmnewtv.data.repository

import com.kraat.lostfilmnewtv.data.parser.fixture
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepositoryImpl
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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
}
