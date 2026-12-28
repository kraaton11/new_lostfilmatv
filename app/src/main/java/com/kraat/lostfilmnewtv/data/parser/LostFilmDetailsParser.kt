package com.kraat.lostfilmnewtv.data.parser

import com.kraat.lostfilmnewtv.data.model.FavoriteMetadata
import com.kraat.lostfilmnewtv.data.model.FavoriteTargetKind
import com.kraat.lostfilmnewtv.data.model.MovieMetadata
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.TorrentLink
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

private val playEpisodeRegex = Regex("""PlayEpisode\('?(\d+)'?\)""")
private val torrentRedirectRegex = Regex("""/V/\?[^"'\s<]+""")
private val followSerialRegex =
    Regex("""FollowSerial\((\d+),\s*(true|false)\)""", RegexOption.IGNORE_CASE)
private val userDataOpenRegex = Regex("""UserData\s*=\s*\{""")
private val userDataSessionRegex = Regex("""["']session["']\s*:\s*["']([^"']+)["']""")
private val userDataSessionAssignmentRegex = Regex("""UserData\.session\s*=\s*["']([^"']+)["']""")

private val durationRegex = Regex("""Длительность:\s*(\d+)\s*мин""", RegexOption.IGNORE_CASE)
private val imdbRegex = Regex("""Рейтинг IMDb:\s*(\d+(?:[.,]\d+)?)""", RegexOption.IGNORE_CASE)
private val qualityInTitleRegex = Regex("""\b(\d{3,4}p)\b""", RegexOption.IGNORE_CASE)

internal const val LOSTFILM_OVERVIEW_SOURCE = "LOSTFILM"

class LostFilmDetailsParser(private val baseUrl: () -> String) {
    fun parseSeries(html: String, detailsUrl: String, fetchedAt: Long = 0L): ReleaseDetails =
        parseSeries(Jsoup.parse(html, baseUrl()), detailsUrl, fetchedAt)

    /** Вариант для вызова, когда документ уже разобран: не парсим тяжёлую страницу повторно. */
    fun parseSeries(document: Document, detailsUrl: String, fetchedAt: Long = 0L): ReleaseDetails {
        val favoriteMetadata = parseFavoriteMetadata(document)
        val absoluteDetailsUrl = resolveUrl(detailsUrl, baseUrl())
        val (seasonNumber, episodeNumber) = checkNotNull(
            episodeNumbersFromUrl(absoluteDetailsUrl),
        ) {
            "Cannot parse season/episode from '$detailsUrl'"
        }

        return ReleaseDetails(
            detailsUrl = absoluteDetailsUrl,
            kind = ReleaseKind.SERIES,
            titleRu = document.selectFirst(".breadcrumbs-pane a[href^=/series/]").textOrEmpty(),
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            releaseDateRu = document.releaseDateRu(),
            posterUrl = document.lostFilmImagePath(".seria-header img.thumb", baseUrl()).orEmpty(),
            fetchedAt = fetchedAt,
            backdropUrl = document.lostFilmImagePath(".main_poster img", baseUrl()),
            episodeOverviewRu = document.releaseDescriptionRu(),
            episodeOverviewSource = LOSTFILM_OVERVIEW_SOURCE,
            playEpisodeId = document.playEpisodeId(),
            favoriteTargetId = favoriteMetadata?.targetId,
            favoriteTargetKind = favoriteMetadata?.targetKind,
            isFavorite = favoriteMetadata?.isFavorite,
            originalReleaseYear = document.selectFirst(".details-pane .left-box")
                .textOrEmpty()
                .originalReleaseYear(),
        )
    }

    fun parseMovie(html: String, detailsUrl: String, fetchedAt: Long = 0L): ReleaseDetails =
        parseMovie(Jsoup.parse(html, baseUrl()), detailsUrl, fetchedAt)

    fun parseMovie(document: Document, detailsUrl: String, fetchedAt: Long = 0L): ReleaseDetails {
        val favoriteMetadata = parseFavoriteMetadata(document)

        val facts = document.selectFirst(".details-pane .left-box")?.text().orEmpty()
        val movieMetadata = MovieMetadata(
            genres = document.select(".details-pane [itemprop=genre] a").eachText(),
            durationMinutes = durationRegex.find(facts)?.groupValues?.get(1)?.toIntOrNull(),
            imdbRating = imdbRegex.find(facts)?.groupValues?.get(1),
        )
        return ReleaseDetails(
            detailsUrl = resolveUrl(detailsUrl, baseUrl()),
            kind = ReleaseKind.MOVIE,
            titleRu = document.selectFirst("h1.title-ru").textOrEmpty(),
            seasonNumber = null,
            episodeNumber = null,
            releaseDateRu = document.releaseDateRu(),
            posterUrl = document.lostFilmImagePath(".main_poster img", baseUrl()).orEmpty(),
            fetchedAt = fetchedAt,
            playEpisodeId = document.playEpisodeId(),
            favoriteTargetId = favoriteMetadata?.targetId,
            favoriteTargetKind = favoriteMetadata?.targetKind,
            isFavorite = favoriteMetadata?.isFavorite,
            originalReleaseYear = facts.normalizeText().originalReleaseYear(),
            episodeOverviewRu = document.releaseDescriptionRu(),
            movieMetadata = movieMetadata,
        )
    }

