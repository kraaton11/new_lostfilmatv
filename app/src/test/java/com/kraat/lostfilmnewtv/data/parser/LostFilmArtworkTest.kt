package com.kraat.lostfilmnewtv.data.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LostFilmArtworkTest {
    private val posterPath = "/Static/Images/362/Posters/shmoster_s10.jpg"

    @Test
    fun normalizesAbsoluteArtworkFromKnownMirrorsToPaths() {
        assertEquals(
            posterPath,
            lostFilmArtworkPath("https://www.lostfilm.tv$posterPath", BASE_URL),
        )
        assertEquals(
            posterPath,
            lostFilmArtworkPath("//static.lostfilm.today$posterPath", BASE_URL),
        )
        assertEquals(
            posterPath,
            lostFilmArtworkPath("https://www.lostfilm.download$posterPath", BASE_URL),
        )
    }

    @Test
    fun normalizesAbsoluteArtworkFromCustomMirrorToPaths() {
        assertEquals(
            posterPath,
            lostFilmArtworkPath("https://www.lostfilm.uno$posterPath", BASE_URL),
        )
        assertEquals(
            "https://www.lostfilm.tv$posterPath",
            lostFilmArtworkUrl("https://www.lostfilm.uno$posterPath", "https://www.lostfilm.tv"),
        )
    }

    @Test
    fun resolvesCachedArtworkAgainstEachSelectedMirror() {
        assertEquals(
            "https://www.lostfilm.download$posterPath",
            lostFilmArtworkUrl(posterPath, "https://www.lostfilm.download"),
        )
        assertEquals(
            "https://my-mirror.example.org$posterPath",
            lostFilmArtworkUrl(
                "https://www.my-mirror.example.org$posterPath",
                "https://my-mirror.example.org",
            ),
        )
    }

    @Test
    fun rejectsLegacyAndUnrelatedImageUrls() {
        assertNull(lostFilmArtworkUrl("https://image.tmdb.org/t/p/w500/poster.jpg", BASE_URL))
        assertNull(
            lostFilmArtworkUrl(
                "https://proxy.example.org/api/tmdb/image/t/p/w500/poster.jpg",
                BASE_URL,
            ),
        )
        assertEquals(
            "$BASE_URL$posterPath",
            lostFilmArtworkUrl("https://lostfilm.today.other.example$posterPath", BASE_URL),
        )
        assertNull(lostFilmArtworkUrl("/Static/Images/../../api/tmdb/poster.jpg", BASE_URL))
    }
}
