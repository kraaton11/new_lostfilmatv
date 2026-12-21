package com.kraat.lostfilmnewtv.data.parser

import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.SPECIAL_EPISODES_SEASON_NUMBER
import com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode
import com.kraat.lostfilmnewtv.data.model.SeriesGuideSeason
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

private val goToUrlRegex = Regex("""goTo\(\s*['"]([^'"]+)['"]""")
private val ruReleaseDateRegex = Regex("""Ru:\s*(\d{2}\.\d{2}\.\d{4})""")
private val ruReleaseLabelRegex = Regex("""Ru:\s*(.*?)(?:\s*Eng:|$)""", RegexOption.IGNORE_CASE)
private val seasonSerialIdRegex = Regex("""\bserial_id\s*=\s*['"](\d+)['"]""")

class LostFilmSeasonEpisodesParser(private val baseUrl: () -> String) {
    fun parseSerialId(html: String): String? =
        seasonSerialIdRegex.find(html)?.groupValues?.getOrNull(1)

    fun parseWatchedEpisodeIdsFromPage(html: String): Set<String> =
        parseWatchMarksFromPage(html).filterValues { it }.keys

    internal fun parseWatchMarksFromPage(html: String): Map<String, Boolean> {
        val document = Jsoup.parse(html, baseUrl())
        return document.select(".haveseen-btn, .isawthat-btn")
            .mapNotNull { watchedElement ->
                val isWatched = watchedElement.hasClass("checked") ||
                    watchedElement.attr("title").contains("серия просмотрена", ignoreCase = true) ||
                    watchedElement.attr("title").contains("фильм просмотрен", ignoreCase = true) ||
                    watchedElement.text().contains("серия просмотрена", ignoreCase = true) ||
                    watchedElement.text().contains("фильм просмотрен", ignoreCase = true)

                watchedElement.attr("data-episode")
                    .trim()
                    .takeIf { it.isNotEmpty() }
                    ?.let { it to isWatched }
            }
            .toMap()
    }

    internal fun parseSeasonEpisodeIdsByUrl(html: String): Map<String, String>? {
        val tables = Jsoup.parse(html, baseUrl())
            .select("table.movie-parts-list, table.movie-details-block")
        if (tables.isEmpty()) return null

        val rows = tables.select("tr:has(.haveseen-btn), tr:has(td.beta + td.gamma)")
        val episodes = rows.mapNotNull { parseEpisodeRow(it, emptySet()) }
        return episodes.mapNotNull { row -> row.episodeId?.let { row.detailsUrl to it } }
            .toMap()
            .takeIf { episodes.size == rows.size }
    }

    fun parseWatchedEpisodeIds(response: String): Set<String>? {
        val watchedIds = try {
            when (val payload = Json.parseToJsonElement(response)) {
                is JsonArray -> payload
                else -> payload.jsonObject["data"]?.jsonArray
            }
        } catch (_: IllegalArgumentException) {
            null
        } ?: return null

        val ids = watchedIds.mapNotNull { entry ->
            (entry as? JsonPrimitive)?.content?.trim()?.takeIf { id ->
                id.isNotEmpty() && id.all { it in '0'..'9' }
            }
        }
        return ids.toSet().takeIf { ids.size == watchedIds.size }
    }

    fun parseGuide(
        html: String,
        watchedEpisodeIds: Set<String> = emptySet(),
    ): List<SeriesGuideSeason> = parseGuide(Jsoup.parse(html, baseUrl()), watchedEpisodeIds)

    internal fun parseGuide(
        document: Element,
        watchedEpisodeIds: Set<String>,
    ): List<SeriesGuideSeason> {
        return document.select(".serie-block table.movie-parts-list tr")
            .mapNotNull { row -> parseGuideEpisodeRow(row, watchedEpisodeIds) }
            .groupBy { it.seasonNumber }
            .map { (seasonNumber, episodes) -> SeriesGuideSeason(seasonNumber, episodes) }
    }

    fun parse(
        html: String,
        series: FavoriteSeriesRef,
        fetchedAt: Long,
        watchedEpisodeIds: Set<String> = emptySet(),
        maxEpisodesPerSeason: Int = Int.MAX_VALUE,
        maxSeasons: Int = Int.MAX_VALUE,
    ): List<ReleaseSummary> {
        if (maxEpisodesPerSeason <= 0 || maxSeasons <= 0) {
            return emptyList()
        }

        val document = Jsoup.parse(html, baseUrl())

        val seriesPoster = document.lostFilmImagePath(".main_poster img", baseUrl())
            ?: lostFilmArtworkPath(series.posterUrl, baseUrl())
        val seasonPosters = document.select(".serie-block").associateWith { season ->
            season.lostFilmImagePath(".movie-cover-box img.cover", baseUrl())
        }
        val episodes = document.select("tr")
            .mapNotNull { row ->
                parseFavoriteEpisodeRow(
                    row = row,
                    series = series,
                    posterUrl = seasonPosters[row.closest(".serie-block")] ?: seriesPoster,
                    fetchedAt = fetchedAt,
                    watchedEpisodeIds = watchedEpisodeIds,
                )
            }
            .distinctBy { it.detailsUrl }

        if (maxEpisodesPerSeason == Int.MAX_VALUE && maxSeasons == Int.MAX_VALUE) {
            return episodes
        }

        val episodesBySeason = episodes.groupBy { it.seasonNumber }
        val regularSeasons = episodesBySeason.keys.filterNotNull().sortedDescending().take(
            maxSeasons,
        )
        val selectedSeasons = regularSeasons + listOf<Int?>(null)
        return selectedSeasons
            .mapNotNull(episodesBySeason::get)
            .flatMap { seasonEpisodes ->
                seasonEpisodes
                    .sortedByDescending { it.episodeNumber ?: Int.MIN_VALUE }
                    .take(maxEpisodesPerSeason)
            }
    }