    fun parseSeriesStatus(html: String): String? = parseSeriesStatus(Jsoup.parse(html, baseUrl()))

    internal fun parseMetadata(
        html: String,
        includeFavorite: Boolean,
    ): Pair<String?, FavoriteMetadata?> {
        val document = Jsoup.parse(html, baseUrl())
        val favorite = if (includeFavorite) parseFavoriteMetadata(document) else null
        return parseSeriesStatus(document) to favorite
    }

    private fun parseSeriesStatus(document: Document): String? {
        val statusText = document
            .selectFirst(".title-block .status")
            ?.text()
            ?.normalizeText()
            .orEmpty()

        if (statusText.isBlank()) {
            return null
        }

        return statusText
            .substringAfter("Статус:", statusText)
            .normalizeText()
            .takeIf { it.isNotBlank() }
    }

    fun parseTorrentRedirect(html: String): String? {
        val match = torrentRedirectRegex.find(html) ?: return null
        // Если ссылка взята из атрибута, амперсанды приходят как «&amp;» — приводим к обычным.
        return resolveUrl(match.value.replace("&amp;", "&"), baseUrl())
    }

    fun parseTorrentLinks(html: String): List<TorrentLink> {
        val document = Jsoup.parse(html, baseUrl())
        val linksFromOptionsPage = document
            .select(".inner-box--item")
            .mapNotNull { item ->
                val mainLink = item.selectFirst(".inner-box--link.main a")
                val href = mainLink
                    ?.absUrl("href")
                    .orEmpty()
                if (href.isBlank()) {
                    return@mapNotNull null
                }

                TorrentLink(
                    label = item.selectFirst(".inner-box--label")
                        ?.text()
                        .orEmpty()
                        .normalizeTorrentLabel(
                            fallbackText = mainLink?.text().orEmpty(),
                        ),
                    url = href,
                )
            }
            .distinctBy { it.url }

        if (linksFromOptionsPage.isNotEmpty()) {
            return linksFromOptionsPage
        }

        val linksFromAnchors = document
            .select("a[href*=/V/?]")
            .mapNotNull { element ->
                val href = element.absUrl("href").ifBlank {
                    resolveUrl(element.attr("href"), baseUrl())
                }
                if (href.isBlank()) {
                    return@mapNotNull null
                }

                TorrentLink(
                    label = element.text().normalizeTorrentLabel(),
                    url = href,
                )
            }
            .distinctBy { it.url }

        if (linksFromAnchors.isNotEmpty()) {
            return linksFromAnchors
        }

        return parseTorrentRedirect(html)?.let { url ->
            listOf(TorrentLink(label = null, url = url))
        }.orEmpty()
    }

    fun parsePlayEpisodeId(html: String): String? = Jsoup.parse(html, baseUrl()).playEpisodeId()

    fun parseAjaxSessionToken(html: String): String? {
        userDataSessionAssignmentRegex.find(html)?.groupValues?.getOrNull(1)?.let { return it }
        // Раньше блок обрывался на первой «}», и токен терялся при вложенных объектах до ключа session.
        val openBrace = userDataOpenRegex.find(html)?.range?.last ?: return null
        val userDataBlock = html.balancedBraceBlock(openBrace) ?: return null
        return userDataSessionRegex.find(userDataBlock)?.groupValues?.getOrNull(1)
    }

    fun parseWatchedState(html: String): Boolean? = parseWatchedState(Jsoup.parse(html, baseUrl()))

    internal fun parseWatchedState(document: Document): Boolean? {
        val buttons = document.select(".isawthat-btn, .haveseen-btn")
        val episodeId = document.playEpisodeId()
        val matchingButtons = buttons.filter { it.attr("data-episode").trim() == episodeId }
        val titleButtons = buttons.filter { it.closest(".title-block") != null }
        val watchedElement = matchingButtons.filter { it in titleButtons }.singleOrNull()
            ?: matchingButtons.singleOrNull()
            ?: titleButtons.singleOrNull()?.takeIf {
                episodeId == null ||
                    it.attr("data-episode").isBlank()
            }
            ?: buttons.singleOrNull()?.takeIf {
                episodeId == null && it.closest("tr, .row") == null
            }
            ?: return null

        if (watchedElement.hasClass("checked")) return true

        val cues = listOf(watchedElement.attr("title"), watchedElement.text())
            .map { it.normalizeText().lowercase() }
        return when {
            cues.any {
                "не просмотрен" in it || "непросмотрен" in it || "not watched" in it
            } -> false
            cues.any {
                ("просмотрен" in it || "watched" in it) &&
                    "пометить" !in it &&
                    "отметить" !in it
            } -> true
            cues.any { "просмотрен" in it && ("пометить" in it || "отметить" in it) } -> false
            else -> null
        }
    }

