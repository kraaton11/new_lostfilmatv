package com.kraat.lostfilmnewtv.ui.home

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
class RemoteCatalogTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val item = ReleaseSummary(
        id = "a",
        kind = ReleaseKind.SERIES,
        titleRu = "Перевал",
        episodeTitleRu = null,
        seasonNumber = null,
        episodeNumber = null,
        releaseDateRu = "14.03.2026",
        posterUrl = "",
        detailsUrl = "/series/A/",
        pageNumber = 1,
        positionInPage = 0,
        fetchedAt = 0L,
    )
    private val info = Key(KeyEvent.KEYCODE_INFO)
    private val green = Key(KeyEvent.KEYCODE_PROG_GREEN)
    private val poster = posterTag(HOME_RAIL_SERIES, item.detailsUrl)
    private var changes = 0

    private fun focused(tag: String) = rule.onNodeWithTag(tag).assertIsDisplayed().assertIsFocused()

    private fun press(key: Key) {
        rule.onNode(isFocused()).assertIsDisplayed().performKeyInput { pressKey(key) }
    }

    private fun back() {
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        focused(poster)
    }

    private fun catalog() {
        val sort = mutableStateOf(CatalogSort.Added)
        val mode = mutableStateOf(HomeFeedMode.Series)
        val items = listOf(item)
        val content = HomeModeContentState.Content(items)
        rule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = HomeUiState(
                        items = items,
                        seriesItems = items,
                        movieItems = items,
                        selectedMode = mode.value,
                        availableModes = listOf(
                            HomeFeedMode.AllNew,
                            HomeFeedMode.Movies,
                            HomeFeedMode.Series,
                        ),
                        selectedItem = item,
                        selectedItemKey = item.detailsUrl,
                        allNewModeState = content,
                        moviesModeState = content,
                        seriesModeState = content,
                    ).updateMode(HomeFeedMode.Series) {
                        it.copy(catalogSort = sort.value)
                    },
                    actions = HomeActions(
                        onModeSelected = { mode.value = it },
                        onSeriesStatusSelected = { changes++ },
                        onCatalogSortSelected = {
                            changes++
                            sort.value = it
                        },
                    ),
                )
            }
        }
        focused(poster)
    }

    @OptIn(ExperimentalTestApi::class)
    private fun menu() {
        catalog()
        focused(poster).performKeyInput { keyDown(Key.DirectionCenter) }
        rule.mainClock.advanceTimeBy(700)
        rule.onNodeWithTag(poster).performKeyInput { keyUp(Key.DirectionCenter) }
        focused("home-card-menu-item:1")
    }

    @Test
    fun selectingCurrentSortRestoresPoster() = selectSort(0)

    @Test
    fun selectingNewSortRestoresPoster() = selectSort(1)

    private fun selectSort(index: Int) {
        menu()
        press(Key.DirectionCenter)
        val status = focused("filter-choice-${SeriesStatus.All.labelRes}")
        status.performKeyInput { pressKey(green) }
        status.performKeyInput { pressKey(Key(KeyEvent.KEYCODE_CHANNEL_UP)) }
        rule.onNodeWithTag("filter-choice-${catalogSortOptions[index].labelRes}").performClick()
        status.performKeyInput { pressKey(Key.Back) }
        focused("filter-section-Series").performKeyInput { pressKey(Key.Back) }
        focused(poster)
        rule.runOnIdle { assertEquals(index, changes) }
    }

    @Test
    @Suppress("LongMethod")
    fun sortAndStatusReloadKeepControlFocusThenReturnToPoster() {
        val items = listOf(item)
        val content = HomeModeContentState.Content(items)
        val state = mutableStateOf(
            HomeUiState(
                items = items,
                seriesItems = items,
                movieItems = items,
                selectedMode = HomeFeedMode.Series,
                availableModes = listOf(
                    HomeFeedMode.AllNew,
                    HomeFeedMode.Movies,
                    HomeFeedMode.Series,
                ),
                selectedItem = item,
                selectedItemKey = item.detailsUrl,
                allNewModeState = content,
                moviesModeState = content,
                seriesModeState = content,
            ),
        )
        rule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state.value,
                    actions = HomeActions(
                        onCatalogSortSelected = { sort ->
                            state.value = state.value.updateMode(HomeFeedMode.Series) {
                                it.copy(
                                    catalogSort = sort,
                                    contentState = HomeModeContentState.Loading,
                                )
                            }
                        },
                        onSeriesStatusSelected = { status ->
                            state.value = state.value.updateMode(HomeFeedMode.Series) {
                                it.copy(
                                    seriesStatus = status,
                                    contentState = HomeModeContentState.Loading,
                                )
                            }
                        },
                    ),
                )
            }
        }
        focused(poster)

        press(green)

        focused("home-color-key-green")
        rule.onNodeWithTag("home-mode-toggle").assertIsNotFocused()
        press(Key(KeyEvent.KEYCODE_CHANNEL_UP))
        focused("home-series-status-control")
        rule.onNodeWithTag("home-mode-toggle").assertIsNotFocused()
        rule.runOnIdle {
            state.value = state.value.updateMode(HomeFeedMode.Series) {
                it.copy(
                    seriesStatus = SeriesStatus.New,
                    contentState = HomeModeContentState.Content(items),
                )
            }
        }
        focused(poster)
    }

    @Test
    fun infoDoesNotStackOverCardMenu() {
        menu()
        press(info)
        rule.onNodeWithText(rule.activity.getString(R.string.series_status_picker_title))
            .assertDoesNotExist()
        focused("home-card-menu-item:1")
        back()
    }

    @Test
    fun menuBlocksBackgroundShortcuts() {
        menu()
        press(green)
        press(Key(KeyEvent.KEYCODE_CHANNEL_UP))
        rule.runOnIdle { assertEquals(0, changes) }
        back()
    }

    @Test
    fun statusPickerBlocksBackgroundShortcuts() {
        catalog()
        press(info)
        press(green)
        press(Key(KeyEvent.KEYCODE_CHANNEL_UP))
        rule.runOnIdle { assertEquals(0, changes) }
        back()
    }

    @Test
    fun statusPickerContainsArrows() {
        catalog()
        press(info)
        press(Key.DirectionUp)
        press(Key.DirectionLeft)
        for (status in SeriesStatus.entries) {
            val label = rule.activity.getString(status.labelRes)
            val suffix = if (status == SeriesStatus.All) " ✓" else ""
            rule.onNode(hasText(label + suffix) and isFocused()).assertIsDisplayed()
            press(Key.DirectionDown)
        }
        press(Key.DirectionRight)
        back()
    }

    @Test
    fun menuReachesLastStatusAndReturns() {
        menu()
        press(Key.DirectionCenter)
        SeriesStatus.entries.forEachIndexed { index, status ->
            val row = focused("filter-choice-${status.labelRes}")
            row.performKeyInput {
                pressKey(
                    if (index ==
                        SeriesStatus.entries.lastIndex
                    ) {
                        Key.Back
                    } else {
                        Key.DirectionDown
                    },
                )
            }
        }
        focused("filter-section-Series").performKeyInput { pressKey(Key.Back) }
        focused(poster)
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun lastModeWrapsToFirstAndBack() {
        fun switchTo(key: Key, target: String) {
            press(key)
            rule.waitUntilExactlyOneExists(hasTestTag(target) and isFocused(), 5_000)
            focused(target)
        }
        catalog()
        switchTo(Key.DirectionDown, posterTag(item.detailsUrl))
        switchTo(Key.DirectionUp, poster)
        switchTo(Key.DirectionUp, posterTag(HOME_RAIL_MOVIES, item.detailsUrl))
        switchTo(Key.DirectionDown, poster)
    }
}
