package com.kraat.lostfilmnewtv.data.parser

import com.kraat.lostfilmnewtv.data.model.SPECIAL_EPISODES_SEASON_NUMBER
import com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode
import com.kraat.lostfilmnewtv.data.model.SeriesGuideSeason
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

private val goToUrlRegex = Regex("""goTo\('([^']+)'""")
private val ruReleaseDateRegex = Regex("""Ru:\s*(\d{2}\.\d{2}\.\d{4})""")
private val ruReleaseLabelRegex = Regex("""Ru:\s*(.*?)(?:\s*Eng:|$)""", RegexOption.IGNORE_CASE)
private val seasonSerialIdRegex = Regex("""\bserial_id\s*=\s*['"](\d+)['"]""")

class LostFilmSeasonEpisodesParser {
    fun parseSerialId(html: String): String? {
        return seasonSerialIdRegex.find(html)?.groupValues?.getOrNull(1)
    }

    fun parseWatchedEpisodeIdsFromPage(html: String): Set<String> {
        val document = Jsoup.parse(html, BASE_URL)

        return document.select(".haveseen-btn, .isawthat-btn")
            .mapNotNull { watchedElement ->
                val isWatched = watchedElement.hasClass("checked") ||
                    watchedElement.attr("title").contains("серия просмотрена", ignoreCase = true) ||
                    watchedElement.attr("title").contains("фильм просмотрен", ignoreCase = true) ||
                    watchedElement.text().contains("серия просмотрена", ignoreCase = true) ||
                    watchedElement.text().contains("фильм просмотрен", ignoreCase = true)

                watchedElement.attr("data-episode")
                    .trim()
                    .takeIf { isWatched && it.isNotEmpty() }
            }
            .toSet()
    }

    fun parseWatchedEpisodeIds(response: String): Set<String> {
        return runCatching {
            val jsonElement = Json.parseToJsonElement(response)
            val watchedIds = when (jsonElement) {
                is JsonArray -> jsonElement
                else -> jsonElement.jsonObject["data"]?.jsonArray
            }

            watchedIds
                ?.mapNotNull { element ->
                    element.jsonPrimitive.content
                        .trim()
                        .takeIf { it.isNotEmpty() }
                }
                ?.toSet()
                .orEmpty()
        }.getOrDefault(emptySet())
    }

    fun parseGuide(
        html: String,
        watchedEpisodeIds: Set<String> = emptySet(),
    ): List<SeriesGuideSeason> {
        val document = Jsoup.parse(html, BASE_URL)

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
        val document = Jsoup.parse(html, BASE_URL)

        val seriesPoster = document.lostFilmImagePath(".main_poster img")
            ?: lostFilmArtworkPath(series.posterUrl)
        val seasonPosters = document.select(".serie-block").associateWith { season ->
            season.lostFilmImagePath(".movie-cover-box img.cover")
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

        if (maxEpisodesPerSeason <= 0 || maxSeasons <= 0) {
            return emptyList()
        }

        if (maxEpisodesPerSeason == Int.MAX_VALUE && maxSeasons == Int.MAX_VALUE) {
            return episodes
        }

        val episodesBySeason = episodes.groupBy { it.seasonNumber }
        val regularSeasons = episodesBySeason.keys.filterNotNull().sortedDescending().take(maxSeasons)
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
        val betaCell = row.selectFirst("td.beta")
        val gammaCell = row.selectFirst("td.gamma")
        val deltaCell = row.selectFirst("td.delta")

        val detailsUrl = sequenceOf(
            betaCell?.attr("onclick"),
            gammaCell?.attr("onclick"),
            row.attr("onclick"),
        )
            .mapNotNull { onclick -> goToUrlRegex.find(onclick.orEmpty())?.groupValues?.getOrNull(1) }
            .map(::resolveUrl)
            .firstOrNull()
            ?: return null

        val (seasonNumber, episodeNumber) = episodeNumbersFromUrl(detailsUrl) ?: return null
        val releaseDateRu = deltaCell.releaseDateRu() ?: return null

        val episodeTitleRu = gammaCell.extractEpisodeTitle()
        val watchedButton = row.selectFirst(".haveseen-btn")
        val isWatched = watchedButton?.classNames()?.contains("checked") == true ||
            watchedButton?.attr("data-episode").orEmpty() in watchedEpisodeIds

        return ReleaseSummary(
            id = detailsUrl,
            kind = ReleaseKind.SERIES,
            titleRu = series.titleRu,
            episodeTitleRu = episodeTitleRu,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            releaseDateRu = releaseDateRu,
            posterUrl = posterUrl.orEmpty(),
            detailsUrl = detailsUrl,
            pageNumber = 0,
            positionInPage = 0,
            fetchedAt = fetchedAt,
            isWatched = isWatched,
        )
    }

    private fun parseGuideEpisodeRow(
        row: Element,
        watchedEpisodeIds: Set<String>,
    ): SeriesGuideEpisode? {
        val betaCell = row.selectFirst("td.beta")
        val gammaCell = row.selectFirst("td.gamma")
        val deltaCell = row.selectFirst("td.delta")

        val detailsUrl = sequenceOf(
            betaCell?.attr("onclick"),
            gammaCell?.attr("onclick"),
            row.attr("onclick"),
        )
            .mapNotNull { onclick -> goToUrlRegex.find(onclick.orEmpty())?.groupValues?.getOrNull(1) }
            .map(::resolveUrl)
            .firstOrNull()
            ?: return null

        val (seasonNumber, episodeNumber) = episodeNumbersFromUrl(detailsUrl) ?: return null
        val releaseDateRu = deltaCell.releaseDateRu() ?: return null

        val episodeTitleRu = gammaCell.extractEpisodeTitle()

        val watchedButton = row.selectFirst(".haveseen-btn")
        val episodeId = watchedButton
            ?.attr("data-episode")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val isWatched = watchedButton?.classNames()?.contains("checked") == true ||
            episodeId in watchedEpisodeIds

        return SeriesGuideEpisode(
            detailsUrl = detailsUrl,
            episodeId = episodeId,
            seasonNumber = seasonNumber ?: SPECIAL_EPISODES_SEASON_NUMBER,
            episodeNumber = episodeNumber,
            episodeTitleRu = episodeTitleRu,
            releaseDateRu = releaseDateRu,
            isWatched = isWatched,
        )
    }
}

private fun Element?.extractEpisodeTitle(): String? {
    return this
        ?.selectFirst("div")
        ?.ownText()
        ?.normalizeText()
        ?.ifBlank { null }
        ?: this
            ?.ownText()
            .orEmpty()
            .normalizeText()
            .ifBlank { null }
}

private fun Element?.releaseDateRu(): String? {
    val explicitDate = this?.selectFirst("span[data-released]")?.attr("data-released")?.normalizeText()
    if (!explicitDate.isNullOrBlank()) return explicitDate

    val text = textOrEmpty()
    val date = ruReleaseDateRegex.find(text)?.groupValues?.get(1)
    if (date != null) return date

    val rawDate = ruReleaseLabelRegex.find(text)?.groupValues?.get(1).orEmpty()
    return "".takeIf { rawDate.isBlank() }
}
