package com.kraat.lostfilmnewtv.ui

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.Lifecycle
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.ui.details.DetailsScreen
import com.kraat.lostfilmnewtv.ui.details.DetailsTorrentRowUiModel
import com.kraat.lostfilmnewtv.ui.details.DetailsUiState
import com.kraat.lostfilmnewtv.ui.home.HomeActions
import com.kraat.lostfilmnewtv.ui.home.HomeModeContentState
import com.kraat.lostfilmnewtv.ui.home.HomeScreen
import com.kraat.lostfilmnewtv.ui.home.HomeUiState
import com.kraat.lostfilmnewtv.ui.home.posterTag
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
class RemoteFocusRaceTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun focused(tag: String) = rule.onNodeWithTag(tag).assertIsDisplayed().assertIsFocused()

    private fun press(tag: String, key: Key) {
        focused(tag).performKeyInput { pressKey(key) }
    }

    private val item = ReleaseSummary(
        id = "a",
        kind = ReleaseKind.SERIES,
        titleRu = "Сериал",
        episodeTitleRu = "Эпизод",
        seasonNumber = 1,
        episodeNumber = 1,
        releaseDateRu = "14.03.2026",
        posterUrl = "",
        detailsUrl = "https://example.test/series/A/season_1/episode_1/",
        pageNumber = 1,
        positionInPage = 0,
        fetchedAt = 0L,
    )
    private val poster = posterTag(item.detailsUrl)
    private val state = mutableStateOf(
        HomeUiState(
            items = listOf(item),
            allNewModeState = HomeModeContentState.Content(listOf(item)),
            selectedItem = item,
            selectedItemKey = item.detailsUrl,
            isHomeMenuLabelsEnabled = false,
        ),
    )
    private val filters = mutableListOf<ReleaseWatchFilter>()
    private var modeClicks = 0
    private var labelClicks = 0
    private var settingsClicks = 0

    private fun home() {
        rule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state.value,
                    actions = HomeActions(
                        onModeSelected = { modeClicks++ },
                        onHomeMenuLabelsVisibilitySelected = { labelClicks++ },
                        onSettingsClick = { settingsClicks++ },
                        onReleaseFilterSelected = { filter ->
                            filters.add(filter)
                            state.value = state.value.copy(
                                newReleaseFilter = filter,
                            )
                        },
                    ),
                )
            }
        }
        focused(poster)
    }

    private fun enterSettingsMenu() {
        rule.onNode(isFocused()).assertIsDisplayed()
            .performKeyInput { pressKey(Key.DirectionLeft) }
        press("home-mode-toggle", Key.DirectionUp)
        press("home-action-menu-labels", Key.DirectionUp)
        focused("home-action-settings")
    }

    private fun checkSettings() {
        focused("home-action-settings")
        rule.mainClock.advanceTimeBy(1_100)
        press("home-action-settings", Key.DirectionCenter)
        rule.runOnIdle { assertEquals(1, settingsClicks) }
    }

    private fun hold(code: Int, repeats: Int) {
        rule.runOnIdle {
            val start = android.os.SystemClock.uptimeMillis()
            for (count in 0..repeats) {
                val time = if (count == 0) start else start + 450 + count * 50L
                val down = KeyEvent(start, time, KeyEvent.ACTION_DOWN, code, count)
                rule.activity.dispatchKeyEvent(down)
            }
            val up = KeyEvent(start, start + 500 + repeats * 50L, KeyEvent.ACTION_UP, code, 0)
            rule.activity.dispatchKeyEvent(up)
        }
    }

    @Test
    fun heldEnterActivatesModeOnce() {
        home()
        press(poster, Key.DirectionLeft)
        focused("home-mode-toggle")
        val before = modeClicks
        hold(KeyEvent.KEYCODE_ENTER, 3)
        rule.runOnIdle { assertEquals(before + 1, modeClicks) }
    }

    @Test
    fun heldOkOpensSettingsOnlyOnce() {
        home()
        enterSettingsMenu()
        hold(KeyEvent.KEYCODE_DPAD_CENTER, 4)
        rule.runOnIdle { assertEquals(1, settingsClicks) }
        press("home-action-settings", Key.DirectionCenter)
        rule.runOnIdle { assertEquals(2, settingsClicks) }
    }

    @Test
    fun heldOkTogglesLabelsOnlyOnce() {
        home()
        press(poster, Key.DirectionLeft)
        press("home-mode-toggle", Key.DirectionUp)
        hold(KeyEvent.KEYCODE_DPAD_CENTER, 3)
        focused("home-action-menu-labels")
        rule.runOnIdle { assertEquals(1, labelClicks) }
    }

    @Test
    fun repeatedUpMovesTwoRowsBeforeResume() {
        home()
        press(poster, Key.DirectionLeft)
        focused("home-mode-toggle")
        hold(KeyEvent.KEYCODE_DPAD_UP, 1)
        focused("home-action-settings")
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        checkSettings()
    }

    @Test
    fun filterResultRespectsMenuNavigation() {
        home()
        press(poster, Key(KeyEvent.KEYCODE_PROG_GREEN))
        press(poster, Key(KeyEvent.KEYCODE_PROG_BLUE))
        assertEquals(listOf(ReleaseWatchFilter.Unwatched), filters)
        enterSettingsMenu()
        rule.onNodeWithTag(poster).assertIsDisplayed()
        checkSettings()
    }

    @Test
    fun blueButtonDoesNotChangeNewFilterOrBreakMenuNavigation() {
        home()
        press(poster, Key(KeyEvent.KEYCODE_PROG_BLUE))
        press(poster, Key(KeyEvent.KEYCODE_PROG_GREEN))
        focused(poster)
        assertEquals(listOf(ReleaseWatchFilter.Unwatched), filters)
        enterSettingsMenu()
        rule.onNodeWithTag(poster).assertIsDisplayed()
        checkSettings()
    }

    @Test
    fun resumeKeepsSettingsFocus() {
        home()
        enterSettingsMenu()
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        checkSettings()
    }

    @Test
    fun linksArriveWhileGuideHasFocus() {
        val row = mutableStateOf<DetailsTorrentRowUiModel?>(null)
        var clicks = 0
        val details = ReleaseDetails(
            detailsUrl = item.detailsUrl,
            kind = ReleaseKind.SERIES,
            titleRu = item.titleRu,
            seasonNumber = 1,
            episodeNumber = 1,
            releaseDateRu = item.releaseDateRu,
            posterUrl = "",
            fetchedAt = 0L,
            torrentLinks = emptyList(),
        )
        rule.setContent {
            LostFilmTheme {
                DetailsScreen(
                    state = DetailsUiState(
                        details = details,
                        isPlaybackLoading = row.value == null,
                    ),
                    isAuthenticated = true,
                    availableTorrentRowsCount = if (row.value == null) 0 else 1,
                    playbackRow = row.value,
                    torrServeMessage = null,
                    activeTorrServeRowId = null,
                    isTorrServeBusy = false,
                    onRetry = {},
                    onOpenTorrServe = { _, _ -> },
                    onSeriesGuideClick = { clicks++ },
                )
            }
        }
        press("details-primary-action", Key.DirectionRight)
        press("details-series-overview-action", Key.DirectionRight)
        focused("details-series-guide-action")
        rule.runOnIdle { row.value = DetailsTorrentRowUiModel("film", "1080p", "test") }
        focused("details-series-guide-action")
        rule.mainClock.advanceTimeBy(1_100)
        press("details-series-guide-action", Key.DirectionCenter)
        rule.runOnIdle { assertEquals(1, clicks) }
    }
}