    private fun parseFavoriteEpisodeRow(
        row: Element,
        series: FavoriteSeriesRef,
        posterUrl: String?,
        fetchedAt: Long,
        watchedEpisodeIds: Set<String>,
    ): ReleaseSummary? {
        val parsed = parseEpisodeRow(row, watchedEpisodeIds) ?: return null
        val releaseDateRu = parsed.releaseDateRu ?: return null

        return ReleaseSummary(
            id = parsed.detailsUrl,
            kind = ReleaseKind.SERIES,
            titleRu = series.titleRu,
            episodeTitleRu = parsed.episodeTitleRu,
            seasonNumber = parsed.seasonNumber,
            episodeNumber = parsed.episodeNumber,
            releaseDateRu = releaseDateRu,
            posterUrl = posterUrl.orEmpty(),
            detailsUrl = parsed.detailsUrl,
            pageNumber = 0,
            positionInPage = 0,
            fetchedAt = fetchedAt,
            isWatched = parsed.isWatched,
        )
    }

    private fun parseGuideEpisodeRow(
        row: Element,
        watchedEpisodeIds: Set<String>,
    ): SeriesGuideEpisode? {
        val parsed = parseEpisodeRow(row, watchedEpisodeIds) ?: return null

        return SeriesGuideEpisode(
            detailsUrl = parsed.detailsUrl,
            episodeId = parsed.episodeId,
            seasonNumber = parsed.seasonNumber ?: SPECIAL_EPISODES_SEASON_NUMBER,
            episodeNumber = parsed.episodeNumber,
            episodeTitleRu = parsed.episodeTitleRu,
            releaseDateRu = parsed.releaseDateRu.orEmpty(),
            isWatched = parsed.isWatched,
        )
    }

    /** Общий разбор строки таблицы серий: гид по сезонам и избранное читают одну и ту же вёрстку. */
    private fun parseEpisodeRow(row: Element, watchedEpisodeIds: Set<String>): ParsedEpisodeRow? {
        val betaCell = row.selectFirst("td.beta")
        val gammaCell = row.selectFirst("td.gamma")
        val deltaCell = row.selectFirst("td.delta")

        val detailsUrl = sequenceOf(
            betaCell?.attr("onclick"),
            gammaCell?.attr("onclick"),
            row.attr("onclick"),
        )
            .mapNotNull { onclick ->
                goToUrlRegex.find(onclick.orEmpty())?.groupValues?.getOrNull(1)
            }
            .map { resolveUrl(it, baseUrl()) }
            .firstOrNull()
            ?: return null

        val (seasonNumber, episodeNumber) = episodeNumbersFromUrl(detailsUrl) ?: return null

        val watchedButton = row.selectFirst(".haveseen-btn")
        val episodeId = watchedButton
            ?.attr("data-episode")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val isWatched = watchedButton?.classNames()?.contains("checked") == true ||
            (episodeId != null && episodeId in watchedEpisodeIds)

        return ParsedEpisodeRow(
            detailsUrl = detailsUrl,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            episodeTitleRu = gammaCell.extractEpisodeTitle(),
            releaseDateRu = deltaCell.releaseDateRu(),
            episodeId = episodeId,
            isWatched = isWatched,
        )
    }
}

private data class ParsedEpisodeRow(
    val detailsUrl: String,
    val seasonNumber: Int?,
    val episodeNumber: Int,
    val episodeTitleRu: String?,
    val releaseDateRu: String?,
    val episodeId: String?,
    val isWatched: Boolean,
)

private fun Element?.extractEpisodeTitle(): String? = this
    ?.selectFirst("div")
    ?.ownText()
    ?.normalizeText()
    ?.ifBlank { null }
    ?: this
        ?.ownText()
        .orEmpty()
        .normalizeText()
        .ifBlank { null }

private fun Element?.releaseDateRu(): String? {
    val explicitDate = this?.selectFirst(
        "span[data-released]",
    )?.attr("data-released")?.normalizeText()
    if (!explicitDate.isNullOrBlank()) return explicitDate

    val text = textOrEmpty()
    ruReleaseDateRegex.find(text)?.groupValues?.get(1)?.let { return it }

    val rawDate = ruReleaseLabelRegex.find(text)?.groupValues?.get(1).orEmpty()
    return "".takeIf { rawDate.isBlank() }
}
