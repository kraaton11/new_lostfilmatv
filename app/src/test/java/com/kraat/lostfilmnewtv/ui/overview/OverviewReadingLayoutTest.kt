package com.kraat.lostfilmnewtv.ui.overview

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.SeriesOverview
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru-w960dp-h540dp-land")
class OverviewReadingLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun movieRetryShowsEmptyMessageWithoutSeriesSubtitle() {
        val state = mutableStateOf(MovieOverviewUiState(errorMessage = "Ошибка загрузки"))
        compose.setContent {
            LostFilmTheme {
                MovieOverviewScreen(state.value) { state.value = MovieOverviewUiState() }
            }
        }
        compose.onNodeWithText("Ошибка загрузки").assertIsDisplayed()
        compose.onNodeWithText("Повторить загрузку").assertDoesNotExist()
        compose.onNodeWithText("Повторить").assertIsFocused().performClick()
        compose.onNodeWithText("Описание фильма пока недоступно").assertIsDisplayed()
    }

    @Test
    fun seriesRetryIncludesSubtitleAndShowsEmptyMessage() {
        val state = mutableStateOf(SeriesOverviewUiState(errorMessage = "Ошибка загрузки"))
        compose.setContent {
            LostFilmTheme {
                SeriesOverviewScreen(state.value) { state.value = SeriesOverviewUiState() }
            }
        }
        compose.onNodeWithText("Ошибка загрузки").assertIsDisplayed()
        compose.onNodeWithText("Повторить загрузку").assertIsDisplayed()
        compose.onNodeWithText("Повторить").assertIsFocused().performClick()
        compose.onNodeWithText("Обзор сериала пока недоступно").assertIsDisplayed()
    }

    @Test
    fun seriesFocusMovesBetweenParagraphsAndBackToTitle() {
        val overview = SeriesOverview(
            seriesUrl = "/series/example/",
            titleRu = "Северный перевал",
            titleEn = "Northern Pass",
            genresRu = "Детектив, драма",
            statusRu = "Идёт первый сезон. Следующая серия выйдет в декабре.",
            descriptionRu = "Вера возвращается в родной город. ".repeat(6),
            plotRu = "Первый снег отрезает город от внешнего мира.",
        )
        compose.setContent {
            LostFilmTheme { SeriesOverviewScreen(SeriesOverviewUiState(overview)) {} }
        }

        compose.onNodeWithTag("series-overview-hero").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        val description = compose.onNodeWithTag("series-overview-description")
        description.assertIsDisplayed().assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithTag("series-overview-plot").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        description.assertIsFocused().performKeyInput { pressKey(Key.DirectionUp) }
        compose.onNodeWithTag("series-overview-hero").assertIsFocused()
    }

    @Test
    fun longMovieDescriptionScrollsToPlotAndBack() {
        val movieDescription =
            "Анна возвращается на орбиту Земли. ".repeat(20) + "Сюжет: Станция пуста."
        showMovie(movieDescription)
        compose.onNodeWithTag("movie-overview-hero").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        val blocks = movieOverviewReadingBlocks(
            movieDescription,
            descriptionHeading = "Описание",
            plotHeading = "Сюжет",
        )
        for (block in blocks.dropLast(1)) {
            compose.onNodeWithTag(block.tag).assertIsFocused()
                .performKeyInput { pressKey(Key.DirectionDown) }
        }
        compose.onNodeWithTag("movie-overview-plot").assertIsFocused().assertIsDisplayed()
            .performKeyInput { pressKey(Key.DirectionUp) }
        compose.onNodeWithTag(blocks.dropLast(1).last().tag).assertIsFocused()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun oversizedSentenceScrollsBeforeFocusMovesToPlot() {
        showMovie("Очень ".repeat(320) + "длинная фраза. Сюжет: Финал.")
        compose.onNodeWithTag("movie-overview-hero").performKeyInput { pressKey(Key.DirectionDown) }
        val body = compose.onNodeWithTag("movie-overview-description").assertIsFocused()
        val top = body.getUnclippedBoundsInRoot().top
        body.performKeyInput { pressKey(Key.DirectionDown) }
        body.assertIsFocused()
        val scrolled = body.getUnclippedBoundsInRoot().top
        assertTrue(scrolled < top)
        body.performKeyInput { pressKey(Key.DirectionUp) }
        body.assertIsFocused()
        assertTrue(body.getUnclippedBoundsInRoot().top > scrolled)
    }

    @Test
    fun movieWithoutTextKeepsFocusOnHeader() {
        showMovie("")
        compose.onNodeWithTag("movie-overview-hero").assertIsFocused()
        compose.onNodeWithText("Описание фильма пока недоступно").assertIsDisplayed()
    }

    private fun showMovie(description: String) {
        val details = ReleaseDetails(
            detailsUrl = "/movies/example/",
            kind = ReleaseKind.MOVIE,
            titleRu = "Тихая орбита",
            seasonNumber = null,
            episodeNumber = null,
            releaseDateRu = "2025",
            posterUrl = "",
            fetchedAt = 0L,
            episodeOverviewRu = description,
        )
        compose.setContent {
            LostFilmTheme { MovieOverviewScreen(MovieOverviewUiState(details)) {} }
        }
    }
}
