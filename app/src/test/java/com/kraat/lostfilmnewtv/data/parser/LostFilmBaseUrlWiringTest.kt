package com.kraat.lostfilmnewtv.data.parser

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Test

class LostFilmBaseUrlWiringTest {
    @Test
    fun baseUrl_defaultsToLostFilm() {
        assertEquals("https://www.lostfilm.today", LostFilmBaseUrl().get())
    }

    @Test
    fun resolveUrl_usesConfiguredHost() {
        val mirror = LostFilmBaseUrl()
        mirror.set("https://mirror.example.com/")

        assertEquals("https://mirror.example.com", mirror.get())
        assertEquals("https://mirror.example.com/new/", resolveUrl("/new/", mirror.get()))
        assertEquals("https://mirror.example.com/series/x/", resolveUrl("/series/x/", mirror.get()))
        assertEquals("https://www.lostfilm.today", LostFilmBaseUrl().get())
    }

    @Test
    fun cachedTitleLinksFollowSelectedMirror() {
        val mirror = LostFilmBaseUrl()
        mirror.set("https://www.lostfilm.download")
        val baseUrl = mirror.get()

        assertEquals(
            "https://www.lostfilm.download/series/x/?section=1#episode",
            resolveUrl("https://www.lostfilm.today/series/x/?section=1#episode", baseUrl),
        )
        val link = Jsoup.parse("<a href='//lostfilm.tv/movies/x/'>x</a>", baseUrl).selectFirst("a")
        assertEquals("https://www.lostfilm.download/movies/x/", link.absoluteUrl("href", baseUrl))
        assertEquals(
            "https://www.lostfilm.today/V/?id=1",
            resolveUrl("https://www.lostfilm.today/V/?id=1", baseUrl),
        )
        assertEquals(
            "https://external.example/movies/x/",
            resolveUrl("https://external.example/movies/x/", baseUrl),
        )
    }
}
