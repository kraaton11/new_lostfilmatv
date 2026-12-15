package com.kraat.lostfilmnewtv.data.parser

import com.kraat.lostfilmnewtv.data.parser.BASE_URL
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Регрессии на устойчивость парсеров: смена вёрстки, мусорные даты, нестандартный JSON.
 * Тесты намеренно не используют Robolectric — парсеры должны работать на чистой JVM.
 */
class LostFilmParserHardeningTest {

    // ---- Лента релизов -------------------------------------------------------------------

    @Test
    fun listParser_throwsMarkupExceptionWhenRowsExistButNoneParsed() {
        val html = """<div class="serials-list"><div class="row">""" +
            """<span>Нет ссылки</span></div></div>"""

        val error = assertThrows(LostFilmMarkupException::class.java) {
            LostFilmListParser { BASE_URL }.parse(html, pageNumber = 1)
        }

        // Должна ловиться существующими catch (IOException) в репозитории.
        assertTrue(error is IOException)
    }

    @Test
    fun listParser_returnsEmptyListForGenuinelyEmptyPage() {
        val html = """<div class="serials-list"></div>"""

        assertTrue(LostFilmListParser { BASE_URL }.parse(html, pageNumber = 9).isEmpty())
    }

    @Test
    fun listParser_readsSeasonAndEpisodeLabelRegardlessOfCaseAndSpacing() {
        val html = """
            <div class="serials-list"><div class="row">
                <a class="no-decoration" href="/series/Test/season_3/episode_7/">
                    <div class="overlay"><div class="left-part">3 СЕЗОН 7 СЕРИЯ</div></div>
                    <div class="name-ru">Тест</div>
                </a>
            </div></div>
        """.trimIndent()

        val item = LostFilmListParser { BASE_URL }.parse(html, pageNumber = 1).single()

        assertEquals(3 to 7, item.seasonNumber to item.episodeNumber)
    }

    // ---- Гид по сезонам / избранное -----------------------------------------------------

    @Test
    fun guide_keepsEpisodeWhenDateIsPlaceholderTextAndSupportsDoubleQuotedGoTo() {
        val html = """
            <div class="serie-block"><table class="movie-parts-list">
                <tr><td class="beta" onclick="goTo('/series/Test/season_1/episode_2/')"></td>
                    <td class="gamma">Скоро</td>
                    <td class="delta">Ru: Дата уточняется</td></tr>
                <tr><td class="beta" onclick='goTo("/series/Test/season_1/episode_3/")'></td>
                    <td class="gamma">Другая</td>
                    <td class="delta">Ru: 05.03.2026 Eng: 04.03.2026</td></tr>
            </table></div>
        """.trimIndent()

        val episodes = LostFilmSeasonEpisodesParser {
            BASE_URL
        }.parseGuide(html).flatMap { it.episodes }

        assertEquals(listOf(2, 3), episodes.map { it.episodeNumber })
        assertEquals(listOf("", "05.03.2026"), episodes.map { it.releaseDateRu })
    }

    @Test
    fun guideAndFavorites_shareWatchedDetectionByTrimmedEpisodeId() {
        val html = """
            <div class="serie-block"><table class="movie-parts-list">
                <tr><td class="beta" onclick="goTo('/series/Test/season_1/episode_1/')">
                        <div class="haveseen-btn" data-episode=" 555 "></div></td>
                    <td class="gamma">Первая</td>
                    <td class="delta"><span data-released="01.01.2026"></span></td></tr>
            </table></div>
        """.trimIndent()
        val parser = LostFilmSeasonEpisodesParser { BASE_URL }
        val watched = setOf("555")

        val guideEpisode = parser.parseGuide(html, watched).single().episodes.single()
        val favoriteEpisode = parser
            .parse(html, FavoriteSeriesRef("Тест", "", "$BASE_URL/series/Test"), 0L, watched)
            .single()

        assertEquals("555", guideEpisode.episodeId)
        assertTrue(guideEpisode.isWatched)
        assertTrue(favoriteEpisode.isWatched)
    }

    // ---- Расписание ---------------------------------------------------------------------

    @Test
    fun schedule_skipsImpossibleDatesInsteadOfFailingWholeMonth() {
        val html = """
            <div class="schedule-list-page">
                <div class="active-month">Март 2026</div>
                <table class="schedule-list">
                    <tr><th>Позже</th></tr>
                    <tr>
                        <td class="alpha"><div class="title-block"><span class="ru">Сломанная дата</span></div></td>
                        <td class="beta" onclick="goTo('/series/Broken/season_1/episode_1/')"><span class="count">1 сезон 1 серия</span></td>
                        <td class="gamma">Серия</td>
                        <td class="delta">Пн, 31.02.2026</td>
                    </tr>
                    <tr>
                        <td class="alpha"><div class="title-block"><span class="ru">Нормальная дата</span></div></td>
                        <td class="beta" onclick="goTo('/series/Fine/season_1/episode_2/')"><span class="count">1 сезон 2 серия</span></td>
                        <td class="gamma">Серия</td>
                        <td class="delta">Вт, 03.03.2026</td>
                    </tr>
                </table>
            </div>
        """.trimIndent()

        val month = LostFilmScheduleParser { BASE_URL }.parse(html)

        assertEquals(listOf("Нормальная дата"), month.days.flatMap { it.items }.map { it.title })
    }

