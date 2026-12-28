package com.kraat.lostfilmnewtv.data.parser

import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

const val BASE_URL = LostFilmBaseUrl.DEFAULT
private val seasonEpisodeRegex = Regex("""(\d+)\s*сезон\s*(\d+)\s*серия""", RegexOption.IGNORE_CASE)
private val specialEpisodeRegex = Regex("""спецэпизод\s+(\d+)""", RegexOption.IGNORE_CASE)
private val episodePathRegex = Regex(
    """/series/[^/]+/(?:season_(\d+)|additional)/episode_(\d+)/?""",
    RegexOption.IGNORE_CASE,
)
private val paginatorRegex = Regex("""/new/page_(\d+)""")
private val yearRegex = Regex("""\b(19|20)\d{2}\b""")

data class ReleaseWatchMarker(val detailsUrl: String, val episodeId: String, val serialId: String)

internal data class ParsedReleasePage(
    val items: List<ReleaseSummary>,
    val watchMarkers: List<ReleaseWatchMarker>,
    val hasNextPage: Boolean,
)

class LostFilmListParser(private val baseUrl: () -> String) {
    fun parse(html: String, pageNumber: Int, fetchedAt: Long = 0L): List<ReleaseSummary> =
        parseItems(
            Jsoup.parse(html, baseUrl()).selectFirst(".serials-list"),
            pageNumber,
            fetchedAt,
            null,
        )

    internal fun parsePage(
        html: String,
        pageNumber: Int,
        fetchedAt: Long,
        collectMarkers: Boolean,
    ): ParsedReleasePage {
        val document = Jsoup.parse(html, baseUrl())
        val lists = if (collectMarkers) document.select(".serials-list") else null
        val list = if (lists == null) document.selectFirst(".serials-list") else lists.firstOrNull()
        // Карточки берём из первого списка, а маркеры — из всех списков страницы.
        val markers = if (lists?.size == 1) mutableListOf<ReleaseWatchMarker>() else null
        val items = parseItems(list, pageNumber, fetchedAt, markers)
        val watchMarkers = if (collectMarkers) {
            markers ?: parseWatchMarkers(
                document,
            )
        } else {
            emptyList()
        }
        val hasNext = items.isNotEmpty() &&
            document.select("a[href*=/new/page_]")
                .asSequence()
                .mapNotNull {
                    paginatorRegex.find(it.attr("href"))?.groupValues?.get(1)?.toIntOrNull()
                }
                .maxOrNull()
                .let { it == null || pageNumber < it }
        return ParsedReleasePage(items, watchMarkers, hasNext)
    }

    private fun parseItems(
        container: Element?,
        pageNumber: Int,
        fetchedAt: Long,
        markers: MutableList<ReleaseWatchMarker>?,
    ): List<ReleaseSummary> {
        val rows = container?.let { list ->
            list.select(".row").takeIf { it.isNotEmpty() || list.children().isEmpty() }
        } ?: throw LostFilmMarkupException("Unrecognized release list")
        val items = rows.mapIndexedNotNull { index, row ->
            try {
                parseRow(
                    row = row,
                    markers = markers,
                    pageNumber = pageNumber,
                    positionInPage = index,
                    fetchedAt = fetchedAt,
                )
            } catch (e: RuntimeException) {
                logParserWarning("LostFilmListParser", "Skipping malformed row $index", e)
                null
            }
        }

        // Карточки на странице есть, а разобрать не удалось ни одной — это не «пустая страница»,
        // а изменившаяся вёрстка. Иначе репозиторий сохранит пустой список поверх кеша.
        if (rows.isNotEmpty() && items.isEmpty()) {
            throw LostFilmMarkupException(
                "Не удалось разобрать ни одной из ${rows.size} карточек: возможно, изменилась вёрстка LostFilm",
            )
        }
        return items
    }

    fun parseWatchMarkers(html: String): List<ReleaseWatchMarker> =
        parseWatchMarkers(Jsoup.parse(html, baseUrl()))

    private fun parseWatchMarkers(document: Document): List<ReleaseWatchMarker> =
        document.select(".serials-list .row").mapNotNull { row ->
            val link = row.selectFirst("a[href]:not(.comment-blue-box)")
            row.watchMarker(link.absoluteUrl("href", baseUrl()))
        }

    private fun Element.watchMarker(detailsUrl: String): ReleaseWatchMarker? {
        val button = selectFirst(".haveseen-btn, .isawthat-btn") ?: return null
        val episodeId = button.attr("data-episode").trim()
        val serialId = button.attr("data-code").substringBefore('-').trim()
        return if (detailsUrl.isNotBlank() && episodeId.isNotEmpty() && serialId.isNotEmpty()) {
            ReleaseWatchMarker(detailsUrl, episodeId, serialId)
        } else {
            null
        }
    }

