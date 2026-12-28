package com.kraat.lostfilmnewtv.data.parser

import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

class LostFilmSeriesCatalogParser(private val baseUrl: () -> String) {
    fun parse(html: String, fetchedAt: Long = 0L): List<ReleaseSummary> {
        val document = Jsoup.parse(html, baseUrl())

        return document.select("#serials_list .row").mapIndexedNotNull { index, row ->
            parseRow(row, index, fetchedAt)
        }
    }

    fun parseSearchJson(
        json: String,
        pageNumber: Int,
        fetchedAt: Long = 0L,
        favoritesOnly: Boolean = false,
    ): List<ReleaseSummary> {
        val root = try {
            Json.parseToJsonElement(json) as? JsonObject
        } catch (e: IllegalArgumentException) {
            throw LostFilmMarkupException(
                "Каталог LostFilm вернул не JSON: возможно, страница обслуживания или капча",
                e,
            )
        } ?: throw LostFilmMarkupException("Каталог LostFilm вернул JSON неожиданной структуры")
        val data = root["data"] as? JsonArray ?: return emptyList()

        return buildList {
            data.forEachIndexed { index, element ->
                val item = element as? JsonObject ?: return@forEachIndexed
                if (favoritesOnly && item.booleanValue("not_favorited")) return@forEachIndexed
                val link = item.stringValue("link").trim().ifBlank { return@forEachIndexed }
                val detailsUrl = resolveUrl(link, baseUrl())
                val titleRu =
                    item.stringValue("title").normalizeText().takeIf { it.isNotBlank() }
                        ?: return@forEachIndexed
                val titleEn = item.stringValue("title_orig").normalizeText().takeIf {
                    it.isNotBlank()
                }
                val posterUrl = lostFilmArtworkPath(item.stringValue("img"), baseUrl()).orEmpty()
                val year = (item["date"] as? JsonPrimitive)?.contentOrNull?.extractYear()

                add(
                    ReleaseSummary(
                        id = detailsUrl,
                        kind = ReleaseKind.SERIES,
                        titleRu = titleRu,
                        episodeTitleRu = titleEn,
                        seasonNumber = if (favoritesOnly) item.statusSeason() else null,
                        episodeNumber = null,
                        releaseDateRu = year?.toString().orEmpty(),
                        posterUrl = posterUrl,
                        detailsUrl = detailsUrl,
                        pageNumber = pageNumber,
                        positionInPage = index,
                        fetchedAt = fetchedAt,
                        availabilityLabel = if (item.booleanValue("not_aired")) "Скоро" else null,
                        originalReleaseYear = year,
                    ),
                )
            }
        }
    }

    private fun parseRow(row: Element, positionInPage: Int, fetchedAt: Long): ReleaseSummary? {
        val contentLink = row.selectFirst("a[href].no-decoration")
            ?: row.selectFirst("a[href*=/series/]")
            ?: return null
        val detailsUrl =
            contentLink.absoluteUrl("href", baseUrl()).takeIf { it.isNotBlank() } ?: return null
        val titleRu =
            contentLink.selectFirst(".name-ru").textOrEmpty().takeIf { it.isNotBlank() }
                ?: return null
        val titleEn = contentLink.selectFirst(".name-en").textOrEmpty().takeIf { it.isNotBlank() }
        val posterUrl = contentLink.lostFilmImagePath(
            "img.thumb, .picture-box img",
            baseUrl(),
        ).orEmpty()
        val availabilityLabel = contentLink.selectFirst(".picture-box .small-block")
            .textOrEmpty()
            .takeIf { it.isNotBlank() }
        val detailsText = contentLink.selectFirst(".details-pane").textOrEmpty()
        val year = detailsText.extractYear()

        return ReleaseSummary(
            id = detailsUrl,
            kind = ReleaseKind.SERIES,
            titleRu = titleRu,
            episodeTitleRu = titleEn,
            seasonNumber = null,
            episodeNumber = null,
            releaseDateRu = year?.toString().orEmpty(),
            posterUrl = posterUrl,
            detailsUrl = detailsUrl,
            pageNumber = 1,
            positionInPage = positionInPage,
            fetchedAt = fetchedAt,
            availabilityLabel = availabilityLabel,
            originalReleaseYear = year,
        )
    }
}

private fun JsonObject.stringValue(key: String): String =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull.orEmpty()

private fun JsonObject.statusSeason(): Int? =
    (this["status_season"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()?.takeIf { it > 0 }

private fun JsonObject.booleanValue(key: String): Boolean =
    (this[key] as? JsonPrimitive)?.let { it.booleanOrNull ?: (it.content == "1") } ?: false
