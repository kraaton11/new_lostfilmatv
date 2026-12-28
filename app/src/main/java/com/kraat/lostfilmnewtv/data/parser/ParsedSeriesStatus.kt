package com.kraat.lostfilmnewtv.data.parser

private val statusPrefixRegex = Regex("""^Статус:\s*""", RegexOption.IGNORE_CASE)
private val nextEpisodeRegex =
    Regex("""\s*\.?\s*Следующая серия:\s*(.*)$""", RegexOption.IGNORE_CASE)

internal data class ParsedSeriesStatus(val status: String, val nextDate: String?)

internal fun parseSeriesStatusText(text: String?): ParsedSeriesStatus {
    val rawStatus = text?.replace(whitespaceRegex, " ")?.trim().orEmpty()
    val nextEpisode = nextEpisodeRegex.find(rawStatus)
    val status = rawStatus.substring(0, nextEpisode?.range?.first ?: rawStatus.length)
        .replaceFirst(statusPrefixRegex, "")
        .trim()
    val nextDate = nextEpisode?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
    return ParsedSeriesStatus(status, nextDate)
}
