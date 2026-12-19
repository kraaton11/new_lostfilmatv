package com.kraat.lostfilmnewtv.ui

import android.util.Log
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.printToString
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.ui.home.HomeActions
import com.kraat.lostfilmnewtv.ui.home.HomeModeContentState
import com.kraat.lostfilmnewtv.ui.home.HomeScreen
import com.kraat.lostfilmnewtv.ui.home.HomeUiState
import com.kraat.lostfilmnewtv.ui.home.posterTag
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@HiltAndroidTest
class HomeFilterFocusTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val feed = FilterFeed()
    private val first get() = compose.onNodeWithTag(posterTag(feed.first.detailsUrl))
    private val second get() = compose.onNodeWithTag(posterTag(feed.second.detailsUrl))
    private val label get() = compose.onNodeWithText("Расписание")
    private lateinit var host: ComponentActivity

    @Test
    fun rapidReleaseFilterChanges_restoreFocusToLatestRailCard() {
        verifyRapidChanges(listOf(1, 1, 1))
    }

    @Test
    fun rapidReleaseFilterChanges_twoFramesAroundMiddlePair() {
        verifyRapidChanges(listOf(2, 1, 2))
    }

    @Test
    fun rapidReleaseFilterChanges_twoFramesBeforeSecondRed() {
        verifyRapidChanges(listOf(1, 2, 1))
    }

    private fun verifyRapidChanges(frames: List<Int>) {
        openHome()
        burst(frames, backImmediately = false)
        compose.waitForIdle()
        focus("frames=$frames")
        assertEquals(listOf("All", "Unwatched", "All", "Unwatched"), feed.changes)
        assertEquals(ReleaseWatchFilter.Unwatched, feed.state.newReleaseFilter)
        second.assertDoesNotExist()
        first.assertIsDisplayed()
        val initiallyFocused = first.fetchSemanticsNode().config[SemanticsProperties.Focused]
        val menuWasClosed = compose.onAllNodesWithText("Расписание").fetchSemanticsNodes().isEmpty()
        checkLateFocus()
        first.assertIsFocused()
        assertTrue("Menu opened before Back for frames=$frames", menuWasClosed)
        assertTrue("Card A was not focused after frames=$frames", initiallyFocused)
        label.assertDoesNotExist()
        systemBack()
        assertMenu()
    }

    @Test
    fun backDuringFilterReload_opensMenuAndKeepsActivityAlive() {
        openHome(ReleaseWatchFilter.All)
        send(KeyEvent.KEYCODE_PROG_BLUE)
        compose.waitForIdle()
        assertEquals(HomeModeContentState.Loading, feed.state.newFavoritesStatus)
        first.assertDoesNotExist()
        focus("loading")
        systemBack()
        assertMenu()
        compose.runOnUiThread { feed.completeFavorites() }
        first.assertIsDisplayed()
        checkLateFocus()
        assertMenu()
    }

    @Test
    fun backImmediatelyAfterRapidFilterChanges_preservesMenuFocus() {
        openHome()
        burst(listOf(1, 1), backImmediately = true)
        assertEquals(listOf("All", "Unwatched", "All"), feed.changes)
        assertMenu()
        second.assertExists()
        checkLateFocus()
        assertMenu()
    }

    private fun openHome(initial: ReleaseWatchFilter = ReleaseWatchFilter.Unwatched) {
        host = compose.activity
        // После системного Back лаунчер API 28 может оставить окно в touch mode.
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
        feed.state = feed.state.copy(newReleaseFilter = initial)
        compose.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = feed.state,
                    actions = HomeActions(onReleaseFilterSelected = feed::select),
                )
            }
        }
        first.assertIsFocused()
        compose.runOnUiThread {
            check(!host.window.decorView.isInTouchMode) { "Expected D-pad input mode" }
        }
        label.assertDoesNotExist()
    }

    private fun burst(frames: List<Int>, backImmediately: Boolean) {
        val clock = compose.mainClock
        clock.autoAdvance = false
        try {
            frames.forEachIndexed { index, count ->
                send(if (index % 2 == 0) KeyEvent.KEYCODE_PROG_RED else KeyEvent.KEYCODE_PROG_GREEN)
                repeat(count) { clock.advanceTimeByFrame() }
                if (index == 1 && count == 2) focus("before second RED")
            }
            if (backImmediately) {
                focus("before final RED and Back")
                send(KeyEvent.KEYCODE_PROG_RED)
                systemBack()
            } else {
                send(KeyEvent.KEYCODE_PROG_GREEN)
            }
        } finally {
            clock.autoAdvance = true
        }
    }

    private fun send(code: Int) {
        compose.runOnUiThread {
            val handled = host.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            Log.i("HomeFilterFocus", "key=$code handled=$handled")
            host.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        }
    }

    private fun systemBack() {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
    }

    private fun assertMenu() {
        compose.waitForIdle()
        compose.runOnUiThread {
            val state = host.lifecycle.currentState
            assertTrue(
                "Home activity=$state finishing=${host.isFinishing}",
                !host.isFinishing && state == Lifecycle.State.RESUMED,
            )
        }
        focus("after Back")
        compose.onNodeWithTag("home-mode-toggle").assertIsFocused()
        compose.onNodeWithText("Новые").assertIsDisplayed()
        label.assertIsDisplayed()
    }

    private fun checkLateFocus() {
        // Пройти окно повторных запросов HomeFocus на виртуальных часах Compose.
        compose.mainClock.advanceTimeBy(1_100L)
        focus("late")
    }

    private fun focus(stage: String) {
        Log.i("HomeFilterFocus", "$stage: " + compose.onAllNodes(isFocused()).printToString())
    }
}

private class FilterFeed {
    val first = ReleaseSummary(
        id = "a",
        kind = ReleaseKind.SERIES,
        titleRu = "A",
        episodeTitleRu = "Эпизод",
        seasonNumber = 1,
        episodeNumber = 1,
        releaseDateRu = "14.03.2026",
        posterUrl = "",
        detailsUrl = "https://www.lostfilm.today/series/A/season_1/episode_1/",
        pageNumber = 1,
        positionInPage = 0,
        fetchedAt = 0L,
    )
    val second = first.copy(
        id = "b",
        titleRu = "B",
        detailsUrl = "https://www.lostfilm.today/series/B/season_1/episode_1/",
        positionInPage = 1,
        isWatched = true,
    )
    private val items = listOf(first, second)
    var state by mutableStateOf(
        HomeUiState(
            items = items,
            allNewModeState = HomeModeContentState.Content(items),
            selectedItem = first,
            selectedItemKey = first.detailsUrl,
            isHomeMenuLabelsEnabled = false,
        ),
    )

    val changes = mutableListOf<String>()

    fun select(filter: ReleaseWatchFilter) {
        changes.add(filter.name)
        Log.i("HomeFilterFocus", "filter=$filter")
        state = state.copy(
            newReleaseFilter = filter,
            newFavoritesStatus = HomeModeContentState.Loading.takeIf {
                filter == ReleaseWatchFilter.Favorites
            },
        )
    }

    fun completeFavorites() {
        state = state.copy(
            newFavoritesStatus = null,
            favoriteSeriesPaths = setOf("/series/A"),
            newFavoritesToday = LocalDate.of(2026, 3, 14),
        )
    }
}
