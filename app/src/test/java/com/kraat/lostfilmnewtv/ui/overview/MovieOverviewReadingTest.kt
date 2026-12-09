package com.kraat.lostfilmnewtv.ui.overview

import org.junit.Assert.assertEquals
import org.junit.Test

class MovieOverviewReadingTest {
    @Test
    fun separatesPlotFromCachedMovieDescription() {
        val blocks =
            movieOverviewReadingBlocks("Новая экранизация. Сюжет Действие стартует в 1987 году.")

        assertEquals(listOf("Описание", "Сюжет"), blocks.map { it.title })
        assertEquals("Действие стартует в 1987 году.", blocks.last().body)
    }

    @Test
    fun keepsOrdinaryMentionsOfPlotInDescription() {
        val description = "Новая экранизация. Сюжет фильма разворачивается в 1987 году."

        assertEquals(description, movieOverviewReadingBlocks(description).single().body)
    }

    @Test
    fun supportsAHeadingAtTheStart() {
        val blocks = movieOverviewReadingBlocks("Сюжет: Действие стартует в 1987 году.")

        assertEquals("Сюжет", blocks.single().title)
        assertEquals("Действие стартует в 1987 году.", blocks.single().body)
    }
}
