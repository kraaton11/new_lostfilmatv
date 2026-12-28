package com.kraat.lostfilmnewtv.ui.home

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.room.Room
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.db.ProgressDatabase
import com.kraat.lostfilmnewtv.data.db.ProgressEntity
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.playback.ViewingList
import com.kraat.lostfilmnewtv.playback.ViewingPosition
import com.kraat.lostfilmnewtv.playback.ViewingProgress
import com.kraat.lostfilmnewtv.ui.components.LocalProgressActions
import com.kraat.lostfilmnewtv.ui.components.LocalViewing
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
class ContinueCardMenuTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val episode =
        ViewingPosition("/series/A/season_1/episode_2/", "A", "", 1, 2, 60000, 0, true)
    private val older = episode.copy(detailsUrl = "/series/A/season_1/episode_1/", episode = 1)
    private val movie = ViewingPosition("/movies/M/", "M", "", null, null, 60000, 0, false)
    private val state = HomeUiState().updateMode(HomeFeedMode.AllNew) {
        val items = listOf(homeSummary("new"))
        it.copy(items = items, contentState = HomeModeContentState.Content(items))
    }

    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }

    private fun enter() {
        rule.onNodeWithTag("home-continue").performClick()
        press(Key.DirectionRight)
    }

    private fun openMenu() {
        rule.onNode(isFocused()).performKeyInput { keyDown(Key.DirectionCenter) }
        rule.mainClock.advanceTimeBy(700)
        rule.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        rule.onNodeWithTag("home-card-menu").assertIsDisplayed()
        rule.onNodeWithTag(
            "home-card-menu-item:1",
        ).assertIsFocused().assertTextContains("Убрать из «Продолжить»")
    }

    @Test
    fun backAndFiltersReturnToTheRightCard() {
        val entries = ViewingList(listOf(episode, older, movie))
        rule.setContent {
            CompositionLocalProvider(LocalViewing provides entries) {
                LostFilmTheme { HomeScreen(state = state) }
            }
        }
        enter()
        val poster = rule.onNodeWithTag(posterTag(HOME_RAIL_CONTINUE, episode.detailsUrl))
        poster.assertIsFocused()
        openMenu()
        rule.onNodeWithText("Действия с карточкой").assertExists()
        rule.onNode(
            hasText("Фильтры") and hasAnyAncestor(hasTestTag("home-card-menu")),
        ).assertExists()
        rule.onNodeWithTag("home-card-menu-item:3").assertDoesNotExist()
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        poster.assertIsFocused()
        openMenu()
        fun openFilters() {
            press(Key.DirectionDown)
            press(Key.DirectionCenter)
            rule.onNodeWithTag("home-card-menu").assertDoesNotExist()
            rule.onNodeWithTag("filter-choice-${ContinueFilter.All.label}").assertIsFocused()
        }
        fun closeFilters() {
            rule.onNodeWithTag("filter-choice-${ContinueFilter.All.label}").performKeyInput {
                pressKey(Key.Back)
            }
            rule.onNodeWithTag("filter-section-null").assertIsFocused().performKeyInput {
                pressKey(Key.Back)
            }
            rule.onNodeWithTag("home-card-menu").assertDoesNotExist()
        }
        openFilters()
        val all = rule.onNodeWithTag("filter-choice-${R.string.resume_all_episodes}")
        all.performClick().assertIsSelected()
        closeFilters()
        poster.assertIsFocused()
        rule.onNodeWithTag(posterTag(HOME_RAIL_CONTINUE, older.detailsUrl)).assertExists()
        openMenu()
        openFilters()
        all.assertIsSelected()
        rule.onNodeWithTag("filter-choice-${ContinueFilter.Movies.label}").performClick()
        closeFilters()
        rule.onNodeWithTag(posterTag(HOME_RAIL_CONTINUE, movie.detailsUrl)).assertIsFocused()
        poster.assertDoesNotExist()
        openMenu()
        press(Key(KeyEvent.KEYCODE_PROG_BLUE))
        rule.onNodeWithTag("home-card-menu").assertIsDisplayed()
        press(Key(KeyEvent.KEYCODE_PROG_GREEN))
        rule.onNodeWithTag("home-card-menu").assertDoesNotExist()
        poster.assertIsFocused()
        rule.onNodeWithTag(posterTag(HOME_RAIL_CONTINUE, older.detailsUrl)).assertExists()
    }

    @Test
    fun restoredOptionsAndShortcutsShareThePanelSelection() {
        val saved = mutableListOf<Pair<ContinueFilter, Boolean>>()
        val actions = HomeActions(
            readContinueFilter = { ContinueFilter.Series },
            readContinueAllEpisodes = { true },
            onContinueOptionsSelected = { category, all -> saved.add(category to all) },
        )
        rule.setContent {
            CompositionLocalProvider(
                LocalViewing provides ViewingList(listOf(episode, older, movie)),
            ) {
                LostFilmTheme { HomeScreen(state, actions) }
            }
        }
        enter()
        rule.onNodeWithTag(posterTag(HOME_RAIL_CONTINUE, movie.detailsUrl)).assertDoesNotExist()
        rule.onNodeWithTag(posterTag(HOME_RAIL_CONTINUE, older.detailsUrl)).assertExists()
        press(Key(KeyEvent.KEYCODE_PROG_BLUE))
        openMenu()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        rule.onNodeWithTag("filter-choice-${ContinueFilter.Series.label}").assertIsFocused()
        rule.onNodeWithTag("filter-choice-${R.string.resume_one}").assertIsSelected()
        val movies = rule.onNodeWithTag("filter-choice-${ContinueFilter.Movies.label}")
        movies.performClick().performClick()
        rule.runOnIdle {
            assertEquals(
                listOf(ContinueFilter.Series to false, ContinueFilter.Movies to false),
                saved,
            )
        }
    }

    @Test
    fun onlySecondOkRemovesOneEpisodeAndBackRestoresIt() {
        val context = rule.activity.applicationContext
        val db = Room.inMemoryDatabaseBuilder(context, ProgressDatabase::class.java).build()
        val mirror = LostFilmBaseUrl()
        val prefs = PlaybackPreferencesStore(context, "menu-${System.nanoTime()}")
        val progress = ViewingProgress(db.progress(), prefs, mirror)
        val row = ProgressEntity(episode.key, "A", null, 1, 2, "SERIES", "", 60000, 0, 2)
        val previous = row.copy(path = older.key, episode = 1, updated = 1)
        var active by mutableStateOf(true)
        fun waitFor(tag: String, visible: Boolean = true) {
            rule.waitUntil(5000) {
                rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() ==
                    visible
            }
        }
        try {
            runBlocking {
                db.progress().save(previous)
                db.progress().save(row)
            }
            rule.setContent {
                if (active) {
                    val entries by progress.entries.collectAsState(ViewingList())
                    CompositionLocalProvider(
                        LocalViewing provides entries,
                        LocalProgressActions provides progress,
                    ) {
                        LostFilmTheme { HomeScreen(state = state) }
                    }
                }
            }
            waitFor("home-continue")
            enter()
            openMenu()
            assertEquals(row, runBlocking { db.progress().find(row.path) })
            press(Key.DirectionCenter)
            val nextTag = posterTag(HOME_RAIL_CONTINUE, mirror.get() + previous.path)
            waitFor(nextTag)
            rule.onNodeWithTag(nextTag).assertIsFocused()
            assertEquals(null, runBlocking { db.progress().find(row.path) })
            assertEquals(previous, runBlocking { db.progress().find(previous.path) })
            press(Key.Back)
            val restoredTag = posterTag(HOME_RAIL_CONTINUE, mirror.get() + row.path)
            waitFor(restoredTag)
            rule.onNodeWithTag(restoredTag).assertIsFocused()
            assertEquals(row, runBlocking { db.progress().find(row.path) })

            openMenu()
            press(Key.DirectionCenter)
            waitFor(nextTag)
            openMenu()
            press(Key.DirectionCenter)
            waitFor("home-continue", visible = false)
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            waitFor(nextTag)
            rule.onNodeWithTag(nextTag).assertIsFocused()
            assertEquals(previous, runBlocking { db.progress().find(previous.path) })
            assertEquals(null, runBlocking { db.progress().find(row.path) })
        } finally {
            rule.runOnIdle { active = false }
            rule.waitForIdle()
            db.close()
        }
    }
}
