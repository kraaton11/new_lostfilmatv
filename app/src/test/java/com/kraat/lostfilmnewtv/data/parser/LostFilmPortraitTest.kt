package com.kraat.lostfilmnewtv.data.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LostFilmPortraitTest {
    private val mirror = "https://www.lostfilm.download"

    @Test
    fun upgradesSeasonThumbnailsOnTheirMirror() {
        for (name in listOf("image_s10", "icon_s10", "t_shmoster_s10")) {
            assertEquals(
                "$mirror/Static/Images/362/Posters/shmoster_s10.jpg",
                lostFilmPortraitUrl("$mirror/Static/Images/362/Posters/$name.jpg", mirror),
            )
        }
    }

    @Test
    fun usesFirstSeasonPortraitForSeriesCoverWhenRequested() {
        val catalogCover = "/Static/Images/362/Posters/image.jpg"
        assertNull(lostFilmPortraitUrl(catalogCover, mirror))
        assertEquals(
            "$mirror/Static/Images/362/Posters/shmoster_s1.jpg",
            lostFilmPortraitUrl(catalogCover, mirror, preferSeriesPortrait = true),
        )
        assertNull(
            lostFilmPortraitUrl(
                "/Static/Images/1080/Posters/poster.jpg",
                mirror,
                preferSeriesPortrait = true,
            ),
        )
    }

    @Test
    fun usesEpisodeSeasonForUnnumberedSeriesIcon() {
        val icon = "/Static/Images/462/Posters/icon.jpg"
        assertEquals(
            "$mirror/Static/Images/462/Posters/shmoster_s3.jpg",
            lostFilmPortraitUrl(icon, mirror, episodeSeason = 3),
        )
        assertNull(lostFilmPortraitUrl(icon, mirror, episodeSeason = 0))
        assertNull(
            lostFilmPortraitUrl("/Static/Images/462/Posters/e_1_3.jpg", mirror, episodeSeason = 1),
        )
    }

    @Test
    fun ignoresFilmImagesAndUnrelatedHosts() {
        assertNull(lostFilmPortraitUrl("$mirror/Static/Images/1080/Posters/poster.jpg", mirror))
        assertEquals(
            "$mirror/Static/Images/362/Posters/shmoster_s10.jpg",
            lostFilmPortraitUrl(
                "https://example.com/Static/Images/362/Posters/image_s10.jpg",
                mirror,
                preferSeriesPortrait = true,
            ),
        )
        // Host no longer gates the path: a stored image from any previously selected
        // mirror is resolved onto the current one by path shape alone.
        assertEquals(
            "$mirror/Static/Images/362/Posters/shmoster_s10.jpg",
            lostFilmPortraitUrl(
                "https://example.com/Static/Images/362/Posters/image_s10.jpg",
                mirror,
            ),
        )
    }
}