    fun parseFavoriteMetadata(html: String): FavoriteMetadata? =
        parseFavoriteMetadata(Jsoup.parse(html, baseUrl()))

    fun parseFavoriteMetadata(document: Document): FavoriteMetadata? {
        val favoriteElement = document.selectFirst("[onClick*=FollowSerial]")
            ?: return null
        val onClick = favoriteElement.attr("onClick")
        val match = followSerialRegex.find(onClick) ?: return null
        val targetId = match.groupValues[1].toIntOrNull() ?: return null
        val isMovie = match.groupValues[2].equals("true", ignoreCase = true)
        val classNames = favoriteElement.classNames()
        val isIdScopedFavoriteElement = favoriteElement.id().startsWith("fav_")
        val normalizedCueText = buildString {
            append(favoriteElement.attr("title"))
            append(' ')
            append(favoriteElement.text())
        }.lowercase()
        val cues = linkedSetOf<Boolean>()

        if (isIdScopedFavoriteElement) {
            if (classNames.contains("active")) {
                cues += true
            }
        } else {
            when {
                classNames.contains("favorites-btn") && !classNames.contains("favorites-btn2") ->
                    cues +=
                        true
                classNames.contains("favorites-btn2") -> cues += false
            }
        }
        if (
            normalizedCueText.contains("в избранном") ||
            normalizedCueText.contains("убрать из избранного") ||
            normalizedCueText.contains("remove from favorites")
        ) {
            cues += true
        }
        if (
            normalizedCueText.contains("добавить") ||
            normalizedCueText.contains("add to favorites")
        ) {
            cues += false
        }

        val isFavorite = if (cues.size == 1) cues.single() else null

        return FavoriteMetadata(
            targetId = targetId,
            targetKind = if (isMovie) FavoriteTargetKind.MOVIE else FavoriteTargetKind.SERIES,
            isFavorite = isFavorite,
        )
    }
}

private fun Document.releaseDateRu(): String = selectFirst(".details-pane span[data-released]")
    ?.attr("data-released")
    ?.normalizeText()
    .orEmpty()

private fun String.originalReleaseYear(): Int? = this
    .substringAfterIgnoreCase("Дата выхода eng:")
    .extractYear()

private fun Document.releaseDescriptionRu(): String? = select(".text-block.description .body .body")
    .map { it.text().normalizeText().replace(whitespaceRegex, " ") }
    .maxByOrNull { it.length }
    ?.takeIf { it.isNotBlank() }

private fun String.substringAfterIgnoreCase(delimiter: String): String {
    val index = indexOf(delimiter, ignoreCase = true)
    return if (index >= 0) substring(index + delimiter.length) else ""
}

private fun Document.playEpisodeId(): String? {
    val onClick = selectFirst(".external-btn[onClick]")?.attr("onClick").orEmpty()
    return playEpisodeRegex.find(onClick)?.groupValues?.getOrNull(1)
}

private fun String.normalizeTorrentLabel(fallbackText: String = ""): String? {
    val normalized = normalizeText()
    return when {
        normalized.isBlank() -> null
        normalized.equals("эту ссылку", ignoreCase = true) -> null
        normalized.equals("this link", ignoreCase = true) -> null
        normalized.equals("скачать", ignoreCase = true) -> null
        normalized.equals("download", ignoreCase = true) -> null
        normalized == "1080" -> "1080p"
        normalized == "MP4" -> fallbackText.extractQualityFromTitle() ?: "720p"
        else -> normalized
    }
}

private fun String.extractQualityFromTitle(): String? {
    val normalized = normalizeText()
    return qualityInTitleRegex
        .find(normalized)
        ?.groupValues
        ?.getOrNull(1)
        ?.lowercase()
        ?.replaceFirstChar { it.uppercase() }
}

/**
 * Возвращает фрагмент от `{` с индексом [openIndex] до парной `}`, учитывая вложенность и
 * строки в кавычках. Нужен для JS-объектов вида `UserData = {...}`, где обычная регулярка
 * останавливается на первой закрывающей скобке.
 */
private fun String.balancedBraceBlock(openIndex: Int, maxLength: Int = 8_000): String? {
    var depth = 0
    var quote: Char? = null
    var escaped = false
    val end = minOf(length, openIndex + maxLength)

    for (index in openIndex until end) {
        val char = this[index]
        if (quote != null) {
            when {
                escaped -> escaped = false
                char == '\\' -> escaped = true
                char == quote -> quote = null
            }
            continue
        }
        when (char) {
            '"', '\'' -> quote = char
            '{' -> depth++
            '}' -> {
                depth--
                if (depth == 0) return substring(openIndex, index + 1)
            }
        }
    }
    return null
}
