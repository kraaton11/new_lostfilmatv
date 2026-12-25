package com.kraat.lostfilmnewtv.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.Lifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode
import com.kraat.lostfilmnewtv.data.model.SeriesGuideSeason
import com.kraat.lostfilmnewtv.data.model.SeriesOverview
import com.kraat.lostfilmnewtv.ui.details.DetailsScreen
import com.kraat.lostfilmnewtv.ui.details.DetailsTorrentRowUiModel
import com.kraat.lostfilmnewtv.ui.details.DetailsUiState
import com.kraat.lostfilmnewtv.ui.guide.SeriesGuideScreen
import com.kraat.lostfilmnewtv.ui.guide.SeriesGuideUiState
import com.kraat.lostfilmnewtv.ui.overview.MovieOverviewScreen
import com.kraat.lostfilmnewtv.ui.overview.MovieOverviewUiState
import com.kraat.lostfilmnewtv.ui.overview.SeriesOverviewScreen
import com.kraat.lostfilmnewtv.ui.overview.SeriesOverviewUiState
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
class RemoteReadingTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val release = ReleaseDetails(
        detailsUrl = "/series/Test/season_1/episode_1/",
        kind = ReleaseKind.SERIES,
        titleRu = "Перевал",
        seasonNumber = 1,
        episodeNumber = 1,
        releaseDateRu = "14.03.2026",
        posterUrl = "",
        fetchedAt = 0L,
        playEpisodeId = "1",
        favoriteTargetId = 1,
        episodeOverviewRu = "Описание",
    )
    private val version = mutableStateOf(0)
    private val episodes = mutableStateOf((1..18).toList())
    private val season = mutableStateOf(0)
    private var opened = ""
    private val watch = "torrent-torrserve-first"
    private val mark = "details-watched-action"
    private val favorite = "details-favorite-action"
    private val guide = "details-series-guide-action"

    private fun focused(tag: String) = rule.onNodeWithTag(tag).assertIsDisplayed().assertIsFocused()

    private fun press(tag: String, key: Key) {
        focused(tag).performKeyInput { pressKey(key) }
    }

    private fun back() {
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    @Composable
    private fun Card(
        movie: Boolean = false,
        onPlay: () -> Unit = { version.value++ },
        navigate: (String) -> Unit = {},
    ) {
        DetailsScreen(
            state = DetailsUiState(
                details = if (movie) release.copy(kind = ReleaseKind.MOVIE) else release,
                isWatched = false,
                isWatchedActionEnabled = true,
                isFavoriteActionEnabled = true,
                watchedFocusRequestVersion = version.value,
            ),
            isAuthenticated = true,
            availableTorrentRowsCount = 1,
            playbackRow = DetailsTorrentRowUiModel("first", "1080p", "test"),
            torrServeMessage = null,
            activeTorrServeRowId = null,
            isTorrServeBusy = false,
            onRetry = {},
            onOpenTorrServe = { _, _ -> onPlay() },
            onSeriesGuideClick = { navigate("guide") },
            onSeriesOverviewClick = { navigate("overview") },
            onMovieOverviewClick = { navigate("overview") },
            onFavoriteClick = { opened = "favorite" },
        )
    }

    @Composable
    private fun Overview(movie: Boolean) {
        if (movie) {
            MovieOverviewScreen(MovieOverviewUiState(release.copy(kind = ReleaseKind.MOVIE))) {}
        } else {
            val data = SeriesOverview("/series/Test/", "Перевал", descriptionRu = "Описание")
            SeriesOverviewScreen(SeriesOverviewUiState(data)) {}
        }
    }

    private fun group(number: Int, numbers: List<Int>) = SeriesGuideSeason(
        number,
        numbers.map {
            SeriesGuideEpisode("/$number/$it", null, number, it, "Серия $it", "14.03.2026", false)
        },
    )

    @Composable
    private fun Guide(onOpen: () -> Unit) {
        SeriesGuideScreen(
            state = SeriesGuideUiState(
                title = "Перевал",
                seasons = listOf(
                    group(1, episodes.value),
                    group(0, listOf(1)),
                    group(2, emptyList()),
                ),
                selectedSeasonIndex = season.value,
            ),
            onRetry = {},
            onSeasonSelected = { season.value = it },
            onEpisodeClick = {
                opened = it
                onOpen()
            },
        )
    }

    private fun graph(start: String, movie: Boolean = false) {
        rule.setContent {
            LostFilmTheme {
                val nav = rememberNavController()
                NavHost(nav, startDestination = start) {
                    composable("card") { Card(movie) { nav.navigate(it) } }
                    composable("guide") { Guide { nav.navigate("card") } }
                    composable("overview") { Overview(movie) }
                }
            }
        }
    }

    @Test
    fun guideAfterPlayback() {
        graph("card")
        press(watch, Key.DirectionCenter)
        press(mark, Key.DirectionLeft)
        press(favorite, Key.DirectionLeft)
        press(guide, Key.DirectionCenter)
        focused("series-guide-row-/1/1")
        back()
        rule.mainClock.advanceTimeBy(1_100)
        press(guide, Key.DirectionRight)
        focused(favorite)
    }

    @Test
    fun movieOverviewAfterPlayback() = checkOverview(true)

    @Test
    fun seriesOverviewAfterPlayback() = checkOverview(false)

    private fun checkOverview(movie: Boolean) {
        graph("card", movie)
        val action = if (movie) {
            "details-movie-description-action"
        } else {
            "details-series-overview-action"
        }
        val prefix = if (movie) "movie" else "series"
        press(watch, Key.DirectionCenter)
        press(mark, Key.DirectionLeft)
        press(favorite, Key.DirectionLeft)
        if (!movie) press(guide, Key.DirectionLeft)
        press(action, Key.DirectionCenter)
        press("$prefix-overview-hero", Key.DirectionDown)
        focused("$prefix-overview-description")
        back()
        rule.mainClock.advanceTimeBy(1_100)
        press(action, Key.DirectionLeft)
        focused(watch)
    }

    @Test
    fun consumedPlaybackReturnDoesNotReplayOnRestore() {
        val restoration = StateRestorationTester(rule)
        restoration.setContent { LostFilmTheme { Card() } }
        press(watch, Key.DirectionCenter)
        press(mark, Key.DirectionLeft)
        focused(favorite)
        restoration.emulateSavedInstanceStateRestore()
        rule.mainClock.advanceTimeBy(1_100)
        press(favorite, Key.DirectionCenter)
        rule.runOnIdle { assertEquals("favorite", opened) }
        rule.runOnIdle { version.value++ }
        focused(mark)
    }

    @Test
    fun readingPositionSurvivesRestore() {
        val restoration = StateRestorationTester(rule)
        restoration.setContent { LostFilmTheme { Overview(false) } }
        press("series-overview-hero", Key.DirectionDown)
        focused("series-overview-description")
        restoration.emulateSavedInstanceStateRestore()
        press("series-overview-description", Key.DirectionUp)
        focused("series-overview-hero")
    }

    @Test
    fun episodeSurvivesReordering() = returnToGuide((18 downTo 1).toList(), 15)

    @Test
    fun shorterSeasonFallsBackToLastEpisode() = returnToGuide((1..5).toList(), 5)

    private fun returnToGuide(updated: List<Int>, expected: Int) {
        graph("guide")
        for (index in 1..14) press("series-guide-row-/1/$index", Key.DirectionDown)
        press("series-guide-row-/1/15", Key.DirectionCenter)
        focused(watch)
        rule.runOnIdle {
            assertEquals("/1/15", opened)
            episodes.value = updated
        }
        back()
        press("series-guide-row-/1/$expected", Key.DirectionCenter)
        rule.runOnIdle { assertEquals("/1/$expected", opened) }
    }

    @Test
    fun specialsAndEmptySeasonKeepPreviousRow() {
        graph("guide")
        for (index in 1..14) press("series-guide-row-/1/$index", Key.DirectionDown)
        press("series-guide-row-/1/15", Key.DirectionLeft)
        press("series-guide-season-1", Key.DirectionDown)
        press("series-guide-season-0", Key.DirectionRight)
        press("series-guide-row-/0/1", Key.DirectionLeft)
        press("series-guide-season-0", Key.DirectionDown)
        press("series-guide-season-2", Key.DirectionRight)
        press("series-guide-season-2", Key.DirectionUp)
        press("series-guide-season-0", Key.DirectionUp)
        press("series-guide-season-1", Key.DirectionCenter)
        focused("series-guide-row-/1/15")
    }

    @Test
    fun delayedPlaybackReturnMovesFocusOnceAfterResume() {
        var launches = 0
        rule.setContent { LostFilmTheme { Card(onPlay = { launches++ }) } }
        press(watch, Key.DirectionCenter)
        rule.runOnIdle { assertEquals(1, launches) }
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.runOnIdle { version.value++ }
        press(mark, Key.DirectionLeft)
        focused(favorite)
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        focused(favorite)
    }
}
