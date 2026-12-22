package com.kraat.lostfilmnewtv.ui.details

import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode
import com.kraat.lostfilmnewtv.platform.torrserve.StreamProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistLoadingTest {
    private val episode = SeriesGuideEpisode("1/4", null, 1, 4, null, "", false)

    @Test
    fun showsMeasuredBufferAndRetainsStatsUntilOpening() {
        val initial = EpisodeLoading(episode)
        assertEquals(R.string.playlist_torrent, initial.stage)
        val connecting = initial.copy(connecting = true)
        assertEquals(R.string.playlist_connecting, connecting.stage)
        val search = connecting.progress(StreamProgress.Buffer(0)).progress(StreamProgress.Stats(0))
        assertEquals(R.string.playback_searching, search.stage)
        val stats = StreamProgress.Stats(12, bytesPerSecond = 8808038)
        val loading = search.progress(stats).progress(StreamProgress.Buffer(60))
        assertEquals(60, loading.percent)
        assertEquals(stats, loading.stats)
        assertEquals(R.string.playback_buffering, loading.stage)
        val tail = loading.progress(StreamProgress.WaitingForTail)
        assertEquals(R.string.playback_tail, tail.stage)
        assertEquals(R.string.playback_opening, tail.progress(StreamProgress.Buffer(100)).stage)
    }

    @Test
    fun oldRequestsCannotHideOrUpdateTheNextEpisode() {
        val loading = PlaylistLoading()
        val next = episode.copy(seasonNumber = 2, episodeNumber = 1)
        loading.begin(episode)
        loading.begin(next)
        loading.change(episode) { it.copy(percent = 90) }
        loading.change(episode) { null }
        assertEquals(EpisodeLoading(next), loading.state.value)
        loading.change(next) { null }
        loading.change(next) { it.copy(percent = 100) }
        assertNull(loading.state.value)
    }
}
