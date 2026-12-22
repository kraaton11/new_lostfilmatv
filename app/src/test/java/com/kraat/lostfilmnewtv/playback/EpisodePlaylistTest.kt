package com.kraat.lostfilmnewtv.playback

import com.kraat.lostfilmnewtv.data.model.SeriesGuide
import com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode
import com.kraat.lostfilmnewtv.data.model.SeriesGuideSeason
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpisodePlaylistTest {
    private val today = LocalDate.of(2026, 12, 21)

    private fun item(season: Int, number: Int, date: String = "21.12.2026") =
        SeriesGuideEpisode("$season/$number", null, season, number, null, date, number == 4)

    private val guide = SeriesGuide(
        "Show",
        null,
        null,
        listOf(
            SeriesGuideSeason(2, listOf(item(2, 2, "22.12.2026"), item(2, 1), item(2, 3, ""))),
            SeriesGuideSeason(0, listOf(item(0, 1), item(0, 2))),
            SeriesGuideSeason(1, listOf(item(1, 4), item(1, 3), item(1, 2), item(1, 4))),
        ),
    )

    @Test
    fun startsAtSelectionKeepsWatchedSortsAndCrossesSeasons() {
        assertEquals(
            listOf("1/3", "1/4", "2/1"),
            guide.playlistFrom(1, 3, today).map { it.detailsUrl },
        )
    }

    @Test
    fun specialsStaySeparateAndLastOrMissingItemDoesNotMakePlaylist() {
        assertEquals(listOf("0/1", "0/2"), guide.playlistFrom(0, 1, today).map { it.detailsUrl })
        assertEquals(1, guide.playlistFrom(2, 1, today).size)
        assertEquals(0, guide.playlistFrom(1, 10, today).size)
    }

    @Test
    fun onlyMarksPreviousPlayingEpisodeOnceOnForwardChange() {
        val progress = PlaylistProgress(3)
        assertNull(progress.started(0))
        assertNull(progress.started(0))
        assertNull(progress.started(-1))
        assertEquals(0, progress.started(1))
        assertNull(progress.started(0))
        assertNull(progress.started(1))
        assertEquals(1, progress.started(3))
        assertNull(progress.finished(0, 3, 100, 100))
        assertNull(progress.finished(4, 3, 100, 100))
        assertNull(progress.finished(2, 3, 0, 14000))
        assertNull(progress.finished(2, 2, 14007, 14000))
        assertEquals(3, progress.finished(2, 3, 14007, 14000))
        assertNull(progress.finished(1, 3, 0, 0))
    }

    @Test
    fun completionWithoutPlayingIsIgnored() {
        val progress = PlaylistProgress(1)
        assertNull(progress.finished(1, 1, 0, 0))
        progress.started(1)
        assertEquals(1, progress.finished(1, 1, 0, 0))
    }
}
