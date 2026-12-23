package com.kraat.lostfilmnewtv.ui.details

import com.kraat.lostfilmnewtv.data.model.SeriesGuide
import com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode
import com.kraat.lostfilmnewtv.data.parser.lostFilmArtworkUrl
import com.kraat.lostfilmnewtv.data.parser.lostFilmPortraitUrl
import java.util.Locale

internal fun matrixPoster(raw: String, baseUrl: String, season: Int? = null): String? =
    lostFilmPortraitUrl(raw, baseUrl, episodeSeason = season) ?: lostFilmArtworkUrl(raw, baseUrl)

internal class PlaylistMetadata(guide: SeriesGuide, episode: SeriesGuideEpisode) {
    private val season = episode.seasonNumber
    private val guidePoster = guide.posterUrl
    private val number = "S%02dE%02d".format(Locale.ROOT, season, episode.episodeNumber)
    private val title = listOfNotNull(guide.seriesTitleRu, episode.episodeTitleRu)
        .filter { it.isNotBlank() }.joinToString(" · ")

    val vimuTitle = "$number · $title"

    // The MatriX web interface treats the episode number as the end of the title.
    val matrixTitle = "[LF] $title $number"

    fun poster(raw: String, baseUrl: String): String =
        listOfNotNull(raw, guidePoster).firstNotNullOfOrNull {
            matrixPoster(it, baseUrl, season)
        }.orEmpty()
}
