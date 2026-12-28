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

internal class ParsedFavoriteSeasons(
    val serialId: String?,
    val items: List<ReleaseSummary>,
    val episodeIdsByUrl: Map<String, String>?,
    private val displayedIds: Map<String, String?>,
) {
    fun withWatchedIds(ids: Set<String>, removed: Set<String> = emptySet()): List<ReleaseSummary> {
        if (ids.isEmpty() && removed.isEmpty()) return items
        return items.map { item ->
            val id = displayedIds[item.detailsUrl]
            when {
                item.isWatched && id in removed -> item.copy(isWatched = false)
                !item.isWatched && id in ids -> item.copy(isWatched = true)
                else -> item
            }
        }
    }
}

class LostFilmSeasonEpisodesParser(private val baseUrl: () -> String) {
    fun parseSerialId(html: String): String? =
        seasonSerialIdRegex.find(html)?.groupValues?.getOrNull(1)

    fun parseWatchedEpisodeIdsFromPage(html: String): Set<String> =
        parseWatchMarksFromPage(html).filterValues { it }.keys

    internal fun parseWatchMarksFromPage(html: String): Map<String, Boolean> =
        parseWatchMarksFromPage(Jsoup.parse(html, baseUrl()))

    internal fun parseGuideRoot(html: String): Pair<String?, Set<String>> {
        val document = Jsoup.parse(html, baseUrl())
        val poster = document.lostFilmImagePath(".main_poster img", baseUrl())
        return poster to parseWatchMarksFromPage(document).filterValues { it }.keys
    }

    private fun parseWatchMarksFromPage(document: Element): Map<String, Boolean> = buildMap {
        for (button in document.select(".haveseen-btn, .isawthat-btn")) {
            val id = button.attr("data-episode").trim()
            if (id.isEmpty()) continue
            val watched = button.hasClass("checked") ||
                isWatchedLabel(button.attr("title")) ||
                isWatchedLabel(button.text())
            put(id, watched)
        }
    }

    private fun isWatchedLabel(value: String): Boolean =
        value.contains("серия просмотрена", ignoreCase = true) ||
            value.contains("фильм просмотрен", ignoreCase = true)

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
    ): List<SeriesGuideSeason> = document.select(".serie-block table.movie-parts-list tr")
        .mapNotNull { row -> parseEpisodeRow(row, watchedEpisodeIds)?.toGuideEpisode() }
        .groupBy { it.seasonNumber }
        .map { (seasonNumber, episodes) -> SeriesGuideSeason(seasonNumber, episodes) }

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

        return parseFavoriteSeasons(html, series, fetchedAt, maxEpisodesPerSeason, maxSeasons)
            .withWatchedIds(watchedEpisodeIds)
    }

    internal fun parseFavoriteSeasons(
        html: String,
        series: FavoriteSeriesRef,
        fetchedAt: Long,
        maxEpisodesPerSeason: Int,
        maxSeasons: Int,
    ): ParsedFavoriteSeasons {
        val document = Jsoup.parse(html, baseUrl())
        val tables = document.select("table.movie-parts-list, table.movie-details-block")
        val requiredRows = tables.select("tr:has(.haveseen-btn), tr:has(td.beta + td.gamma)").toSet()
        var complete = tables.isNotEmpty()
        val episodeIds = mutableMapOf<String, String>()
        val displayedIds = mutableMapOf<String, String?>()
        val seriesPoster = document.lostFilmImagePath(".main_poster img", baseUrl())
            ?: lostFilmArtworkPath(series.posterUrl, baseUrl())
        val seasonPosters = document.select(".serie-block").associateWith { season ->
            season.lostFilmImagePath(".movie-cover-box img.cover", baseUrl())
        }
        val episodes = document.select("tr").mapNotNull { row ->
            // У анонса бывает прошедшая дата. Он не должен вытеснять вышедший сезон.
            if (row.hasClass("not-available")) return@mapNotNull null
            val parsed = parseEpisodeRow(row, emptySet())
            if (row in requiredRows) {
                if (parsed == null) complete = false
                parsed?.episodeId?.let { episodeIds[parsed.detailsUrl] = it }
            }
            // Для проверки нужны все строки, для показа — первая с подходящей датой.
            if (parsed?.releaseDateRu == null || parsed.detailsUrl in displayedIds) {
                return@mapNotNull null
            }
            displayedIds[parsed.detailsUrl] = parsed.episodeId
            parsed.toSummary(
                series,
                seasonPosters[row.closest(".serie-block")] ?: seriesPoster,
                fetchedAt,
            )
        }
        return ParsedFavoriteSeasons(
            parseSerialId(html),
            limitEpisodes(episodes, maxEpisodesPerSeason, maxSeasons),
            episodeIds.takeIf { complete },
            displayedIds,
        )
    }

    private fun limitEpisodes(
        episodes: List<ReleaseSummary>,
        maxEpisodesPerSeason: Int,
        maxSeasons: Int,
    ): List<ReleaseSummary> {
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

    private fun ParsedEpisodeRow.toSummary(
        series: FavoriteSeriesRef,
        posterUrl: String?,
        fetchedAt: Long,
    ): ReleaseSummary {
        return ReleaseSummary(
            id = detailsUrl,
            kind = ReleaseKind.SERIES,
            titleRu = series.titleRu,
            episodeTitleRu = episodeTitleRu,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            releaseDateRu = requireNotNull(releaseDateRu),
            posterUrl = posterUrl.orEmpty(),
            detailsUrl = detailsUrl,
            pageNumber = 0,
            positionInPage = 0,
            fetchedAt = fetchedAt,
            isWatched = isWatched,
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

private fun ParsedEpisodeRow.toGuideEpisode() = SeriesGuideEpisode(
    detailsUrl = detailsUrl,
    episodeId = episodeId,
    seasonNumber = seasonNumber ?: SPECIAL_EPISODES_SEASON_NUMBER,
    episodeNumber = episodeNumber,
    episodeTitleRu = episodeTitleRu,
    releaseDateRu = releaseDateRu.orEmpty(),
    isWatched = isWatched,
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
