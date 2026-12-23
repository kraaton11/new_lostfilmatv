package com.kraat.lostfilmnewtv.playback

import com.kraat.lostfilmnewtv.data.model.SeriesGuide
import com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode
import com.kraat.lostfilmnewtv.data.model.SeriesGuideSeason
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    fun completionRequiresEndCodeOrPositionWithinTolerance() {
        assertTrue(vimuCompleted(1, 0, 0))
        assertTrue(vimuCompleted(2, 13500, 14000))
        assertFalse(vimuCompleted(2, 13499, 14000))
        assertFalse(vimuCompleted(2, 0, 14000))
        assertFalse(vimuCompleted(0, 100, 100))
        assertFalse(vimuCompleted(4, 100, 100))
    }
}
