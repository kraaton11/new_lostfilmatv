package com.kraat.lostfilmnewtv.data.parser

import com.kraat.lostfilmnewtv.data.parser.BASE_URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LostFilmSeasonEpisodesParserTest {
    private val parser = LostFilmSeasonEpisodesParser { BASE_URL }

    @Test
    fun parseSerialId_extractsSeriesIdFromSeasonPageScript() {
        val html = """
            <html>
                <head>
                    <script>
                        var serial_id = '1072';
                    </script>
                </head>
                <body></body>
            </html>
        """.trimIndent()

        assertEquals("1072", parser.parseSerialId(html))
    }

    @Test
    fun parse_marksEpisodeWatchedWhenAjaxMarksContainEpisodeId() {
        val watchedIds = parser.parseWatchedEpisodeIds("""["1072001002","1072001001"]""")

        assertEquals(setOf("1072001002", "1072001001"), watchedIds)
    }

    @Test
    fun parseWatchedEpisodeIdsFromPage_extractsCheckedGuideEntries() {
        val html = """
            <html>
                <body>
                    <table class="movie-parts-list">
                        <tr>
                            <td class="alpha">
                                <div class="haveseen-btn checked" title="Серия просмотрена" data-episode="1072001003"></div>
                            </td>
                        </tr>
                        <tr>
                            <td class="alpha">
                                <div class="haveseen-btn checked" title="Серия просмотрена" data-episode="1072001002"></div>
                            </td>
                        </tr>
                        <tr>
                            <td class="alpha">
                                <div class="haveseen-btn" title="Пометить серию как просмотренную" data-episode="1072001001"></div>
                            </td>
                        </tr>
                    </table>
                </body>
            </html>
        """.trimIndent()

        val watchedIds = parser.parseWatchedEpisodeIdsFromPage(html)

        assertEquals(setOf("1072001003", "1072001002"), watchedIds)
    }

    @Test
    fun parseGuide_groupsEpisodesBySeason_andExtractsGuideRows() {
        val guide = parser.parseGuide(
            html = fixture("series-guide-ted-seasons.html"),
            watchedEpisodeIds = emptySet(),
        )

        assertEquals(listOf(2, 1), guide.map { it.seasonNumber })
        assertEquals(listOf(8, 7), guide.first().episodes.map { it.episodeNumber })
        assertEquals("Левые новости", guide.first().episodes.first().episodeTitleRu)
        assertEquals(
            "https://www.lostfilm.today/series/Ted/season_2/episode_8/",
            guide.first().episodes.first().detailsUrl,
        )
        assertEquals("24.03.2026", guide.first().episodes.first().releaseDateRu)
        assertFalse(guide.first().episodes.first().isWatched)
    }

    @Test
    fun parse_extractsEpisodeTitlesForFavorites_whenGammaCellUsesNestedDiv() {
        val items = parser.parse(
            html = fixture("series-guide-ted-seasons.html"),
            series = FavoriteSeriesRef(
                titleRu = "Третий лишний",
                posterUrl = "",
                seriesUrl = "https://www.lostfilm.today/series/Ted",
            ),
            fetchedAt = 1_773_576_000_000L,
        )

        assertEquals(4, items.size)
        assertEquals("Левые новости", items.first { it.episodeNumber == 8 }.episodeTitleRu)
        assertEquals("Сьюзен мотает срок", items.first { it.episodeNumber == 7 }.episodeTitleRu)
        assertEquals("/Static/Images/810/Posters/t_shmoster_s2.jpg", items.first().posterUrl)
    }

    @Test
    fun favoritesSkipUnavailablePremiereBeforeSelectingLatestSeasonButKeepItInGuide() {
        val html = """
            <div class="serie-block"><table class="movie-parts-list">
                <tr class="not-available">
                    <td class="alpha"><div class="haveseen-btn"></div></td>
                    <td class="beta" onclick="goTo('/series/Neighbors/season_3/episode_1/')"></td>
                    <td class="gamma">Episode #3.1</td>
                    <td class="delta">Ru: 02.12.2025<br>Eng: 30.11.2025</td>
                </tr>
            </table></div>
            <div class="serie-block">
                <div class="movie-cover-box">
                    <img class="cover" src="/Static/Images/956/Posters/t_shmoster_s2.jpg">
                </div>
                <table class="movie-parts-list"><tr>
                    <td class="alpha"><div class="haveseen-btn" data-episode="956002010"></div></td>
                    <td class="beta" onclick="goTo('/series/Neighbors/season_2/episode_10/')"></td>
                    <td class="gamma">Ночь охотника</td>
                    <td class="delta">Ru: <span data-released="07.06.2026">07.06.2026</span></td>
                </tr></table>
            </div>
        """.trimIndent()
        val series = FavoriteSeriesRef(
            "Друзья и соседи",
            "/Static/Images/956/Posters/icon.jpg",
            "$BASE_URL/series/Neighbors",
        )

        val page = parser.parseFavoriteSeasons(html, series, 0L, Int.MAX_VALUE, maxSeasons = 1)
        val latest = page.withWatchedIds(setOf("956002010")).single()

        assertEquals("Ночь охотника", latest.episodeTitleRu)
        assertEquals("$BASE_URL/series/Neighbors/season_2/episode_10/", latest.detailsUrl)
        assertTrue(latest.isWatched)
        assertEquals(mapOf(latest.detailsUrl to "956002010"), page.episodeIdsByUrl)
        assertEquals(
            "$BASE_URL/Static/Images/956/Posters/shmoster_s2.jpg",
            lostFilmPortraitUrl(latest.posterUrl, BASE_URL),
        )
        assertEquals(listOf(3, 2), parser.parseGuide(html).map { it.seasonNumber })
    }

    @Test
    fun parseGuide_marksEpisodeWatched_whenEpisodeIdPresentInWatchedSetOrCheckedInPage() {
        val guide = parser.parseGuide(
            html = fixture("series-guide-ted-seasons.html"),
            watchedEpisodeIds = setOf("810002007"),
        )

        assertTrue(guide.first().episodes.first { it.episodeNumber == 7 }.isWatched)
        assertTrue(guide.last().episodes.first { it.episodeNumber == 3 }.isWatched)
        assertFalse(guide.last().episodes.first { it.episodeNumber == 1 }.isWatched)
    }
}
