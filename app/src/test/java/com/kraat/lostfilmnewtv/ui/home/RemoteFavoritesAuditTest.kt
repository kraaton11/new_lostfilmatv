package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.runtime.mutableStateOf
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

    private fun favoriteItems() = List(1) { index ->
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

    @OptIn(ExperimentalTestApi::class)
    private fun selectView(initialSeries: Boolean, selectSeries: Boolean) {
        val items = favoriteItems()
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
        val series = mutableStateOf(initialSeries)
        rule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state.copy(showFavoriteSeries = series.value),
                    HomeActions(onFavoriteSeriesSelected = {
                        requests.add(it)
                        series.value = it
                    }),
                )
            }
        }
        val poster = rule.onNodeWithTag(posterTag(HOME_RAIL_FAVORITES, url))
        poster.assertIsDisplayed().assertIsFocused()
            .performKeyInput { keyDown(Key.DirectionCenter) }
        rule.mainClock.advanceTimeBy(700)
        poster.performKeyInput { keyUp(Key.DirectionCenter) }
        rule.onNodeWithTag("home-card-menu-item:1").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        selectPanelView(initialSeries, selectSeries)
        poster.assertIsDisplayed().assertIsFocused()
        poster.performKeyInput { pressKey(Key(android.view.KeyEvent.KEYCODE_CHANNEL_UP)) }
        poster.assertIsFocused().performKeyInput {
            pressKey(Key(android.view.KeyEvent.KEYCODE_CHANNEL_DOWN))
        }
        val expected = if (initialSeries == selectSeries) emptyList() else listOf(selectSeries)
        rule.runOnIdle { assertEquals(expected + listOf(!selectSeries, selectSeries), requests) }
    }

    @OptIn(ExperimentalTestApi::class)
    private fun selectPanelView(initialSeries: Boolean, selectSeries: Boolean) {
        fun view(value: Boolean) = rule.onNodeWithText(if (value) "По сериалам" else "По эпизодам")
        val initial = view(initialSeries).assertIsFocused()
        if (initialSeries != selectSeries) {
            initial.performKeyInput {
                pressKey(if (selectSeries) Key.DirectionDown else Key.DirectionUp)
            }
        }
        view(selectSeries).assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        view(selectSeries).performKeyInput { pressKey(Key.Back) }
        rule.onNodeWithTag("filter-section-Favorites").assertIsFocused().performKeyInput {
            pressKey(Key.Back)
        }
    }
}
