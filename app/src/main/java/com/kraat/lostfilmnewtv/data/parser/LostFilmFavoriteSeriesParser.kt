package com.kraat.lostfilmnewtv.data.parser

import org.jsoup.Jsoup
import org.jsoup.nodes.Element

data class FavoriteSeriesRef(val titleRu: String, val posterUrl: String, val seriesUrl: String)

class LostFilmFavoriteSeriesParser(private val baseUrl: () -> String) {
    fun parse(html: String): List<FavoriteSeriesRef> {
        val document = Jsoup.parse(html, baseUrl())

        val list = document.selectFirst(".serials-list-box")
            ?: throw LostFilmMarkupException("Favorite series list is missing")
        val rows = list.select(".serial-box")
        if (rows.isEmpty() && list.children().isNotEmpty()) {
            throw LostFilmMarkupException("Unrecognized favorite series list")
        }
        return rows.mapNotNull(::parseRow).distinctBy { it.seriesUrl }
    }

    private fun parseRow(box: Element): FavoriteSeriesRef? {
        val seriesHref = box.selectFirst("a.body")?.attr("href").orEmpty().trim()
        val seriesUrl = if (seriesHref.isBlank()) "" else resolveUrl(seriesHref, baseUrl())
        val path = seriesUrl.substringAfter("://").substringAfter("/", "")
        val subscription = if (path.startsWith("movies/") && path != "movies/") {
            null
        } else {
            box.selectFirst(".subscribe-box")
                ?: throw LostFilmMarkupException("Subscription indicator is missing")
        }
        if (subscription?.hasClass("active") != true) return null

        val titleRu = box.selectFirst(".title-ru").textOrEmpty()
        val posterUrl = box.lostFilmImagePath("img.avatar, a.body img", baseUrl()).orEmpty()

        if (titleRu.isBlank() || !path.startsWith("series/") || path == "series/") {
            throw LostFilmMarkupException("Invalid favorite series row")
        }

        return FavoriteSeriesRef(
            titleRu = titleRu,
            posterUrl = posterUrl,
            seriesUrl = seriesUrl,
        )
    }
}
