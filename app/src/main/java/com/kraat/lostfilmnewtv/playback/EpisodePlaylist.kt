package com.kraat.lostfilmnewtv.playback

import com.kraat.lostfilmnewtv.data.model.SPECIAL_EPISODES_SEASON_NUMBER
import com.kraat.lostfilmnewtv.data.model.SeriesGuide
import com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle

private val releaseDate = DateTimeFormatter.ofPattern("dd.MM.uuuu")
    .withResolverStyle(ResolverStyle.STRICT)

internal fun SeriesGuide.playlistFrom(
    season: Int,
    episode: Int,
    today: LocalDate = LocalDate.now(),
): List<SeriesGuideEpisode> {
    val specials = season == SPECIAL_EPISODES_SEASON_NUMBER
    val sorted = seasons.flatMap { it.episodes }
        .filter { (it.seasonNumber == SPECIAL_EPISODES_SEASON_NUMBER) == specials }
        .sortedWith(compareBy({ it.seasonNumber }, { it.episodeNumber }))
        .distinctBy { it.seasonNumber to it.episodeNumber }
    val start = sorted.indexOfFirst { it.seasonNumber == season && it.episodeNumber == episode }
    if (start < 0) return emptyList()
    // The selected item already has a playable torrent, even if its guide date is missing.
    return sorted.drop(start).filterIndexed { index, item ->
        index == 0 ||
            try {
                LocalDate.parse(item.releaseDateRu.trim(), releaseDate) <= today
            } catch (_: DateTimeParseException) {
                false
            }
    }
}

private const val EOF_TOLERANCE_MS = 500

// ViMu 12.50 can report 2 at EOF. A failure or early stop must not count as completion.
internal fun vimuCompleted(code: Int, position: Int, duration: Int): Boolean = code == 1 ||
    (code == 2 && duration > 0 && position > 0 && position >= duration - EOF_TOLERANCE_MS)

internal class PlaylistProgress(private val lastIndex: Int) {
    private var playing: Int? = null
    private val marked = mutableSetOf<Int>()

    fun started(index: Int): Int? {
        if (index !in 0..lastIndex) return null
        val previous = playing
        playing = index
        return previous?.takeIf { index > it && marked.add(it) }
    }

    fun finished(code: Int, index: Int, position: Int, duration: Int): Int? {
        val completed = vimuCompleted(code, position, duration)
        return index.takeIf { completed && it == lastIndex && playing == it && marked.add(it) }
    }
}
