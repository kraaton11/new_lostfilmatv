package com.kraat.lostfilmnewtv.ui.schedule

import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.SeriesOverview

data class SchedulePreview(
    val artwork: String?,
    val originalTitle: String?,
    val facts: String,
    val genres: String?,
)

internal fun SeriesOverview.toSchedulePreview() = SchedulePreview(
    artwork = backdropUrl ?: posterUrl,
    originalTitle = titleEn,
    facts = previewFacts(
        imdbRating,
        premiereDateRu?.let { Regex("""\b\d{4}\b""").find(it)?.value },
        channelCountryRu?.substringAfterLast('(', "")?.substringBefore(')'),
    ),
    genres = genresRu,
)

internal fun ReleaseDetails.toSchedulePreview() = SchedulePreview(
    artwork = backdropUrl ?: posterUrl,
    originalTitle = null,
    facts = previewFacts(movieMetadata?.imdbRating, originalReleaseYear?.toString()),
    genres = movieMetadata?.genres?.joinToString(),
)

private fun previewFacts(rating: String?, year: String?, country: String? = null) =
    listOfNotNull(
        rating?.takeIf { (it.replace(',', '.').toDoubleOrNull() ?: 0.0) > 0.0 }?.let { "IMDb $it" },
        year,
        country,
    )
        .filter { it.isNotBlank() }
        .joinToString("  •  ")