    private fun parseRow(
        row: Element,
        markers: MutableList<ReleaseWatchMarker>?,
        pageNumber: Int,
        positionInPage: Int,
        fetchedAt: Long,
    ): ReleaseSummary? {
        val contentLink = row.selectFirst("a[href]:not(.comment-blue-box)")
            ?: return null
        val overlayLabel = contentLink.selectFirst(".overlay .left-part").textOrEmpty()
        val detailsUrl = contentLink.absoluteUrl("href", baseUrl())
        if (markers != null) row.watchMarker(detailsUrl)?.let(markers::add)
        val isMovie =
            overlayLabel.contains("Фильм", ignoreCase = true) || detailsUrl.contains("/movies/")
        val availabilityLabel = contentLink.selectFirst(".picture-box .small-block")
            .textOrEmpty()
            .takeIf { it.isNotBlank() }
        val detailsPaneValues = contentLink.select(".details-pane .alpha, .details-pane .beta")
            .map { it.text().normalizeText() }
            .ifEmpty {
                listOfNotNull(contentLink.selectFirst(".details-pane")?.text()?.normalizeText())
            }

        val posterUrl = contentLink.lostFilmImagePath(
            "img.thumb, .picture-box img",
            baseUrl(),
        ).orEmpty()
        val isWatched = row.selectFirst(".haveseen-btn.checked") != null
        val releaseDateRu = detailsPaneValues
            .firstOrNull { it.startsWith("Дата выхода Ru:", ignoreCase = true) }
            ?.substringAfter(':')
            ?.trim()
            .orEmpty()
        // Лента фильмов кладёт год строкой «Год выхода: 2026» прямо в
        // details-pane, а страница «Новые» — во вложенный .alpha/.beta с
        // подписью «Дата выхода Eng:». Читаем оба варианта.
        val originalReleaseYear = detailsPaneValues
            .firstOrNull { it.startsWith("Дата выхода Eng:", ignoreCase = true) }
            ?.extractYear()
            ?: detailsPaneValues
                .firstOrNull { it.startsWith("Год выхода:", ignoreCase = true) }
                ?.extractYear()

        val (seasonNumber, episodeNumber) = if (isMovie) {
            null to null
        } else {
            parseSeriesNumbers(
                overlayLabel = overlayLabel,
                detailsUrl = detailsUrl,
            )
        }

        val episodeTitleRu = detailsPaneValues
            .firstOrNull { value ->
                value.isNotBlank() && !value.startsWith("Дата выхода", ignoreCase = true)
            }
            ?.takeUnless { it.isBlank() }

        return ReleaseSummary(
            id = detailsUrl,
            kind = if (isMovie) ReleaseKind.MOVIE else ReleaseKind.SERIES,
            titleRu = contentLink.selectFirst(".name-ru").textOrEmpty(),
            episodeTitleRu = if (isMovie) null else episodeTitleRu,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            releaseDateRu = releaseDateRu,
            posterUrl = posterUrl,
            detailsUrl = detailsUrl,
            pageNumber = pageNumber,
            positionInPage = positionInPage,
            fetchedAt = fetchedAt,
            isWatched = isWatched,
            availabilityLabel = availabilityLabel,
            originalReleaseYear = originalReleaseYear,
        )
    }

    private fun parseSeriesNumbers(overlayLabel: String, detailsUrl: String): Pair<Int?, Int?> {
        seasonEpisodeRegex.find(overlayLabel)?.let { match ->
            val seasonNumber = match.groupValues[1].toIntOrNull()
            val episodeNumber = match.groupValues[2].toIntOrNull()
            if (seasonNumber != null && episodeNumber != null) return seasonNumber to episodeNumber
        }

        episodeNumbersFromUrl(detailsUrl)?.let { return it }
        val specialEpisodeNumber = specialEpisodeRegex.find(overlayLabel)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
        if (specialEpisodeNumber != null) {
            return null to specialEpisodeNumber
        }

        logParserWarning("LostFilmListParser", "Cannot parse season/episode from '$overlayLabel'")
        return null to null
    }
}

internal fun episodeNumbersFromUrl(detailsUrl: String): Pair<Int?, Int>? {
    val path = detailsUrl.toHttpUrlOrNull()?.encodedPath ?: return null
    val match = episodePathRegex.matchEntire(path) ?: return null
    val season = match.groups[1]?.let { it.value.toIntOrNull() ?: return null }
    val episode = match.groupValues[2].toIntOrNull() ?: return null
    return season to episode
}

fun String.extractYear(): Int? = yearRegex.find(this)
    ?.value
    ?.toIntOrNull()

fun Element?.absoluteUrl(attributeName: String, baseUrl: String): String {
    val value = this?.attr("abs:$attributeName").orEmpty()

    return resolveUrl(value.ifBlank { this?.attr(attributeName).orEmpty() }, baseUrl)
}

fun Element?.textOrEmpty(): String = this?.text()?.normalizeText().orEmpty()

fun String.normalizeText(): String = trim().replace('\u00A0', ' ')

internal fun resolveUrl(url: String, baseUrl: String): String = when {
    url.startsWith(
        "http://",
    ) ||
        url.startsWith("https://") -> url.onSelectedLostFilmMirror(baseUrl)
    url.startsWith("//") -> "https:$url".onSelectedLostFilmMirror(baseUrl)
    url.startsWith("/") -> "$baseUrl$url"
    url.isBlank() -> ""
    else -> "$baseUrl/$url"
}

private fun String.onSelectedLostFilmMirror(baseUrl: String): String {
    val link = toHttpUrlOrNull() ?: return this
    // A saved link may carry the host of a previously selected (possibly custom) mirror.
    // Decide by URL shape, not by a built-in host list: rewrite /series/ and /movies/
    // pages onto the mirror the user has selected now. Anything else is left untouched,
    // and the HTTP layer still rejects requests that do not target the selected mirror.
    if (!link.encodedPath.startsWith("/series/") &&
        !link.encodedPath.startsWith("/movies/")
    ) {
        return this
    }
    val selected = baseUrl.toHttpUrlOrNull() ?: return this
    return selected.newBuilder()
        .encodedPath(link.encodedPath)
        .encodedQuery(link.encodedQuery)
        .encodedFragment(link.encodedFragment)
        .build()
        .toString()
}