    // ---- Каталог (JSON) -----------------------------------------------------------------

    @Test
    fun catalogJson_throwsMarkupExceptionForHtmlInsteadOfJson() {
        val error = assertThrows(LostFilmMarkupException::class.java) {
            LostFilmSeriesCatalogParser {
                BASE_URL
            }.parseSearchJson("<html>captcha</html>", pageNumber = 1)
        }

        assertTrue(error is IOException)
    }

    @Test
    fun catalogJson_throwsMarkupExceptionForNonObjectRoot() {
        assertThrows(LostFilmMarkupException::class.java) {
            LostFilmSeriesCatalogParser { BASE_URL }.parseSearchJson("[]", pageNumber = 1)
        }
    }

    @Test
    fun catalogJson_treatsNonArrayDataAsEmpty() {
        val items = LostFilmSeriesCatalogParser {
            BASE_URL
        }.parseSearchJson("""{"data":{}}""", pageNumber = 1)

        assertTrue(items.isEmpty())
    }

    // ---- Обзор сериала ------------------------------------------------------------------

    @Test
    fun overview_readsLabeledValueOnLastLineWithoutTrailingBreak() {
        val html = """
            <div class="details-pane">
                <div class="right-box">Жанр: <a href="/series/?g=2">Драма</a></div>
            </div>
        """.trimIndent()

        val overview = LostFilmSeriesOverviewParser { BASE_URL }.parse(html, "/series/Test")

        assertEquals("Драма", overview.genresRu)
    }

    // ---- Детали -------------------------------------------------------------------------

    @Test
    fun torrentRedirect_decodesHtmlEscapedAmpersands() {
        val html = """<a href="/V/?c=1&amp;s=2&amp;e=3">скачать</a>"""

        assertEquals(
            "$BASE_URL/V/?c=1&s=2&e=3",
            LostFilmDetailsParser {
                BASE_URL
            }.parseTorrentRedirect(html),
        )
    }

    @Test
    fun ajaxSessionToken_survivesNestedObjectsAndBracesInStrings() {
        val parser = LostFilmDetailsParser { BASE_URL }

        assertEquals(
            "tok-123",
            parser.parseAjaxSessionToken(
                """<script>let UserData = {"profile":{"id":1},"session":"tok-123"};</script>""",
            ),
        )
        assertEquals(
            "tok-456",
            parser.parseAjaxSessionToken(
                """<script>UserData = {"note":"a}b","session":"tok-456"};</script>""",
            ),
        )
        assertNull(parser.parseAjaxSessionToken("<script>var other = {};</script>"))
    }

    @Test
    fun parseSeries_documentOverloadMatchesStringOverload() {
        val parser = LostFilmDetailsParser { BASE_URL }
        val url = "/series/Test/season_2/episode_4/"
        val html = """<div class="breadcrumbs-pane"><a href="/series/Test/">Тест</a></div>"""

        assertEquals(
            parser.parseSeries(html, url, fetchedAt = 1L),
            parser.parseSeries(org.jsoup.Jsoup.parse(html, BASE_URL), url, fetchedAt = 1L),
        )
    }

    // ---- Избранные сериалы (раньше тестов не было) --------------------------------------

    @Test
    fun favoriteSeries_returnsOnlySubscribedSeriesWithoutDuplicates() {
        val html = """
            <div class="serials-list-box">
                <div class="serial-box"><div class="subscribe-box active"></div>
                    <a class="body" href="/series/Alpha"><div class="title-ru">Альфа</div>
                    <img class="avatar" src="/Static/Images/1/Posters/image.jpg"></a></div>
                <div class="serial-box"><div class="subscribe-box"></div>
                    <a class="body" href="/series/Beta"><div class="title-ru">Бета</div></a></div>
                <div class="serial-box"><div class="subscribe-box active"></div>
                    <a class="body" href="/series/Alpha"><div class="title-ru">Альфа (дубль)</div></a></div>
            </div>
        """.trimIndent()

        val series = LostFilmFavoriteSeriesParser { BASE_URL }.parse(html)

        assertEquals(1, series.size)
        assertEquals("Альфа", series.single().titleRu)
        assertEquals("$BASE_URL/series/Alpha", series.single().seriesUrl)
        assertEquals("/Static/Images/1/Posters/image.jpg", series.single().posterUrl)
    }

    @Test
    fun favoriteSeries_skipsMovieCardsWithoutSubscriptionControls() {
        val html = """
            <div class="serials-list-box">
                <div class="serial-box"><div class="subscribe-box active"></div>
                    <a class="body" href="/series/Alpha"><div class="title-ru">Альфа</div></a>
                </div>
                <div class="serial-box">
                    <img class="avatar" src="/Static/Images/1/Posters/image.jpg">
                    <a class="body" href="/movies/Beta"><div class="title-ru">Бета</div></a>
                </div>
            </div>
        """.trimIndent()

        val series = LostFilmFavoriteSeriesParser { BASE_URL }.parse(html)

        assertEquals(listOf("Альфа"), series.map { it.titleRu })
    }
}
