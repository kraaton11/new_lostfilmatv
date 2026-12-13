package com.kraat.lostfilmnewtv.data.parser

import com.kraat.lostfilmnewtv.data.model.FavoriteTargetKind
import com.kraat.lostfilmnewtv.data.parser.BASE_URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LostFilmDetailsParserTest {
    @Test
    fun parsesEpisodePlotFromDescriptionBlock() {
        val details = LostFilmDetailsParser { BASE_URL }.parseSeries(
            """
            <meta name="description" content="Страница эпизода, новости и комментарии">
            <div class="text-block description">
                <div class="spoiler-warning">Возможны спойлеры!</div>
                <div class="body"><div class="body">Герои узнают правду.</div><a>Подробно</a></div>
            </div>
            """.trimIndent(),
            "/series/Ted/season_2/episode_8/",
        )

        assertEquals("Герои узнают правду.", details.episodeOverviewRu)
    }

    @Test
    fun parses_series_details_withRuDateOnly() {
        val details = LostFilmDetailsParser { BASE_URL }.parseSeries(
            fixture("series-details.html"),
            "/series/9-1-1/season_9/episode_13/",
        )

        assertEquals("9-1-1", details.titleRu)
        assertEquals(9, details.seasonNumber)
        assertEquals(13, details.episodeNumber)
        assertEquals("14 марта 2026", details.releaseDateRu)
        assertEquals("/Static/Images/362/Posters/icon_s9.jpg", details.posterUrl)
        assertEquals("/Static/Images/362/Posters/e_9_13.jpg", details.backdropUrl)
    }

    @Test
    fun parses_movie_details_withoutSeasonOrEpisode() {
        val details = LostFilmDetailsParser { BASE_URL }.parseMovie(
            fixture("movie-details.html"),
            "/movies/Irreversible",
        )

        assertEquals("Необратимость", details.titleRu)
        assertNull(details.seasonNumber)
        assertNull(details.episodeNumber)
        assertEquals("13 марта 2026", details.releaseDateRu)
        assertEquals(2002, details.originalReleaseYear)
        assertEquals(listOf("Драма", "Триллер", "Криминал"), details.movieMetadata?.genres)
        assertEquals(97, details.movieMetadata?.durationMinutes)
        assertEquals("7.3", details.movieMetadata?.imdbRating)
        assertEquals("/Static/Images/1080/Posters/poster.jpg", details.posterUrl)
        assertNull(details.backdropUrl)
        val movieDescription = details.episodeOverviewRu.orEmpty()
        assertTrue(movieDescription, movieDescription.contains("один из самых радикальных"))
        assertTrue(movieDescription, movieDescription.contains("История разворачивается"))
        assertFalse(movieDescription, movieDescription.contains("Подробно"))
    }

    @Test
    fun parsesSeriesPlayEpisodeId() {
        val details = LostFilmDetailsParser { BASE_URL }.parseSeries(
            fixture("series-details.html"),
            "/series/9-1-1/season_9/episode_13/",
        )

        assertEquals("362009013", details.playEpisodeId)
    }

    @Test
    fun parsesAdditionalEpisodeDetails_withoutSeasonNumber() {
        val details = LostFilmDetailsParser { BASE_URL }.parseSeries(
            fixture("series-details.html"),
            "/series/The_Bear/additional/episode_1/",
        )

        assertNull(details.seasonNumber)
        assertEquals(1, details.episodeNumber)
    }

    @Test
    fun parsesSeriesStatus_fromSeriesRootPage() {
        val html = """
            <html>
                <body>
                    <div class="title-block">
                        <div class="status">
                            Статус:
                            Идет 1 сезон. Следующая серия: 12 апреля 2026 года
                        </div>
                    </div>
                </body>
            </html>
        """.trimIndent()

        val status = LostFilmDetailsParser { BASE_URL }.parseSeriesStatus(html)

        assertEquals("Идет 1 сезон. Следующая серия: 12 апреля 2026 года", status)
        val parsed = parseSeriesStatusText(status)
        assertEquals("Идет 1 сезон", parsed.status)
        assertEquals("12 апреля 2026 года", parsed.nextDate)
    }

    @Test
    fun parsesAjaxSessionTokenFromAuthenticatedUserData() {
        val html = """
            <html>
                <body>
                    <script type="text/javascript">
                        let UserData = {"id":42,"session":"ajax-session-token","auto_seen":"1"};
                    </script>
                </body>
            </html>
        """.trimIndent()

        val token = LostFilmDetailsParser { BASE_URL }.parseAjaxSessionToken(html)

        assertEquals("ajax-session-token", token)
    }

    @Test
    fun parsesAjaxSessionTokenFromSequentialUserDataAssignments() {
        val html = """
            <html>
                <body>
                    <script type="text/javascript">
                        UserData = {};
                        UserData.id = 7431747;
                        UserData.level = 1;
                        UserData.session = 'ajax-session-token';
                        UserData.auto_seen = '';
                    </script>
                </body>
            </html>
        """.trimIndent()

        val token = LostFilmDetailsParser { BASE_URL }.parseAjaxSessionToken(html)

        assertEquals("ajax-session-token", token)
    }

    @Test
    fun parsesWatchedState_fromDetailsButton() {
        val parser = LostFilmDetailsParser { BASE_URL }

        assertFalse(parser.parseWatchedState(fixture("series-details.html"))!!)

        val watchedHtml = fixture("series-details.html")
            .replace(
                oldValue = """<div class="isawthat-btn " """ +
                    """title="Пометить серию как просмотренную"""",
                newValue = """<div class="isawthat-btn checked" title="Серия просмотрена"""",
            )
            .replace(
                oldValue = "Серия не просмотрена</div>",
                newValue = "Серия просмотрена</div>",
            )

        assertTrue(parser.parseWatchedState(watchedHtml)!!)
    }

    @Test
    fun parsesSeriesFavoriteMetadata_fromFollowSerialAndOffButton() {
        val html = """
            <html>
                <body>
                    <div class="favorites-btn2" title="Добавить сериал в избранное" onClick="FollowSerial(915, false)">
                        <div class="icon"></div>добавить в избранное
                    </div>
                </body>
            </html>
        """.trimIndent()

        val favorite = LostFilmDetailsParser { BASE_URL }.parseFavoriteMetadata(html)

        assertEquals(915, favorite?.targetId)
        assertEquals(FavoriteTargetKind.SERIES, favorite?.targetKind)
        assertEquals(false, favorite?.isFavorite)
    }

    @Test
    fun parsesMovieFavoriteMetadata_fromRootOnButton() {
        val html = """
            <html>
                <body>
                    <div class="favorites-btn" title="Фильм в избранном" onClick="FollowSerial(1080, true)">
                        <div class="icon"></div>убрать из избранного
                    </div>
                </body>
            </html>
        """.trimIndent()

        val favorite = LostFilmDetailsParser { BASE_URL }.parseFavoriteMetadata(html)

        assertEquals(1080, favorite?.targetId)
        assertEquals(FavoriteTargetKind.MOVIE, favorite?.targetKind)
        assertEquals(true, favorite?.isFavorite)
    }

    @Test
    fun parsesFavoriteMetadata_fromSeriesRootButtonType_whenButtonLooksActiveButIsOff() {
        val html = """
            <html>
                <body>
                    <div class="favorites-btn2 active" title="Добавить сериал в избранное" onClick="FollowSerial(42, false)">
                        <div class="icon"></div>добавить в избранное
                    </div>
                </body>
            </html>
        """.trimIndent()

        val favorite = LostFilmDetailsParser { BASE_URL }.parseFavoriteMetadata(html)

        assertEquals(42, favorite?.targetId)
        assertEquals(FavoriteTargetKind.SERIES, favorite?.targetKind)
        assertEquals(false, favorite?.isFavorite)
    }

    @Test
    fun parsesFavoriteMetadata_fromSeriesRootOnButton() {
        val html = """
            <html>
                <body>
                    <div class="favorites-btn" title="Сериал в избранном" onClick="FollowSerial(42, false)">
                        <div class="icon"></div>убрать из избранного
                    </div>
                </body>
            </html>
        """.trimIndent()

        val favorite = LostFilmDetailsParser { BASE_URL }.parseFavoriteMetadata(html)

        assertEquals(42, favorite?.targetId)
        assertEquals(FavoriteTargetKind.SERIES, favorite?.targetKind)
        assertEquals(true, favorite?.isFavorite)
    }

    @Test
    fun parsesTorrentRedirectLink() {
        val link = LostFilmDetailsParser { BASE_URL }.parseTorrentRedirect(
            fixture("torrent-redirect.html"),
        )

        assertEquals(
            "https://www.lostfilm.today/V/?c=1103&s=1&e=1&u=999999&h=fixturehash&n=1&newbie=&br=&ts=1773683822",
            link,
        )
    }

    @Test
    fun parsesTorrentLinksWithQualityLabels() {
        val links = LostFilmDetailsParser { BASE_URL }.parseTorrentLinks(
            fixture("torrent-links.html"),
        )

        assertEquals(
            listOf(
                "1080p",
                "720p",
                "480p",
            ),
            links.map { it.label },
        )
        assertEquals(3, links.size)
        assertFalse(links.any { !it.url.startsWith("https://www.lostfilm.today/V/?") })
    }

    @Test
    fun parsesTorrentOptionsFromVPage() {
        val links = LostFilmDetailsParser { BASE_URL }.parseTorrentLinks(
            fixture("torrent-options-page.html"),
        )

        assertEquals(listOf("SD", "1080p", "720p"), links.map { it.label })
        assertEquals(
            listOf(
                "https://n.tracktor.site/td.php?s=sd-token",
                "https://n.tracktor.site/td.php?s=fullhd-token",
                "https://n.tracktor.site/td.php?s=mp4-token",
            ),
            links.map { it.url },
        )
    }

    @Test
    fun parsesRedirectPageAsGenericVariantForExpansion() {
        val links = LostFilmDetailsParser { BASE_URL }.parseTorrentLinks(
            fixture("torrent-redirect.html"),
        )

        assertEquals(listOf("Вариант 1"), links.map { it.label })
        assertEquals(
            listOf(
                "https://www.lostfilm.today/V/?c=1103&s=1&e=1&u=999999&h=fixturehash&n=1&newbie=&br=&ts=1773683822",
            ),
            links.map { it.url },
        )
    }
}
