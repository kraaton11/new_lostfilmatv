package com.kraat.lostfilmnewtv.ui.details

import com.kraat.lostfilmnewtv.data.model.SeriesGuide
import com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistMetadataTest {
    private val guide =
        SeriesGuide("Сериал", "/Static/Images/42/Posters/icon.jpg", null, emptyList())
    private val episode = SeriesGuideEpisode("2/6", null, 2, 6, "Погоня", "", false)
    private val metadata = PlaylistMetadata(guide, episode)

    @Test
    fun matrixKeepsTheTitleBeforeTheEpisodeCodeWhileVimuKeepsTheCodeFirst() {
        assertEquals("[LF] Сериал · Погоня S02E06", metadata.matrixTitle)
        assertEquals("S02E06 · Сериал · Погоня", metadata.vimuTitle)
        assertEquals(
            "[LF] Сериал S02E06",
            PlaylistMetadata(guide, episode.copy(episodeTitleRu = null)).matrixTitle,
        )
    }

    @Test
    fun resolvesPortraitOnActiveMirrorAndFallsBackToGuideWhenMissing() {
        val base = "https://mirror.example"
        assertEquals(
            "$base/Static/Images/1099/Posters/shmoster_s1.jpg",
            metadata.poster("/Static/Images/1099/Posters/icon_s1.jpg", base),
        )
        assertEquals("$base/Static/Images/42/Posters/shmoster_s2.jpg", metadata.poster("", base))
        assertEquals(
            "",
            PlaylistMetadata(guide.copy(posterUrl = null), episode).poster("bad", base),
        )
    }
}
