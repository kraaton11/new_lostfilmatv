package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
class RemoteFavoritesAuditTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun selectingEpisodesWhileInEpisodesKeepsView() = selectView(false, false)

    @Test
    fun selectingSeriesWhileInEpisodesChangesView() = selectView(false, true)

    @Test
    fun selectingSeriesWhileInSeriesKeepsView() = selectView(true, true)

    @Test
    fun selectingEpisodesWhileInSeriesChangesView() = selectView(true, false)

    @OptIn(ExperimentalTestApi::class)
    private fun selectView(initialSeries: Boolean, selectSeries: Boolean) {
        val items = List(1) { index ->
            val url = "https://example.test/series/a/season_1/episode_${index + 1}/"
            ReleaseSummary(
                id = url,
                kind = ReleaseKind.SERIES,
                titleRu = "Сериал $index",
                episodeTitleRu = "Эпизод",
                seasonNumber = 1,
                episodeNumber = index + 1,
                releaseDateRu = "14.03.2026",
                posterUrl = "",
                detailsUrl = url,
                pageNumber = 1,
                positionInPage = index,
                fetchedAt = 0L,
            )
        }
        val url = items.first().detailsUrl
        val state = HomeUiState(
            items = items,
            favoriteItems = items,
            rails = buildHomeRails(items, items, isFavoritesRailVisible = true),
            selectedMode = HomeFeedMode.Favorites,
            availableModes = listOf(HomeFeedMode.AllNew, HomeFeedMode.Favorites),
            allNewModeState = HomeModeContentState.Content(items),
            favoritesModeState = HomeModeContentState.Content(items),
            selectedItem = items.first(),
            selectedItemKey = url,
            isFavoritesRailVisible = true,
        ).copy(showFavoriteSeries = initialSeries)
        val requests = mutableListOf<Boolean>()
        rule.setContent {
            LostFilmTheme {
                HomeScreen(state, HomeActions(onFavoriteSeriesSelected = { requests.add(it) }))
            }
        }
        val poster = rule.onNodeWithTag(posterTag(HOME_RAIL_FAVORITES, url))
        poster.assertIsDisplayed().assertIsFocused()
            .performKeyInput { keyDown(Key.DirectionCenter) }
        rule.mainClock.advanceTimeBy(700)
        poster.performKeyInput { keyUp(Key.DirectionCenter) }
        val options = if (initialSeries) catalogSortOptions.size else favoriteFilterOptions.size + 1
        for (index in 1..options) {
            rule.onNodeWithTag("home-card-menu-item:$index").assertIsDisplayed().assertIsFocused()
                .performKeyInput { pressKey(Key.DirectionDown) }
        }
        val series = if (initialSeries) "По сериалам ✓" else "По сериалам"
        val episodes = if (initialSeries) "По эпизодам" else "По эпизодам ✓"
        val first = rule.onNodeWithText(series).assertIsDisplayed().assertIsFocused()
        if (!selectSeries) {
            first.performKeyInput { pressKey(Key.DirectionDown) }
        }
        rule.onNodeWithText(if (selectSeries) series else episodes).assertIsDisplayed()
            .assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        val expected = if (initialSeries == selectSeries) emptyList() else listOf(selectSeries)
        rule.runOnIdle { assertEquals(expected, requests) }
        if (initialSeries == selectSeries) poster.assertIsDisplayed().assertIsFocused()
    }
}
