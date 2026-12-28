package com.kraat.lostfilmnewtv.ui

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.room.Room
import com.kraat.lostfilmnewtv.data.db.ProgressDatabase
import com.kraat.lostfilmnewtv.data.db.ProgressEntity
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.playback.ViewingList
import com.kraat.lostfilmnewtv.playback.ViewingProgress
import com.kraat.lostfilmnewtv.ui.components.LocalProgressActions
import com.kraat.lostfilmnewtv.ui.components.LocalViewing
import com.kraat.lostfilmnewtv.ui.home.HOME_RAIL_ALL_NEW
import com.kraat.lostfilmnewtv.ui.home.HOME_RAIL_CONTINUE
import com.kraat.lostfilmnewtv.ui.home.HOME_RAIL_FAVORITES
import com.kraat.lostfilmnewtv.ui.home.HOME_RAIL_MOVIES
import com.kraat.lostfilmnewtv.ui.home.HomeActions
import com.kraat.lostfilmnewtv.ui.home.HomeContentRail
import com.kraat.lostfilmnewtv.ui.home.HomeFeedMode
import com.kraat.lostfilmnewtv.ui.home.HomeModeContentState
import com.kraat.lostfilmnewtv.ui.home.HomeModeData
import com.kraat.lostfilmnewtv.ui.home.HomeScreen
import com.kraat.lostfilmnewtv.ui.home.HomeUiState
import com.kraat.lostfilmnewtv.ui.home.posterTag
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import com.kraat.lostfilmnewtv.updates.SavedAppUpdate
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class HomeScreenTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun menuRemovesOnlyOneCardAndBackRestoresEvenTheLastCard() {
        val context = composeRule.activity.applicationContext
        val db = Room.inMemoryDatabaseBuilder(context, ProgressDatabase::class.java).build()
        val mirror = LostFilmBaseUrl()
        val prefs = PlaybackPreferencesStore(context, "undo-${System.nanoTime()}")
        val progress = ViewingProgress(db.progress(), prefs, mirror)
        val movie = ProgressEntity(
            "/movies/Test/", "Test", null, null, null,
            "MOVIE", "", 35000, 100000, 2,
        )
        val other = movie.copy(path = "/movies/Other/", title = "Other", updated = 1)
        val first = posterTag(HOME_RAIL_CONTINUE, mirror.get() + movie.path)
        val second = posterTag(HOME_RAIL_CONTINUE, mirror.get() + other.path)
        var opened = ""
        val active = mutableStateOf(true)
        fun waitForTag(tag: String, visible: Boolean) {
            composeRule.waitUntil(10000) {
                composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() == visible
            }
        }
        fun removeFocusedCard(tag: String) {
            composeRule.onNodeWithTag(tag).assertIsFocused()
            composeRule.runOnIdle {
                composeRule.activity.dispatchKeyEvent(
                    KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER),
                )
            }
            waitForTag("home-card-menu", true)
            composeRule.runOnIdle {
                composeRule.activity.dispatchKeyEvent(
                    KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER),
                )
            }
            composeRule.onNodeWithTag(tag).assertExists()
            composeRule.onNodeWithTag("home-card-menu-item:1").assertIsFocused()
            pressRemoteKey(KeyEvent.KEYCODE_DPAD_CENTER)
            waitForTag(tag, false)
            composeRule.onNodeWithTag("home-card-menu").assertDoesNotExist()
            assertEquals("", opened)
        }

        try {
            runBlocking {
                db.progress().save(movie)
                db.progress().save(other)
            }
            composeRule.setContent {
                if (active.value) {
                    val entries by remember { progress.entries }.collectAsState(ViewingList())
                    CompositionLocalProvider(
                        LocalViewing provides entries,
                        LocalProgressActions provides progress,
                    ) {
                        LostFilmTheme {
                            HomeScreen(
                                state = seededState(),
                                actions = HomeActions(onOpenDetails = { opened = it }),
                            )
                        }
                    }
                }
            }
            waitForTag("home-continue", true)
            composeRule.onNodeWithTag("home-continue").performClick()
            pressRemoteKey(KeyEvent.KEYCODE_DPAD_RIGHT)
            removeFocusedCard(first)
            removeFocusedCard(second)
            waitForTag("home-continue", false)
            pressRemoteKey(KeyEvent.KEYCODE_BACK)
            waitForTag(second, true)
            composeRule.onNodeWithTag(second).assertIsFocused()
            assertEquals(other, runBlocking { db.progress().find(other.path) })
            assertEquals(null, runBlocking { db.progress().find(movie.path) })
        } finally {
            composeRule.runOnIdle { active.value = false }
            composeRule.waitForIdle()
            db.close()
        }
    }

    @Test
    fun mouseClick_selectsReleaseFilter() {
        var selectedFilter = ReleaseWatchFilter.All
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededState(),
                    actions = HomeActions(
                        onReleaseFilterSelected = { selectedFilter = it },
                    ),
                )
            }
        }

        composeRule.onNodeWithText("Непросмотренные").performMouseInput { click() }
        composeRule.runOnIdle { assertEquals(ReleaseWatchFilter.Unwatched, selectedFilter) }
    }

    private fun pressRemoteKey(keyCode: Int) {
        composeRule.runOnIdle {
            composeRule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            composeRule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
    }

    @Test
    fun backAfterReleaseFilterChange_focusesCompactMenuOnFirstPress() {
        val initial = seededState()
        val items = listOf(initial.items.first(), initial.items.last().copy(isWatched = true))
        var state by mutableStateOf(
            initial.copy(
                newReleaseFilter = ReleaseWatchFilter.Unwatched,
                isHomeMenuLabelsEnabled = false,
            ).updateMode(HomeFeedMode.AllNew) {
                it.copy(items = items, contentState = HomeModeContentState.Content(items))
            },
        )
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onReleaseFilterSelected = { state = state.copy(newReleaseFilter = it) },
                    ),
                )
            }
        }

        val first = composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL))
        val second = composeRule.onNodeWithTag(posterTag(SECOND_DETAILS_URL))
        val label = composeRule.onNodeWithText("Расписание")
        first.assertIsFocused()
        second.assertDoesNotExist()
        label.assertDoesNotExist()

        pressRemoteKey(KeyEvent.KEYCODE_PROG_RED)
        composeRule.runOnIdle { assertEquals(ReleaseWatchFilter.All, state.newReleaseFilter) }
        second.assertExists()
        first.assertIsFocused()
        label.assertDoesNotExist()

        first.performKeyInput {
            keyDown(Key.Back)
            keyUp(Key.Back)
        }
        composeRule.onNodeWithTag("home-mode-toggle").assertIsDisplayed().assertIsFocused()
        label.assertDoesNotExist()
        composeRule.onNodeWithText("Новые").assertDoesNotExist()
    }

    @Test
    fun emptyFilter_leftFocusesCompactMenuOnFirstPress() {
        var state by mutableStateOf(
            seededState().copy(isHomeMenuLabelsEnabled = false).updateMode(HomeFeedMode.AllNew) {
                it.copy(hasNextPage = false)
            },
        )
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onReleaseFilterSelected = { state = state.copy(newReleaseFilter = it) },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL)).assertIsFocused()
        pressRemoteKey(KeyEvent.KEYCODE_PROG_YELLOW)
        composeRule.onNodeWithText("Нет просмотренных релизов").assertIsDisplayed()
        composeRule.onNodeWithText("Расписание").assertDoesNotExist()
        pressRemoteKey(KeyEvent.KEYCODE_DPAD_LEFT)
        composeRule.onNodeWithTag("home-mode-toggle").assertIsDisplayed().assertIsFocused()
        composeRule.onNodeWithText("Расписание").assertDoesNotExist()
    }

    @Test
    fun movieSort_keepsMenuCollapsedAndRestoresFocusToSortedCatalog() {
        val movie = seededState().items[1]
        val rankedMovie = movie.copy(id = "ranked", detailsUrl = "${movie.detailsUrl}/ranked")
        var state by mutableStateOf(
            HomeUiState(
                selectedMode = HomeFeedMode.Movies,
                availableModes = listOf(HomeFeedMode.Movies),
                isHomeMenuLabelsEnabled = false,
            ).updateMode(HomeFeedMode.Movies) {
                HomeModeData(listOf(movie), HomeModeContentState.Content(listOf(movie)))
            },
        )
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onCatalogSortSelected = { sort ->
                            state =
                                state.updateMode(HomeFeedMode.Movies) {
                                    HomeModeData(catalogSort = sort)
                                }
                        },
                    ),
                )
            }
        }
        val initialCard = composeRule.onNodeWithTag(posterTag(HOME_RAIL_MOVIES, movie.detailsUrl))
        initialCard.assertIsFocused()

        composeRule.runOnIdle {
            composeRule.activity.dispatchKeyEvent(
                KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PROG_BLUE),
            )
            composeRule.activity.dispatchKeyEvent(
                KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_PROG_BLUE),
            )
        }
        composeRule.onNodeWithText("Расписание").assertDoesNotExist()

        composeRule.runOnIdle {
            assertEquals(CatalogSort.Rating, state.modeData(HomeFeedMode.Movies).catalogSort)
            state = state.updateMode(HomeFeedMode.Movies) {
                val items = listOf(rankedMovie)
                it.copy(items = items, contentState = HomeModeContentState.Content(items))
            }
        }
        composeRule.onNodeWithTag(
            posterTag(HOME_RAIL_MOVIES, rankedMovie.detailsUrl),
        ).assertIsFocused()
        composeRule.onNodeWithText("Расписание").assertDoesNotExist()
    }

    @Test
    fun favoriteSeriesSort_blueKeySelectsRatingInPorcelain() {
        val series = seededModeState().favoriteItems.first()
        val state = seededModeState().copy(
            selectedMode = HomeFeedMode.Favorites,
            showFavoriteSeries = true,
        ).updateMode(HomeFeedMode.Favorites) {
            it.copy(catalogSort = CatalogSort.Added)
        }
        var selectedSort: CatalogSort? = null
        composeRule.setContent {
            LostFilmTheme(AppTheme.PORCELAIN) {
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onCatalogSortSelected = { selectedSort = it },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag(
            posterTag(HOME_RAIL_FAVORITES, series.detailsUrl),
        ).assertIsFocused()
        composeRule.runOnIdle {
            composeRule.activity.dispatchKeyEvent(
                KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PROG_BLUE),
            )
            composeRule.activity.dispatchKeyEvent(
                KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_PROG_BLUE),
            )
            assertEquals(CatalogSort.Rating, selectedSort)
        }
    }

    @Test
    fun favoritesViewSwitch_keepsMenuCollapsedAndFocusesLoadedCard() {
        val episodes = seededModeState().favoriteItems
        val series =
            listOf(episodes.first().copy(detailsUrl = "https://lostfilm.today/series/example"))
        var state by mutableStateOf(
            seededModeState().copy(
                selectedMode = HomeFeedMode.Favorites,
                isHomeMenuLabelsEnabled = false,
            ),
        )
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onFavoriteSeriesSelected = { showSeries ->
                            state = state.copy(showFavoriteSeries = showSeries)
                                .updateMode(HomeFeedMode.Favorites) {
                                    it.copy(
                                        items = emptyList(),
                                        contentState = HomeModeContentState.Loading,
                                    )
                                }
                        },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag(
            posterTag(HOME_RAIL_FAVORITES, episodes.first().detailsUrl),
        ).assertIsFocused()
        val menuCollapsed: () -> Boolean = {
            composeRule.onAllNodesWithText("Развернуть").fetchSemanticsNodes().isEmpty()
        }
        val switches = listOf(
            KeyEvent.KEYCODE_CHANNEL_UP to series,
            KeyEvent.KEYCODE_CHANNEL_DOWN to episodes,
            KeyEvent.KEYCODE_PAGE_UP to series,
            KeyEvent.KEYCODE_PAGE_DOWN to episodes,
        )
        for ((key, items) in switches) {
            val showSeries = items == series
            pressRemoteKey(key)
            composeRule.waitUntil(timeoutMillis = 5_000) {
                state.showFavoriteSeries == showSeries && menuCollapsed()
            }

            composeRule.runOnIdle {
                assertEquals(showSeries, state.showFavoriteSeries)
                state = state.updateMode(HomeFeedMode.Favorites) {
                    it.copy(items = items, contentState = HomeModeContentState.Content(items))
                }
            }
            composeRule.onNodeWithTag(
                posterTag(HOME_RAIL_FAVORITES, items.first().detailsUrl),
            ).assertIsFocused()
            composeRule.waitUntil(timeoutMillis = 5_000) { menuCollapsed() }
            composeRule.onNodeWithText("Расписание").assertDoesNotExist()
        }
    }

    @Test
    fun homeScreen_initialFocus_landsOnFirstRailCard() {
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededState(),
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching {
                composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL)).assertIsFocused()
                true
            }.getOrDefault(false)
        }

        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL)).assertIsFocused()
    }

    @Test
    fun compactMenu_switchingTabsKeepsFocusOnDestinationCard() {
        var state by mutableStateOf(seededModeState().copy(isHomeMenuLabelsEnabled = false))
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onModeSelected = {
                            state = state.copy(selectedMode = it)
                        },
                    ),
                )
            }
        }
        val first = composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL))
        val favorite = composeRule.onNodeWithTag(
            posterTag(HOME_RAIL_FAVORITES, FAVORITE_DETAILS_URL),
        )
        repeat(3) {
            first.assertIsFocused().performKeyInput {
                keyDown(Key.DirectionDown)
                keyUp(Key.DirectionDown)
            }
            favorite.assertIsFocused()
            composeRule.onNodeWithText("Расписание").assertDoesNotExist()
            favorite.performKeyInput {
                keyDown(Key.DirectionUp)
                keyUp(Key.DirectionUp)
            }
            first.assertIsFocused()
        }
    }

    @Test
    fun railFocus_keepsVerticalFocusAndBackMovesToModeToggle() {
        composeRule.setContent {
            LostFilmTheme {
                var state by remember { mutableStateOf(seededState()) }
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onItemFocused = { focusedKey ->
                            state = state.copy(
                                selectedItemKey = focusedKey,
                                selectedItem = state.items.find { it.detailsUrl == focusedKey },
                            )
                        },
                    ),
                    savedAppUpdate = SavedAppUpdate(
                        latestVersion = "0.2.0",
                        apkUrl = "https://example.test/app.apk",
                    ),
                )
            }
        }

        composeRule.onNodeWithTag(
            posterTag(FIRST_DETAILS_URL),
        ).performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL)).assertIsFocused()

        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL)).performKeyInput {
            keyDown(Key.DirectionUp)
            keyUp(Key.DirectionUp)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL)).assertIsFocused()

        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL)).performKeyInput {
            keyDown(Key.DirectionDown)
            keyUp(Key.DirectionDown)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL)).assertIsFocused()

        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL)).performKeyInput {
            keyDown(Key.Back)
            keyUp(Key.Back)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("home-mode-toggle").assertIsFocused()
    }

    @Test
    fun movingFocus_updatesHeroStage() {
        composeRule.setContent {
            LostFilmTheme {
                var state by remember { mutableStateOf(seededState()) }
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onItemFocused = { focusedKey ->
                            state = state.copy(
                                selectedItemKey = focusedKey,
                                selectedItem = state.items.find { it.detailsUrl == focusedKey },
                            )
                        },
                    ),
                )
            }
        }

        composeRule.onNodeWithText("Фильм", useUnmergedTree = true).assertExists()

        val inHeroStage = hasAnyAncestor(hasTestTag("home-hero-stage"))
        composeRule.onNode(inHeroStage and hasText("9-1-1")).assertExists()

        composeRule.onNodeWithTag(
            posterTag(FIRST_DETAILS_URL),
        ).performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL)).assertIsFocused()

        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL)).performKeyInput {
            keyDown(Key.DirectionRight)
            keyUp(Key.DirectionRight)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(posterTag(SECOND_DETAILS_URL)).assertIsFocused()
        composeRule.onNodeWithText("S09E13", useUnmergedTree = true).assertExists()
        composeRule.onNode(inHeroStage and hasText("Необратимость")).assertExists()
    }

    @Test
    fun modeToggle_switchesBetweenAllNewAndFavorites_withoutRenderingSecondRail() {
        composeRule.setContent {
            LostFilmTheme {
                var state by remember { mutableStateOf(seededModeState()) }
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onItemFocused = { focusedKey ->
                            state = state.copy(
                                selectedItemKey = focusedKey,
                                selectedItem = when (state.selectedMode) {
                                    HomeFeedMode.AllNew -> state.items.find {
                                        it.detailsUrl ==
                                            focusedKey
                                    }
                                    HomeFeedMode.Favorites -> state.favoriteItems.find {
                                        it.detailsUrl ==
                                            focusedKey
                                    }
                                    HomeFeedMode.Movies -> state.movieItems.find {
                                        it.detailsUrl ==
                                            focusedKey
                                    }
                                    HomeFeedMode.Series -> state.seriesItems.find {
                                        it.detailsUrl ==
                                            focusedKey
                                    }
                                },
                            )
                        },
                        onModeSelected = { mode ->
                            state = state.copy(
                                selectedMode = mode,
                                selectedItemKey = when (mode) {
                                    HomeFeedMode.AllNew -> FIRST_DETAILS_URL
                                    HomeFeedMode.Favorites -> FAVORITE_DETAILS_URL
                                    HomeFeedMode.Movies -> FIRST_DETAILS_URL
                                    HomeFeedMode.Series -> FIRST_DETAILS_URL
                                },
                                selectedItem = when (mode) {
                                    HomeFeedMode.AllNew -> state.items.first()
                                    HomeFeedMode.Favorites -> state.favoriteItems.first()
                                    HomeFeedMode.Movies -> state.movieItems.firstOrNull()
                                        ?: state.items.first()
                                    HomeFeedMode.Series -> state.seriesItems.firstOrNull()
                                        ?: state.items.first()
                                },
                            )
                        },
                    ),
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching {
                composeRule.onNodeWithTag(
                    posterTag(HOME_RAIL_ALL_NEW, FIRST_DETAILS_URL),
                ).assertIsFocused()
                true
            }.getOrDefault(false)
        }

        val allNewPoster = composeRule.onNodeWithTag(
            posterTag(HOME_RAIL_ALL_NEW, FIRST_DETAILS_URL),
        )
        val favoritePoster = composeRule.onNodeWithTag(
            posterTag(HOME_RAIL_FAVORITES, FAVORITE_DETAILS_URL),
        )
        val selectedMode = composeRule.onNodeWithTag("home-mode-toggle")
        val favoritesMode = composeRule.onNodeWithTag("home-mode-favorites")

        favoritePoster.assertDoesNotExist()
        allNewPoster.performKeyInput {
            keyDown(Key.Back)
            keyUp(Key.Back)
        }
        selectedMode.assertIsFocused().performKeyInput {
            keyDown(Key.DirectionDown)
            keyUp(Key.DirectionDown)
        }
        favoritesMode.assertIsFocused().performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        selectedMode.assertIsFocused().performKeyInput {
            keyDown(Key.DirectionRight)
            keyUp(Key.DirectionRight)
        }

        favoritePoster.assertIsFocused()
        allNewPoster.assertDoesNotExist()
        composeRule.onNodeWithText("Любимчики").assertExists()
        composeRule.onNodeWithText("S04E07").assertExists()
    }

    @Test
    fun focusingModeToggle_doesNotSwitchModeWithoutClick() {
        composeRule.setContent {
            LostFilmTheme {
                var selectedMode by remember { mutableStateOf(HomeFeedMode.Favorites) }
                HomeScreen(
                    state = seededModeState().copy(
                        selectedMode = selectedMode,
                        selectedItem = seededModeState().favoriteItems.first(),
                        selectedItemKey = FAVORITE_DETAILS_URL,
                    ),
                    actions = HomeActions(
                        onModeSelected = { mode -> selectedMode = mode },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("home-mode-toggle")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("home-mode-toggle").assertIsFocused()
        composeRule.onNodeWithText("Любимчики").assertExists()
    }

    @Test
    fun backPress_onFocusedMenu_finishesActivity() {
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededModeState().copy(
                        selectedMode = HomeFeedMode.Favorites,
                        selectedItem = seededModeState().favoriteItems.first(),
                        selectedItemKey = FAVORITE_DETAILS_URL,
                    ),
                )
            }
        }

        composeRule.onNodeWithText("Любимчики").assertExists()
        composeRule.onNodeWithTag("home-mode-toggle")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home-mode-toggle").assertIsFocused()

        composeRule.runOnIdle {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.activity.isFinishing
        }
    }

    @Test
    fun favoritesContentArrival_movesFocusFromHeaderToFavoriteCardOnStartup() {
        var state by mutableStateOf(
            seededModeState().copy(
                selectedMode = HomeFeedMode.Favorites,
                selectedItem = null,
                selectedItemKey = null,
            ).updateMode(HomeFeedMode.Favorites) {
                it.copy(items = emptyList(), contentState = HomeModeContentState.Loading)
            },
        )
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onModeSelected = { mode -> state = state.copy(selectedMode = mode) },
                        onItemFocused = { focusedKey ->
                            state = state.copy(
                                selectedItemKey = focusedKey,
                                selectedItem = state.favoriteItems.find {
                                    it.detailsUrl ==
                                        focusedKey
                                },
                            )
                        },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("home-mode-toggle")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            state = seededModeState().copy(
                selectedMode = HomeFeedMode.Favorites,
                selectedItem = seededModeState().favoriteItems.first(),
                selectedItemKey = FAVORITE_DETAILS_URL,
            )
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching {
                composeRule.onNodeWithTag(
                    posterTag(HOME_RAIL_FAVORITES, FAVORITE_DETAILS_URL),
                ).assertIsFocused()
                true
            }.getOrDefault(false)
        }

        composeRule.onNodeWithTag(
            posterTag(HOME_RAIL_FAVORITES, FAVORITE_DETAILS_URL),
        ).assertIsFocused()
    }

    @Test
    fun movingRightFromModeToggle_returnsToContent_withoutSnappingToMenuAction() {
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededModeState().copy(
                        selectedMode = HomeFeedMode.Favorites,
                        selectedItem = seededModeState().favoriteItems.first(),
                        selectedItemKey = FAVORITE_DETAILS_URL,
                    ),
                    savedAppUpdate = SavedAppUpdate(
                        latestVersion = "0.2.0",
                        apkUrl = "https://example.test/app.apk",
                    ),
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching {
                composeRule.onNodeWithTag(
                    posterTag(HOME_RAIL_FAVORITES, FAVORITE_DETAILS_URL),
                ).assertIsFocused()
                true
            }.getOrDefault(false)
        }

        composeRule.onNodeWithTag(
            posterTag(HOME_RAIL_FAVORITES, FAVORITE_DETAILS_URL),
        ).performKeyInput {
            keyDown(Key.Back)
            keyUp(Key.Back)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home-mode-toggle").assertIsFocused()

        composeRule.onNodeWithTag("home-mode-toggle").performKeyInput {
            keyDown(Key.DirectionRight)
            keyUp(Key.DirectionRight)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(
            posterTag(HOME_RAIL_FAVORITES, FAVORITE_DETAILS_URL),
        ).assertIsFocused()
    }

    @Test
    fun favoritesContentArrival_doesNotStealFocusFromSettings_afterHeaderNavigation() {
        var state by mutableStateOf(
            seededModeState().copy(
                selectedMode = HomeFeedMode.Favorites,
                selectedItem = null,
                selectedItemKey = null,
            ).updateMode(HomeFeedMode.Favorites) {
                it.copy(items = emptyList(), contentState = HomeModeContentState.Loading)
            },
        )

        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onModeSelected = { mode -> state = state.copy(selectedMode = mode) },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("home-mode-toggle")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home-mode-toggle").assertIsFocused()

        composeRule.onNodeWithTag("home-mode-toggle").performKeyInput {
            repeat(4) {
                keyDown(Key.DirectionDown)
                keyUp(Key.DirectionDown)
            }
        }
        composeRule.onNodeWithTag("home-action-filters").assertIsFocused().performKeyInput {
            keyDown(Key.DirectionDown)
            keyUp(Key.DirectionDown)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home-action-settings").assertIsFocused()

        composeRule.runOnIdle {
            state = seededModeState().copy(
                selectedMode = HomeFeedMode.Favorites,
                selectedItem = seededModeState().favoriteItems.first(),
                selectedItemKey = FAVORITE_DETAILS_URL,
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("home-action-settings").assertIsFocused()
    }
}

private const val FIRST_DETAILS_URL =
    "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
private const val SECOND_DETAILS_URL = "https://www.lostfilm.today/movies/Irreversible"
private const val FAVORITE_DETAILS_URL =
    "https://www.lostfilm.today/series/favorites/season_4/episode_7/"

private fun seededState(): HomeUiState {
    val first = ReleaseSummary(
        id = FIRST_DETAILS_URL,
        kind = ReleaseKind.SERIES,
        titleRu = "9-1-1",
        episodeTitleRu = "Маменькин сынок",
        seasonNumber = 9,
        episodeNumber = 13,
        releaseDateRu = "14.03.2026",
        posterUrl = "https://www.lostfilm.today/Static/Images/362/Posters/image_s9.jpg",
        detailsUrl = FIRST_DETAILS_URL,
        pageNumber = 1,
        positionInPage = 0,
        fetchedAt = 0L,
    )
    val second = ReleaseSummary(
        id = SECOND_DETAILS_URL,
        kind = ReleaseKind.MOVIE,
        titleRu = "Необратимость",
        episodeTitleRu = null,
        seasonNumber = null,
        episodeNumber = null,
        releaseDateRu = "13.03.2026",
        posterUrl = "https://www.lostfilm.today/Static/Images/1080/Posters/image.jpg",
        detailsUrl = SECOND_DETAILS_URL,
        pageNumber = 1,
        positionInPage = 1,
        fetchedAt = 0L,
    )

    return HomeUiState(
        items = listOf(first, second),
        allNewModeState = HomeModeContentState.Content(listOf(first, second)),
        selectedItem = first,
        selectedItemKey = first.detailsUrl,
        hasNextPage = true,
    )
}

private fun seededModeState(): HomeUiState {
    val first = ReleaseSummary(
        id = FIRST_DETAILS_URL,
        kind = ReleaseKind.SERIES,
        titleRu = "9-1-1",
        episodeTitleRu = "Маменькин сынок",
        seasonNumber = 9,
        episodeNumber = 13,
        releaseDateRu = "14.03.2026",
        posterUrl = "https://www.lostfilm.today/Static/Images/362/Posters/image_s9.jpg",
        detailsUrl = FIRST_DETAILS_URL,
        pageNumber = 1,
        positionInPage = 0,
        fetchedAt = 0L,
    )
    val favorite = ReleaseSummary(
        id = FAVORITE_DETAILS_URL,
        kind = ReleaseKind.SERIES,
        titleRu = "Любимчики",
        episodeTitleRu = "Новая серия",
        seasonNumber = 4,
        episodeNumber = 7,
        releaseDateRu = "14.03.2026",
        posterUrl = "https://www.lostfilm.today/Static/Images/777/Posters/favorites.jpg",
        detailsUrl = FAVORITE_DETAILS_URL,
        pageNumber = 1,
        positionInPage = 0,
        fetchedAt = 0L,
    )

    return HomeUiState(
        items = listOf(first),
        favoriteItems = listOf(favorite),
        rails = listOf(
            HomeContentRail(
                id = HOME_RAIL_ALL_NEW,
                titleRes = com.kraat.lostfilmnewtv.R.string.home_new_releases,
                items = listOf(first),
            ),
        ),
        selectedMode = HomeFeedMode.AllNew,
        availableModes = listOf(HomeFeedMode.AllNew, HomeFeedMode.Favorites),
        allNewModeState = HomeModeContentState.Content(listOf(first)),
        favoritesModeState = HomeModeContentState.Content(listOf(favorite)),
        selectedItem = first,
        selectedItemKey = first.detailsUrl,
        hasNextPage = false,
        isFavoritesRailVisible = true,
    )
}
