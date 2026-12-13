package com.kraat.lostfilmnewtv.data.parser

import com.kraat.lostfilmnewtv.data.parser.BASE_URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LostFilmParserRegressionTest {
    @Test
    fun watchedStateUsesCurrentEpisodeAndRecognizesNegativeCues() {
        val parser = LostFilmDetailsParser { BASE_URL }
        for (cue in listOf("Серия не просмотрена", "Непросмотрен")) {
            val html = """
                <div class="haveseen-btn checked" data-episode="10"></div>
                <div class="isawthat-btn" data-episode="20" title="$cue">$cue</div>
                <div class="external-btn" onclick="PlayEpisode('20')"></div>
            """.trimIndent()
            assertEquals(false, parser.parseWatchedState(html))
        }
        assertEquals(
            false,
            parser.parseWatchedState(
                """<div class="isawthat-btn" title="Серия не просмотрена"></div>""",
            ),
        )
        assertEquals(
            false,
            parser.parseWatchedState("""<div class="isawthat-btn">Непросмотрен</div>"""),
        )
        assertNull(
            parser.parseWatchedState(
                """<div class="haveseen-btn checked"></div><div class="haveseen-btn"></div>""",
            ),
        )
        assertNull(
            parser.parseWatchedState(
                """<div class="haveseen-btn checked" data-episode="10"></div><div class="external-btn" onclick="PlayEpisode('20')"></div>""",
            ),
        )
    }

    @Test
    fun catalogSkipsMalformedEntriesAndReadsNumericFavoriteFlags() {
        val json = """
            {"data":[
                [],
                {"link":null,"title":"Без ссылки"},
                {"link":[],"title":"Ссылка массив"},
                {"link":"/series/Untitled","title":{}},
                {"link":"/series/Other","title":"Другой","not_favorited":1},
                {"link":"/series/Another","title":"Ещё один","not_favorited":"1"},
                {"link":"/series/First","title":"Первый","title_orig":null},
                {"link":"/series/Second","title":"Второй","title_orig":[],"img":{},"date":[],"not_favorited":"0"}
            ]}
        """.trimIndent()

        val items = LostFilmSeriesCatalogParser {
            BASE_URL
        }.parseSearchJson(json, 2, favoritesOnly = true)
        assertEquals(listOf("Первый", "Второй"), items.map { it.titleRu })
        assertEquals(listOf(6, 7), items.map { it.positionInPage })
        assertEquals(listOf(null, null), items.map { it.episodeTitleRu })
    }

    @Test
    fun guideAndFavoritesIncludeSpecialsAndUndatedEpisodes() {
        val html = """
            <div class="serie-block"><table class="movie-parts-list">
                <tr><td class="beta" onclick="goTo('/series/Test/season_2/episode_4/')"></td>
                    <td class="gamma">Анонс</td><td class="delta"></td></tr>
                <tr><td class="beta" onclick="goTo('/series/Test/additional/episode_3/?x=1#details')"></td>
                    <td class="gamma">Спецэпизод</td>
                    <td class="delta"><span data-released="01.02.2026"></span></td></tr>
            </table></div>
        """.trimIndent()
        val parser = LostFilmSeasonEpisodesParser { BASE_URL }
        val guide = parser.parseGuide(html)
        assertEquals(listOf(2, 0), guide.map { it.seasonNumber })
        assertEquals(
            listOf("", "01.02.2026"),
            guide.flatMap {
                it.episodes
            }.map { it.releaseDateRu },
        )

        val favorites = parser.parse(
            html,
            FavoriteSeriesRef("Тест", "", "$BASE_URL/series/Test"),
            0,
        )
        assertEquals(listOf(2, null), favorites.map { it.seasonNumber })
        assertEquals(listOf(4, 3), favorites.map { it.episodeNumber })
        assertEquals(listOf("", "01.02.2026"), favorites.map { it.releaseDateRu })
    }

    @Test
    fun listAndDetailsReadEpisodeNumbersFromUrlPath() {
        val detailsParser = LostFilmDetailsParser { BASE_URL }
        for ((path, numbers) in listOf(
            "season_2/episode_4" to (2 to 4),
            "additional/episode_3" to (null to 3),
        )) {
            val url = "/series/Test/$path/?next=/season_1/episode_9#details"
            val details = detailsParser.parseSeries("", url)
            assertEquals(numbers, details.seasonNumber to details.episodeNumber)
            val html = """<div class="serials-list"><div class="row">""" +
                """<a class="no-decoration" href="$url">""" +
                """<div class="name-ru">Тест</div></a></div></div>"""
            val item = LostFilmListParser { BASE_URL }.parse(html, 1).single()
            assertEquals(numbers, item.seasonNumber to item.episodeNumber)
        }
    }
}
