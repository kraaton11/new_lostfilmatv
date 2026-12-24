package com.kraat.lostfilmnewtv.ui.overview

import org.junit.Assert.assertEquals
import org.junit.Test

class MovieOverviewReadingTest {
    private fun readingBlocks(text: String) =
        movieOverviewReadingBlocks(text, descriptionHeading = "Описание", plotHeading = "Сюжет")

    @Test
    fun keepsLongSentenceTogether() {
        val sentence = "На орбите " + "очень ".repeat(40) + "тихо."
        assertEquals(listOf(sentence), readingBlocks(sentence).map { it.body })
    }

    @Test
    fun translatesHeadingsWhileReadingRussianContent() {
        val blocks = movieOverviewReadingBlocks("Фильм. Сюжет: Действие.", "Description", "Plot")

        assertEquals(listOf("Description", "Plot"), blocks.map { it.title })
    }

    @Test
    fun separatesPlotFromCachedMovieDescription() {
        val blocks =
            readingBlocks("Новая экранизация. Сюжет Действие стартует в 1987 году.")

        assertEquals(listOf("Описание", "Сюжет"), blocks.map { it.title })
        assertEquals("Действие стартует в 1987 году.", blocks.last().body)
    }

    @Test
    fun keepsOrdinaryMentionsOfPlotInDescription() {
        val description = "Новая экранизация. Сюжет фильма разворачивается в 1987 году."

        assertEquals(description, readingBlocks(description).single().body)
    }

    @Test
    fun supportsAHeadingAtTheStart() {
        val blocks = readingBlocks("Сюжет: Действие стартует в 1987 году.")

        assertEquals("Сюжет", blocks.single().title)
        assertEquals("Действие стартует в 1987 году.", blocks.single().body)
    }
}
