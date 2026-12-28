package com.kraat.lostfilmnewtv.ui.home

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
class RemoteHomeStressTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun state(contentState: HomeModeContentState, mode: HomeFeedMode): HomeUiState =
        HomeUiState(
            selectedMode = mode,
            availableModes = listOf(HomeFeedMode.AllNew, HomeFeedMode.Favorites),
            allNewModeState = if (mode == HomeFeedMode.AllNew) {
                contentState
            } else {
                HomeModeContentState.Empty
            },
            favoritesModeState = if (mode == HomeFeedMode.Favorites) {
                contentState
            } else {
                HomeModeContentState.Empty
            },
        )

    private fun waitFocused(tag: String) {
        rule.waitUntil(5_000) {
            rule.onAllNodesWithTag(tag).fetchSemanticsNodes().any {
                it.config.getOrElse(SemanticsProperties.Focused) { false }
            }
        }
    }

    private fun back() {
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun assertBackReturnsToMenu() {
        back()
        assertFalse("Back exited the activity", rule.activity.isFinishing)
        rule.onNodeWithTag("home-mode-toggle").assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun backFromErrorPanelReturnsToMenu() {
        rule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state(
                        HomeModeContentState.Error("Не удалось загрузить"),
                        HomeFeedMode.Favorites,
                    ),
                )
            }
        }
        waitFocused("home-mode-retry-action")
        rule.onNodeWithTag("home-mode-retry-action").assertIsDisplayed().assertIsFocused()
        assertBackReturnsToMenu()
    }

    @Test
    fun backFromLoginRequiredPanelReturnsToMenu() {
        rule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state(
                        HomeModeContentState.LoginRequired("Войдите"),
                        HomeFeedMode.Favorites,
                    ),
                )
            }
        }
        waitFocused("home-mode-login-action")
        rule.onNodeWithTag("home-mode-login-action").assertIsDisplayed().assertIsFocused()
        assertBackReturnsToMenu()
    }

    @Test
    fun backFromFullScreenRefreshErrorReturnsToMenu() {
        val initial = state(HomeModeContentState.Empty, HomeFeedMode.AllNew)
            .copy(fullScreenErrorMessage = "Нет соединения")
        rule.setContent { LostFilmTheme { HomeScreen(state = initial) } }
        rule.waitUntil(5_000) {
            rule.onAllNodes(hasText("Повторить")).fetchSemanticsNodes().any {
                it.config.getOrElse(SemanticsProperties.Focused) { false }
            }
        }
        rule.onNode(hasText("Повторить") and isFocused()).assertIsDisplayed()
        assertBackReturnsToMenu()
    }

    @Test
    fun holdingVerticalOnPosterSwitchesModeOnce() {
        val items = sampleItems(3)
        val modes = listOf(HomeFeedMode.AllNew, HomeFeedMode.Movies, HomeFeedMode.Series)
        var switches = 0
        val home = mutableStateOf(
            HomeUiState(
                selectedMode = HomeFeedMode.AllNew,
                availableModes = modes,
                items = items,
                movieItems = items,
                seriesItems = items,
                allNewModeState = HomeModeContentState.Content(items),
                moviesModeState = HomeModeContentState.Content(items),
                seriesModeState = HomeModeContentState.Content(items),
                selectedItem = items.first(),
                selectedItemKey = items.first().detailsUrl,
            ),
        )
        rule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = home.value,
                    actions = HomeActions(
                        onModeSelected = { mode ->
                            switches++
                            home.value = home.value.copy(selectedMode = mode)
                        },
                    ),
                )
            }
        }
        waitFocused(posterTag(HOME_RAIL_ALL_NEW, items.first().detailsUrl))
        holdKey(android.view.KeyEvent.KEYCODE_DPAD_DOWN, repeats = 60)
        waitFocused(posterTag(HOME_RAIL_MOVIES, items.first().detailsUrl))
        rule.runOnIdle {
            assertEquals(1, switches)
            assertEquals(HomeFeedMode.Movies, home.value.selectedMode)
        }
        holdKey(android.view.KeyEvent.KEYCODE_DPAD_UP, repeats = 60)
        waitFocused(posterTag(HOME_RAIL_ALL_NEW, items.first().detailsUrl))
        rule.runOnIdle { assertEquals(2, switches) }
    }

    @Test
    fun longHorizontalHoldAndReversalPreserveEveryPoster() = checkHorizontalHold(61)

    @Test
    fun hundredStepsAndImmediateReversalKeepFocus() = checkHorizontalHold(100)

    private fun checkHorizontalHold(steps: Int) {
        val items = sampleItems(120)
        val path = mutableListOf<String>()
        val opened = mutableListOf<String>()
        val home = HomeUiState(
            items = items,
            allNewModeState = HomeModeContentState.Content(items),
            selectedItem = items.first(),
            selectedItemKey = items.first().detailsUrl,
        )
        rule.setContent {
            LostFilmTheme {
                HomeScreen(
                    home,
                    HomeActions(
                        onItemFocused = { path.add(it) },
                        onOpenDetails = { opened.add(it) },
                    ),
                )
            }
        }
        fun activate(index: Int) {
            rule.onNodeWithTag(posterTag(items[index].detailsUrl))
                .assertIsDisplayed().assertIsFocused()
                .performKeyInput { pressKey(Key.DirectionCenter) }
        }
        waitFocused(posterTag(items.first().detailsUrl))
        rule.runOnIdle { path.clear() }
        holdKey(android.view.KeyEvent.KEYCODE_DPAD_RIGHT, repeats = steps - 1)
        activate(steps)
        holdKey(android.view.KeyEvent.KEYCODE_DPAD_LEFT, repeats = steps - 1)
        activate(0)
        rule.runOnIdle {
            val expected = (1..steps) + (steps - 1 downTo 0)
            assertEquals(expected.map { items[it].detailsUrl }, path)
            assertEquals(listOf(items[steps].detailsUrl, items[0].detailsUrl), opened)
        }
    }

    @Test
    fun holdingRightMovesAcrossRail() {
        val items = sampleItems(10)
        val home = HomeUiState(
            selectedMode = HomeFeedMode.AllNew,
            availableModes = listOf(HomeFeedMode.AllNew),
            items = items,
            allNewModeState = HomeModeContentState.Content(items),
            selectedItem = items.first(),
            selectedItemKey = items.first().detailsUrl,
        )
        rule.setContent { LostFilmTheme { HomeScreen(home) } }
        waitFocused(posterTag(items.first().detailsUrl))
        holdKey(android.view.KeyEvent.KEYCODE_DPAD_RIGHT, repeats = 4)
        waitFocused(posterTag(items[5].detailsUrl))
    }

    private fun sampleItems(count: Int) = List(count) { index ->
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

    private fun holdKey(code: Int, repeats: Int) {
        val start = android.os.SystemClock.uptimeMillis()
        rule.runOnIdle {
            rule.activity.dispatchKeyEvent(
                android.view.KeyEvent(
                    start,
                    start,
                    android.view.KeyEvent.ACTION_DOWN,
                    code,
                    0,
                ),
            )
        }
        rule.waitForIdle()
        repeat(repeats) { index ->
            rule.runOnIdle {
                rule.activity.dispatchKeyEvent(
                    android.view.KeyEvent(
                        start,
                        start + 500 + index * 50L,
                        android.view.KeyEvent.ACTION_DOWN,
                        code,
                        index + 1,
                    ),
                )
            }
            rule.waitForIdle()
        }
        rule.runOnIdle {
            rule.activity.dispatchKeyEvent(
                android.view.KeyEvent(
                    start,
                    start + 500 + repeats * 50L,
                    android.view.KeyEvent.ACTION_UP,
                    code,
                    0,
                ),
            )
        }
        rule.waitForIdle()
    }

    @Test
    fun rapidHorizontalMovesKeepFocusOnRail() {
        val items = sampleItems(30)
        val home = HomeUiState(
            selectedMode = HomeFeedMode.AllNew,
            availableModes = listOf(HomeFeedMode.AllNew),
            items = items,
            allNewModeState = HomeModeContentState.Content(items),
            selectedItem = items.first(),
            selectedItemKey = items.first().detailsUrl,
        )
        rule.setContent { LostFilmTheme { HomeScreen(home) } }
        waitFocused(posterTag(items.first().detailsUrl))
        val tags = items.map { posterTag(it.detailsUrl) }.toSet()
        var position = 0
        repeat(60) { step ->
            val key = if (step % 2 == 0) Key.DirectionRight else Key.DirectionLeft
            val node = rule.onNode(isFocused()).assertIsDisplayed()
            val tag = node.fetchSemanticsNode().config.getOrElse(SemanticsProperties.TestTag) { "" }
            assertTrue("Focus left the rail to $tag", tag in tags)
            node.performKeyInput { pressKey(key) }
            position += if (step % 2 == 0) 1 else -1
            assertTrue(position in items.indices)
            rule.onNodeWithTag(posterTag(items[position].detailsUrl))
                .assertIsDisplayed().assertIsFocused()
        }
        rule.onNodeWithTag(posterTag(items.first().detailsUrl)).assertIsDisplayed()
            .assertIsFocused()
    }

    @Test
    fun rapidModeSwitchingKeepsFocusOnPoster() {
        val items = sampleItems(3)
        val modes = HomeFeedMode.entries.filter {
            it in listOf(HomeFeedMode.AllNew, HomeFeedMode.Movies, HomeFeedMode.Series)
        }
        val content = HomeModeContentState.Content(items)
        var switches = 0
        val home = mutableStateOf(
            HomeUiState(
                selectedMode = HomeFeedMode.AllNew,
                availableModes = modes,
                items = items,
                movieItems = items,
                seriesItems = items,
                allNewModeState = content,
                moviesModeState = content,
                seriesModeState = content,
                selectedItem = items.first(),
                selectedItemKey = items.first().detailsUrl,
            ),
        )
        rule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = home.value,
                    actions = HomeActions(
                        onModeSelected = { mode ->
                            switches++
                            home.value = home.value.copy(selectedMode = mode)
                        },
                    ),
                )
            }
        }
        waitFocused(posterTag(items.first().detailsUrl))
        var modeIndex = 0
        repeat(30) { step ->
            val down = step % 2 == 0
            rule.onNode(isFocused()).assertIsDisplayed().performKeyInput {
                pressKey(if (down) Key.DirectionDown else Key.DirectionUp)
            }
            val offset = if (down) 1 else -1
            modeIndex = (modeIndex + offset + modes.size) % modes.size
            val mode = modes[modeIndex]
            val railId = when (mode) {
                HomeFeedMode.AllNew -> HOME_RAIL_ALL_NEW
                HomeFeedMode.Movies -> HOME_RAIL_MOVIES
                HomeFeedMode.Series -> HOME_RAIL_SERIES
                else -> error("unexpected mode $mode")
            }
            waitFocused(posterTag(railId, items.first().detailsUrl))
        }
        rule.runOnIdle {
            assertEquals(30, switches)
            assertEquals(HomeFeedMode.AllNew, home.value.selectedMode)
        }
    }

    @Test
    fun prependingItemsKeepsFocusedPoster() {
        val items = sampleItems(15)
        val home = mutableStateOf(
            HomeUiState(
                selectedMode = HomeFeedMode.AllNew,
                availableModes = listOf(HomeFeedMode.AllNew),
                items = items,
                allNewModeState = HomeModeContentState.Content(items),
                selectedItem = items.first(),
                selectedItemKey = items.first().detailsUrl,
            ),
        )
        rule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = home.value,
                    actions = HomeActions(
                        onItemFocused = { url ->
                            home.value = home.value.copy(selectedItemKey = url)
                        },
                    ),
                )
            }
        }
        waitFocused(posterTag(items.first().detailsUrl))
        repeat(5) {
            rule.onNode(isFocused()).assertIsDisplayed().performKeyInput {
                pressKey(Key.DirectionRight)
            }
        }
        val target = items[5]
        waitFocused(posterTag(target.detailsUrl))
        val fresh = sampleItems(1).first().copy(detailsUrl = "https://example.test/season/1/fresh/")
        val updated = listOf(fresh) + items
        rule.runOnIdle {
            home.value = home.value.copy(
                modeStates = home.value.modeStates + (
                    HomeFeedMode.AllNew to home.value.modeData(HomeFeedMode.AllNew).copy(
                        items = updated,
                        contentState = HomeModeContentState.Content(updated),
                    )
                    ),
                rails = fallbackHomeRails(updated),
            )
        }
        waitFocused(posterTag(target.detailsUrl))
        for (index in 5 downTo 0) {
            rule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionLeft) }
            waitFocused(posterTag(updated[index].detailsUrl))
        }
    }

    @Test
    fun repeatedRetryErrorsThenRecovery() {
        val items = sampleItems(3)
        val attempts = mutableStateOf(0)
        val home = mutableStateOf(
            HomeUiState(
                selectedMode = HomeFeedMode.Favorites,
                availableModes = listOf(HomeFeedMode.AllNew, HomeFeedMode.Favorites),
                favoriteItems = items,
                isFavoritesRailVisible = true,
                allNewModeState = HomeModeContentState.Empty,
                favoritesModeState = HomeModeContentState.Error("Нет сети"),
            ),
        )
        rule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = home.value,
                    actions = HomeActions(
                        onRetry = {
                            home.value = home.value.updateMode(HomeFeedMode.Favorites) {
                                it.copy(contentState = HomeModeContentState.Loading)
                            }
                        },
                    ),
                )
            }
        }
        waitFocused("home-mode-retry-action")
        repeat(10) { attempt ->
            rule.onNodeWithTag("home-mode-retry-action").assertIsDisplayed().assertIsFocused()
                .performKeyInput { pressKey(Key.DirectionCenter) }
            rule.runOnIdle {
                val next = attempts.value + 1
                attempts.value = next
                home.value = home.value.updateMode(HomeFeedMode.Favorites) {
                    it.copy(
                        contentState = if (next < 10) {
                            HomeModeContentState.Error("Ошибка $next")
                        } else {
                            HomeModeContentState.Content(items)
                        },
                    )
                }
            }
            if (attempt < 9) waitFocused("home-mode-retry-action")
        }
        rule.runOnIdle { assertEquals(10, attempts.value) }
        waitFocused(posterTag(HOME_RAIL_FAVORITES, items.first().detailsUrl))
        rule.onNodeWithTag(posterTag(HOME_RAIL_FAVORITES, items.first().detailsUrl))
            .assertIsDisplayed().assertIsFocused()
    }
}
