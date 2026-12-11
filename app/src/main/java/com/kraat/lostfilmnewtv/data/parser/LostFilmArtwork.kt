package com.kraat.lostfilmnewtv.data.parser

import com.kraat.lostfilmnewtv.data.mirror.isKnownLostFilmMirror
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.nodes.Element

/** Keeps the image address independent of the currently selected mirror. */
fun lostFilmArtworkPath(raw: String?, baseUrl: String): String? {
    val source = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val base = baseUrl.toHttpUrlOrNull() ?: return null
    val image = base.resolve(source) ?: return null
    val sameHost = image.host.removePrefix("www.") == base.host.removePrefix("www.")
    if (!sameHost && !image.host.isKnownLostFilmMirror()) return null
    if (!image.encodedPath.startsWith("/Static/Images/", ignoreCase = true)) return null

    return image.encodedQuery?.let { "${image.encodedPath}?$it" } ?: image.encodedPath
}

/** Resolves a stored image path on the selected LostFilm server. */
fun lostFilmArtworkUrl(raw: String?, baseUrl: String): String? {
    val path = lostFilmArtworkPath(raw, baseUrl) ?: return null
    return baseUrl.toHttpUrlOrNull()?.resolve(path)?.toString()
}

internal fun Element.lostFilmImagePath(selector: String, baseUrl: String): String? =
    select(selector).firstNotNullOfOrNull { lostFilmArtworkPath(it.attr("src"), baseUrl) }

internal fun hasLegacyArtwork(poster: String, backdrop: String?, baseUrl: String): Boolean =
    (poster.isNotBlank() && lostFilmArtworkPath(poster, baseUrl) == null) ||
        (!backdrop.isNullOrBlank() && lostFilmArtworkPath(backdrop, baseUrl) == null)

private val lostFilmSeasonThumbnail =
    Regex(
        """(/Static/Images/\d+/Posters/)(?:image|icon|t_shmoster)(_s\d+\.jpg)""",
        RegexOption.IGNORE_CASE,
    )

private val lostFilmSeriesThumbnail =
    Regex("""(/Static/Images/\d+/Posters/)(?:image|icon)\.jpg""", RegexOption.IGNORE_CASE)

private val lostFilmSeriesIcon =
    Regex("""(/Static/Images/\d+/Posters/)icon\.jpg""", RegexOption.IGNORE_CASE)

/** Resolves a portrait for a published season or, by request, a series catalog cover. */
internal fun lostFilmPortraitUrl(
    raw: String,
    baseUrl: String,
    preferSeriesPortrait: Boolean = false,
    episodeSeason: Int? = null,
): String? {
    val path = lostFilmArtworkPath(raw, baseUrl)?.substringBefore('?') ?: return null
    lostFilmSeasonThumbnail.matchEntire(path)?.let { match ->
        val (directory, seasonFileSuffix) = match.destructured
        return lostFilmArtworkUrl("${directory}shmoster$seasonFileSuffix", baseUrl)
    }
    if (episodeSeason != null && episodeSeason > 0) {
        lostFilmSeriesIcon.matchEntire(path)?.let { match ->
            return lostFilmArtworkUrl(
                "${match.groupValues[1]}shmoster_s$episodeSeason.jpg",
                baseUrl,
            )
        }
    }
    if (!preferSeriesPortrait) return null
    val series = lostFilmSeriesThumbnail.matchEntire(path) ?: return null
    return lostFilmArtworkUrl("${series.groupValues[1]}shmoster_s1.jpg", baseUrl)
}
