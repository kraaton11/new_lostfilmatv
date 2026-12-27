package com.kraat.lostfilmnewtv.ui.home

import com.kraat.lostfilmnewtv.playback.ViewingList
import com.kraat.lostfilmnewtv.playback.ViewingPosition
import org.junit.Assert.assertEquals
import org.junit.Test

class ContinueWatchingTest {
    @Test
    fun groupingKeepsSaveOrderAcrossSeasonsWithSharedGrouping() {
        val a = ViewingPosition("/series/A/season_1/episode_3/", "A", "", 1, 3, 60000, 0, true)
        val b = a.copy(detailsUrl = "/series/B/season_1/episode_2/", episode = 2)
        val older = a.copy(detailsUrl = "/series/A/season_1/episode_8/", episode = 8)
        val last = a.copy(detailsUrl = "/series/A/season_2/episode_12/", season = 2, episode = 12)
        val movie = ViewingPosition("/movies/M/", "M", "", null, null, 60000, 0, false)
        val list = ViewingList(listOf(a, movie, older, b, last))
        assertEquals(listOf(a, movie, b), list.visibleEntries(ContinueFilter.All, false))
        assertEquals(list.entries, list.visibleEntries(ContinueFilter.All, true))
        assertEquals(listOf(movie), list.visibleEntries(ContinueFilter.Movies, true))
        assertEquals(listOf(a, b), list.visibleEntries(ContinueFilter.Series, false))
        val expanded = list.visibleEntries(ContinueFilter.Series, true)
        assertEquals(listOf(a, older, b, last), expanded)
        assertEquals(4, continueWatchingData(expanded).items.distinctBy { it.id }.size)
    }
}
