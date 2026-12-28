package com.kraat.lostfilmnewtv.data.parser

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito

class LostFilmPageParsingTest {
    private val seasons = LostFilmSeasonEpisodesParser { BASE_URL }
    private val series = FavoriteSeriesRef("Третий лишний", "", "$BASE_URL/series/Ted")

    private fun <T> singleDocument(html: String, parse: () -> T): T =
        Mockito.mockStatic(Jsoup::class.java, Mockito.CALLS_REAL_METHODS).use { jsoup ->
            val result = parse()
            jsoup.verify { Jsoup.parse(html, BASE_URL) }
            jsoup.verifyNoMoreInteractions()
            result
        }

    @Test
    fun releasePageMatchesSeparateParsersAndSkipsAnonymousMarkers() {
        val html = fixture("new-page-1.html")
        val parser = LostFilmListParser { BASE_URL }
        val page = singleDocument(html) { parser.parsePage(html, 1, 42, true) }
        assertEquals(parser.parse(html, 1, 42), page.items)
        assertEquals(parser.parseWatchMarkers(html), page.watchMarkers)
        assertTrue(page.watchMarkers.isNotEmpty())
        assertTrue(page.hasNextPage)
        val anonymous = singleDocument(html) { parser.parsePage(html, 1, 42, false) }
        assertEquals(page.copy(watchMarkers = emptyList()), anonymous)
        assertFalse(parser.parsePage(html, 1482, 42, false).hasNextPage)
    }

    @Test
    fun onlyFirstListSuppliesItemsButAllListsSupplyMarkers() {
        val parser = LostFilmListParser { BASE_URL }
        val html = """
            <div class=serials-list><div class=row><a href="/movies/A"></a></div></div>
            <div class=serials-list><div class=row><a href="/movies/B"></a>
            <span class=isawthat-btn data-episode="12" data-code="1-2"></span></div></div>
        """.trimIndent()
        val page = singleDocument(html) { parser.parsePage(html, 1, 0, true) }
        assertEquals("$BASE_URL/movies/A", page.items.single().detailsUrl)
        assertEquals("$BASE_URL/movies/B", page.watchMarkers.single().detailsUrl)
    }

    @Test
    fun missingPaginationPreservesOriginalRowIndexAndEmptyPageIsTerminal() {
        val parser = LostFilmListParser { BASE_URL }
        val html = """
            <div class=serials-list><div class=row></div>
            <div class=row><a href="/series/Ted/additional/episode_2/"></a></div></div>
        """.trimIndent()
        val page = parser.parsePage(html, 2, 0, true)
        assertEquals(1, page.items.single().positionInPage)
        assertEquals(2, page.items.single().episodeNumber)
        assertNull(page.items.single().seasonNumber)
        assertTrue(page.hasNextPage)
        assertFalse(parser.parsePage("<div class=serials-list></div>", 1, 0, true).hasNextPage)
    }

    @Test
    fun favoriteMarksReuseRowsAndPreserveCheckedEpisodes() {
        val html = fixture("series-guide-ted-seasons.html")
        val ids = setOf("810002007")
        val page = singleDocument(html) {
            seasons.parseFavoriteSeasons(html, series, 42, 2, 2).also {
                val watched = it.withWatchedIds(ids).map { row -> row.isWatched }
                assertEquals(listOf(false, true, true, false), watched)
            }
        }
        assertEquals("810", page.serialId)
        assertEquals("810002008", page.episodeIdsByUrl?.get(page.items.first().detailsUrl))
        assertEquals(seasons.parse(html, series, 42, ids, 2, 2), page.withWatchedIds(ids))
        assertEquals(page.items, page.withWatchedIds(emptySet()))
    }

    @Test
    fun duplicateSpecialUsesFirstDisplayedIdAndLastTableId() {
        val row = """
            <tr onclick="goTo('/series/Ted/additional/episode_1/')">
            <td class=haveseen-btn data-episode=11></td></tr>
        """.trimIndent()
        fun parse(rows: String) = seasons.parseFavoriteSeasons(
            "<table class=movie-parts-list>$rows</table>",
            series,
            42,
            1,
            1,
        )
        val page = parse(row + row.replace("11", "22"))
        assertEquals("22", page.episodeIdsByUrl?.get(page.items.single().detailsUrl))
        assertTrue(page.withWatchedIds(setOf("11")).single().isWatched)
        assertFalse(page.withWatchedIds(setOf("22")).single().isWatched)
        assertNull(parse(row + "<tr><td class=haveseen-btn></td></tr>").episodeIdsByUrl)
        assertEquals(emptyMap<String, String>(), parse("").episodeIdsByUrl)
    }

    @Test
    fun guideRootAndMetadataEachUseOneDocument() {
        val html = fixture("series-guide-ted-seasons.html")
        val (poster, marks) = singleDocument(html) { seasons.parseGuideRoot(html) }
        assertTrue(!poster.isNullOrBlank())
        assertEquals(seasons.parseWatchedEpisodeIdsFromPage(html), marks)
        val metadata = """
            <div class=title-block><span class=status>Статус: Завершён</span></div>
            <div class=favorites-btn onclick="FollowSerial(42, false)">Сериал в избранном</div>
        """.trimIndent()
        val parser = LostFilmDetailsParser { BASE_URL }
        val result = singleDocument(metadata) { parser.parseMetadata(metadata, true) }
        assertEquals("Завершён", result.first)
        assertEquals(42, result.second?.targetId)
        assertEquals(
            parser.parseSeriesStatus(metadata) to parser.parseFavoriteMetadata(metadata),
            result,
        )
    }
}
