package com.kraat.lostfilmnewtv.data.parser

import com.kraat.lostfilmnewtv.data.model.SeriesOverview
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.util.concurrent.ConcurrentHashMap

private val labeledHtmlBreakRegex = Regex("""<br\s*/?>""", setOf(RegexOption.IGNORE_CASE))
private val plotSectionRegex = Regex(
    """<(strong|b|h[1-6])\b[^>]*>\s*Сюжет\s*:?\s*</\1>(?=[ \t]*(?:\r?\n|<br\s*/?>|</p>|<p\b|$))|(?:^|\r?\n|<br\s*/?>)[ \t]*Сюжет[ \t]*:?[ \t]*(?=\r?\n|<br\s*/?>|$)""",
    RegexOption.IGNORE_CASE,
)
private val overviewParagraphBreakRegex = Regex(
    """<br\s*/?>(?:\s|&nbsp;|\u00a0)*<br\s*/?>|</p>\s*(?=<p\b)|\r?\n[ \t]*\r?\n""",
    RegexOption.IGNORE_CASE,
)

class LostFilmSeriesOverviewParser(private val baseUrl: () -> String = { BASE_URL }) {
    fun parse(
        html: String,
        seriesUrl: String,
    ): SeriesOverview {
        val document = Jsoup.parse(html, baseUrl())
        val leftBox = document.selectFirst(".details-pane .left-box")
        val rightBox = document.selectFirst(".details-pane .right-box")
        val (descriptionRu, plotRu) = document.descriptionAndPlot()

        return SeriesOverview(
            seriesUrl = resolveUrl(seriesUrl, baseUrl()),
            titleRu = document.selectFirst(".title-block .header .title-ru, h1.title-ru").textOrEmpty(),
            titleEn = document.selectFirst(".title-block .header .title-en, h2.title-en")
                ?.text()
                ?.normalizeOverviewText(),
            statusRu = document.selectFirst(".title-block .status")
                ?.text()
                ?.substringAfter("Статус:")
                ?.normalizeOverviewText(),
            posterUrl = document.lostFilmImagePath(".main_poster img", baseUrl()),
            premiereDateRu = leftBox.extractLabeledValue("Премьера:"),
            channelCountryRu = leftBox.extractLabeledValue("Канал, Страна:"),
            imdbRating = leftBox.extractLabeledValue("Рейтинг IMDb:"),
            genresRu = rightBox.extractLabeledValue("Жанр:"),
            typesRu = rightBox.extractLabeledValue("Тип:"),
            officialSiteUrl = rightBox
                ?.selectFirst("""a[href^=http], a[href^=https]""")
                ?.attr("href")
                ?.normalizeOverviewText(),
            descriptionRu = descriptionRu,
            plotRu = plotRu,
        )
    }
}

private fun Document.descriptionAndPlot(): Pair<String?, String?> {
    val rawHtml = sequenceOf(
        { selectFirst(".text-block.description [itemprop=description]")?.html() },
        { selectFirst(".text-block.description .body .body")?.html() },
        { selectFirst("meta[property=og:description]")?.attr("content") },
        { selectFirst("meta[name=description]")?.attr("content") },
    )
        .mapNotNull { it()?.takeIf(String::isNotBlank) }
        .firstOrNull()
        .orEmpty()

    if (rawHtml.isBlank()) {
        return null to null
    }

    val parts = plotSectionRegex.split(rawHtml, limit = 2)
    val description = parts.getOrNull(0)?.overviewParagraphsToText()
    val plot = parts.getOrNull(1)?.overviewParagraphsToText()

    return description to plot
}

private fun String.overviewParagraphsToText(): String? =
    split(overviewParagraphBreakRegex)
        .mapNotNull { it.htmlFragmentToText() }
        .joinToString("\n\n")
        .takeIf { it.isNotBlank() }

private fun Element?.extractLabeledValue(label: String): String? {
    val html = this?.html().orEmpty()
    if (html.isBlank()) {
        return null
    }

    val fragment = labeledValueRegex(label).find(html)?.groupValues?.getOrNull(1).orEmpty()
    return fragment.htmlFragmentToText()
}

private val labeledValueRegexCache = ConcurrentHashMap<String, Regex>()

/**
 * «Метка: значение» до ближайшего `<br>` — или до конца блока, если это последняя строка.
 * Раньше без завершающего `<br>` значение терялось. Регулярка строится один раз на метку.
 */
private fun labeledValueRegex(label: String): Regex =
    labeledValueRegexCache.getOrPut(label) {
        Regex(
            """${Regex.escape(label)}\s*(.*?)(?:${labeledHtmlBreakRegex.pattern}|\z)""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
    }

private fun String?.htmlFragmentToText(): String? {
    val fragment = this.orEmpty().trim()
    if (fragment.isBlank()) {
        return null
    }

    val normalizedHtml = fragment
        .replace("&nbsp;", " ")
        .replace(labeledHtmlBreakRegex, "\n")

    return Jsoup.parseBodyFragment(normalizedHtml)
        .text()
        .normalizeOverviewText()
        .takeIf { it.isNotBlank() }
}

private fun String.normalizeOverviewText(): String = normalizeText().replace(whitespaceRegex, " ")
