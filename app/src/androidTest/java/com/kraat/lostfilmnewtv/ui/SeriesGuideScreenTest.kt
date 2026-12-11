package com.kraat.lostfilmnewtv.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.kraat.lostfilmnewtv.data.parser.BASE_URL
import com.kraat.lostfilmnewtv.data.parser.LostFilmSeasonEpisodesParser
import com.kraat.lostfilmnewtv.ui.guide.SeriesGuideScreen
import com.kraat.lostfilmnewtv.ui.guide.SeriesGuideUiState
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SeriesGuideScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun displaysUndatedSpecialEpisodeAndOpensItsDetails() {
        val path = "/series/Test/additional/episode_3/"
        val seasons = LostFilmSeasonEpisodesParser { BASE_URL }.parseGuide(
            """
            <div class="serie-block"><table class="movie-parts-list">
                <tr><td class="beta" onclick="goTo('$path')"></td>
                    <td class="gamma">Бонусная серия</td><td class="delta"></td></tr>
            </table></div>
            """.trimIndent(),
        )
        val detailsUrl = seasons.single().episodes.single().detailsUrl
        var openedUrl: String? = null
        composeRule.setContent {
            LostFilmTheme {
                SeriesGuideScreen(
                    state = SeriesGuideUiState(title = "Тест", seasons = seasons),
                    onRetry = {},
                    onSeasonSelected = {},
                    onEpisodeClick = { openedUrl = it },
                )
            }
        }

        composeRule.onNodeWithText("Спецэпизоды").assertIsDisplayed()
        composeRule.onNodeWithText("Спецэпизод 3").assertIsDisplayed()
        composeRule.onNodeWithTag("series-guide-row-$detailsUrl").performClick()
        composeRule.runOnIdle { assertEquals(detailsUrl, openedUrl) }
    }
}
