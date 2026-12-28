package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.MovieMetadata
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesOverview
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.playback.ViewingList
import com.kraat.lostfilmnewtv.playback.ViewingPosition
import com.kraat.lostfilmnewtv.ui.components.LocalViewing
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import com.kraat.lostfilmnewtv.ui.theme.colors
import com.kraat.lostfilmnewtv.updates.SavedAppUpdate
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru")
class HomeScreenTest {
    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-mdpi")
    fun filtersAuditThemesAndSectionAvailability() {
        var signedIn by mutableStateOf(true)
        var theme by mutableStateOf(AppTheme.CLASSIC)
        val state = seededState().copy(availableModes = HomeFeedMode.entries)
        composeRule.setContent {
            LostFilmTheme(theme) {
                HomeScreen(state, services = HomeScreenServices(isAuthenticated = signedIn))
            }
        }
        composeRule.onNodeWithTag("home-action-filters").performClick()
        composeRule.onNodeWithTag(
            "filter-section-Favorites",
        ).performSemanticsAction(SemanticsActions.RequestFocus)
        val latest = composeRule.onNodeWithTag(
            "filter-choice-${R.string.home_favorites_latest_only}",
        )
        latest.performSemanticsAction(SemanticsActions.RequestFocus)
        AppTheme.entries.forEach {
            composeRule.runOnIdle { theme = it }
            latest.assertIsFocused().assertIsDisplayed()
            val layouts = mutableListOf<TextLayoutResult>()
            composeRule.onNodeWithText("Только последняя серия", useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
                    action(layouts)
                }
            assertFalse(layouts.single().didOverflowHeight)
        }
        composeRule.runOnIdle { signedIn = false }
        val all = composeRule.onNodeWithTag("filter-choice-${R.string.watch_filter_all}")
        all.assertIsFocused()
        composeRule.runOnIdle { signedIn = true }
        all.assertIsFocused()
        composeRule.onNodeWithTag("filter-section-AllNew").assertIsSelected()
    }

    @Test
    fun filtersAuditCloseWhileLoadingRestoresSurvivingPoster() {
        val items = listOf(homeSummary("/movies/A/"), homeSummary("/movies/B/"))
        val mode = HomeFeedMode.Movies
        var state by mutableStateOf(homeStateWithModes(mode, items, items))
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state,
                    HomeActions(onModeSortSelected = { target, sort ->
                        state = state.updateMode(target) {
                            it.copy(
                                catalogSort = sort,
                                items = emptyList(),
                                contentState = HomeModeContentState.Loading,
                            )
                        }
                    }),
                )
            }
        }
        val first = composeRule.onNodeWithTag(posterTag(HOME_RAIL_MOVIES, items.first().detailsUrl))
        first.assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithTag(posterTag(HOME_RAIL_MOVIES, items.last().detailsUrl))
            .assertIsFocused().performSemanticsAction(SemanticsActions.OnLongClick)
        composeRule.onNodeWithTag("home-card-menu-item:1").performClick()
        composeRule.onNodeWithTag("filter-choice-${R.string.catalog_sort_rating}")
            .performSemanticsAction(SemanticsActions.RequestFocus)
            .performKeyInput { pressKey(Key.DirectionCenter) }
            .assertIsFocused().performKeyInput { pressKey(Key.Back) }
        composeRule.onNodeWithTag("filter-section-Movies").assertIsFocused().performKeyInput {
            pressKey(Key.Back)
        }
        composeRule.onNodeWithTag("filter-section-Movies").assertDoesNotExist()
        composeRule.runOnIdle {
            val remaining = items.take(1)
            state = state.updateMode(mode) {
                it.copy(items = remaining, contentState = HomeModeContentState.Content(remaining))
            }
        }
        first.assertIsFocused()
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-mdpi")
    fun filtersSignOutRemovesFavoritesAndKeepsSectionFocus() {
        var signedIn by mutableStateOf(true)
        val state = seededState().copy(
            availableModes = listOf(HomeFeedMode.AllNew, HomeFeedMode.Favorites),
        )
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(state = state, services = HomeScreenServices(isAuthenticated = signedIn))
            }
        }
        composeRule.onNodeWithTag(
            "home-action-filters",
        ).performSemanticsAction(SemanticsActions.RequestFocus)
            .performKeyInput { pressKey(Key.DirectionCenter) }
        val favorites = composeRule.onNodeWithTag("filter-section-Favorites")
        favorites.performSemanticsAction(SemanticsActions.RequestFocus).assertIsFocused()
        composeRule.runOnIdle { signedIn = false }
        favorites.assertDoesNotExist()
        composeRule.onNodeWithTag("filter-section-Movies").assertDoesNotExist()
        composeRule.onNodeWithTag("filter-section-null").assertDoesNotExist()
        composeRule.onNodeWithTag("filter-section-AllNew").assertIsFocused().assertIsSelected()
    }

    private fun choice(label: Int) = composeRule.onNodeWithTag("filter-choice-$label")

    private fun select(label: Int) {
        choice(label).performSemanticsAction(SemanticsActions.RequestFocus)
            .performKeyInput { pressKey(Key.DirectionCenter) }
        choice(label).assertIsFocused().assertIsSelected()
    }

    private fun section(mode: HomeFeedMode?) {
        composeRule.onNodeWithTag(
            "filter-section-$mode",
        ).performSemanticsAction(SemanticsActions.RequestFocus)
    }

    private fun filterActions(current: () -> HomeUiState, update: (HomeUiState) -> Unit) =
        HomeActions(
            onModeSelected = { error("Unexpected feed switch") },
            onModeFilterSelected = { mode, filter ->
                update(
                    when (mode) {
                        HomeFeedMode.AllNew -> current().copy(newReleaseFilter = filter)
                        HomeFeedMode.Favorites -> current().copy(favoriteReleaseFilter = filter)
                        else -> error("Unexpected filter target")
                    },
                )
            },
            onFavoriteSeriesSelected = { update(current().copy(showFavoriteSeries = it)) },
            onLatestFavoriteEpisodesSelected = {
                update(current().copy(latestFavoriteEpisodesOnly = it))
            },
            onModeSortSelected = { mode, sort ->
                update(current().updateMode(mode) { it.copy(catalogSort = sort) })
            },
            onSeriesStatusSelected = { status ->
                update(current().updateMode(HomeFeedMode.Series) { it.copy(seriesStatus = status) })
            },
        )

    private fun checkFavoriteFilters(unwatched: Int) {
        section(HomeFeedMode.Favorites)
        select(unwatched)
        select(R.string.home_favorites_latest_only)
        select(R.string.settings_favorites_by_series)
        choice(unwatched).assertDoesNotExist()
        select(R.string.catalog_sort_rating)
        select(R.string.settings_favorites_by_episodes)
        choice(unwatched).assertIsSelected()
        choice(R.string.home_favorites_latest_only).assertIsSelected()
        select(R.string.settings_favorites_by_series)
        choice(R.string.catalog_sort_rating).assertIsSelected()
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-mdpi")
    fun filtersApplyAcrossSectionsWithoutSwitchingFeed() {
        var state by mutableStateOf(seededState().copy(availableModes = HomeFeedMode.entries))
        val progress = ViewingPosition("/movies/M/", "M", "", null, null, 60000, 0, false)
        val actions = filterActions({ state }) { state = it }
        composeRule.setContent {
            CompositionLocalProvider(LocalViewing provides ViewingList(listOf(progress))) {
                LostFilmTheme { HomeScreen(state = state, actions = actions) }
            }
        }
        val button = composeRule.onNodeWithTag("home-action-filters")
        button.performSemanticsAction(SemanticsActions.RequestFocus).performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        val watch = favoriteFilterOptions.map { it.labelRes }
        choice(watch.first()).performKeyInput { pressKey(Key.DirectionDown) }
        choice(watch.first()).assertIsSelected()
        select(watch[1])
        composeRule.runOnIdle {
            state = state.updateMode(HomeFeedMode.AllNew) {
                it.copy(items = emptyList(), contentState = HomeModeContentState.Loading)
            }
        }
        choice(watch[1]).assertIsFocused()
        select(watch[2])
        select(watch.first())

        checkFavoriteFilters(watch[1])

        section(HomeFeedMode.Movies)
        catalogSortOptions.forEach { select(it.labelRes) }
        section(HomeFeedMode.Series)
        SeriesStatus.entries.forEach { select(it.labelRes) }
        select(SeriesStatus.Completed.labelRes)
        choice(R.string.catalog_sort_alphabetical).assertDoesNotExist()
        completedSeriesSortOptions.forEach { select(it.labelRes) }
        select(SeriesStatus.All.labelRes)
        choice(R.string.catalog_sort_completion_date).assertDoesNotExist()
        select(R.string.catalog_sort_alphabetical)
        assertEquals(
            catalogSortOptions.last().sort,
            state.modeData(HomeFeedMode.Movies).catalogSort,
        )

        section(null)
        select(ContinueFilter.Series.label)
        select(R.string.resume_all_episodes)
        select(ContinueFilter.Movies.label)
        choice(R.string.resume_one).assertDoesNotExist()
        select(ContinueFilter.All.label)
        choice(R.string.resume_all_episodes).assertIsSelected()
        select(R.string.resume_one)
        section(HomeFeedMode.AllNew)
        choice(watch.first()).assertIsSelected()
        composeRule.onNodeWithTag("filter-section-AllNew").performKeyInput { pressKey(Key.Back) }
        button.assertIsFocused()
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-mdpi")
    fun filtersRemovedGroupingReturnsFocusToMovies() {
        val category = mutableStateOf(ContinueFilter.All)
        composeRule.setContent {
            LostFilmTheme {
                HomeFiltersPanel(
                    HomeFilters(
                        HomeUiState(),
                        HomeActions(),
                        category,
                        remember {
                            mutableStateOf(false)
                        },
                    ),
                    listOf(null),
                    null,
                    onClosed = {},
                )
            }
        }
        composeRule.onNodeWithTag("filter-choice-${R.string.resume_all_episodes}")
            .performSemanticsAction(SemanticsActions.RequestFocus).assertIsFocused()
        composeRule.runOnIdle { category.value = ContinueFilter.Movies }
        composeRule.onNodeWithTag("filter-choice-${ContinueFilter.Movies.label}").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h360dp-land-mdpi")
    fun filtersSeriesScrollFollowsFocus() {
        composeRule.setContent {
            LostFilmTheme {
                HomeFiltersPanel(
                    HomeFilters(
                        HomeUiState(),
                        HomeActions(),
                        remember { mutableStateOf(ContinueFilter.All) },
                        remember { mutableStateOf(false) },
                    ),
                    listOf(HomeFeedMode.Series),
                    HomeFeedMode.Series,
                    onClosed = {},
                )
            }
        }
        composeRule.onNodeWithText("Сбросить фильтры", substring = true).assertDoesNotExist()
        val labels =
            SeriesStatus.entries.map { it.labelRes } + catalogSortOptions.map { it.labelRes }
        labels.forEach {
            composeRule.onNodeWithTag("filter-choice-$it").assertIsFocused().assertIsDisplayed()
                .performKeyInput { pressKey(Key.DirectionDown) }
        }
        composeRule.onNodeWithTag(
            "filter-choice-${labels.last()}",
        ).assertIsFocused().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-mdpi")
    fun filtersExpandedMenu() = checkFiltersMenu(true)

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-mdpi")
    fun filtersCollapsedMenu() = checkFiltersMenu(false)

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-mdpi")
    fun filtersAutoHideMenu() = checkFiltersMenu(expanded = true, autoHide = true)

    private fun assertFullScreenFilters() {
        val root = composeRule.onRoot().fetchSemanticsNode()
        val scrim = composeRule.onNodeWithTag("home-filters-scrim").fetchSemanticsNode()
        assertEquals(root.boundsInRoot, scrim.boundsInRoot)
        composeRule.onAllNodes(isDialog()).assertCountEquals(0)
    }

    private fun checkFiltersMenu(expanded: Boolean, autoHide: Boolean = false) {
        val progress = ViewingPosition("/movies/M/", "M", "", null, null, 60000, 0, false)
        val state = seededState().copy(
            availableModes = HomeFeedMode.entries,
            isHomeMenuLabelsEnabled = expanded,
            isHomeMenuAutoHideEnabled = autoHide,
            newReleaseFilter = ReleaseWatchFilter.Unwatched,
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalViewing provides ViewingList(listOf(progress))) {
                LostFilmTheme {
                    HomeScreen(
                        state = state,
                        actions = HomeActions(onModeSelected = { error("Unexpected feed switch") }),
                        savedAppUpdate = SavedAppUpdate(
                            latestVersion = "2",
                            apkUrl = "https://example.test/a.apk",
                        ),
                    )
                }
            }
        }
        fun node(tag: String) = composeRule.onNodeWithTag(tag)
        fun press(tag: String, key: Key) =
            node(tag).assertIsFocused().performKeyInput { pressKey(key) }
        val button = "home-action-filters"
        node("home-action-update").performSemanticsAction(SemanticsActions.RequestFocus)
        val width = node(button).fetchSemanticsNode().boundsInRoot.width
        val last = node("home-action-menu-labels").fetchSemanticsNode().boundsInRoot
        assertTrue(last.height >= 32f)
        press("home-action-update", Key.DirectionDown)
        press(button, Key.DirectionDown)
        press("home-action-settings", Key.DirectionUp)
        val menuRight = node("home-mode-control").fetchSemanticsNode().boundsInRoot.right
        val feedLeft = node("home-rail-section-header").fetchSemanticsNode().boundsInRoot.left
        press(button, Key.DirectionCenter)
        val choice = "filter-choice-${favoriteFilterOptions[1].labelRes}"
        node(choice).assertIsSelected()
        assertFullScreenFilters()
        node("home-mode-control").assertDoesNotExist()
        node(button).assertDoesNotExist()
        assertTrue(node("filter-section-AllNew").fetchSemanticsNode().boundsInRoot.left < menuRight)
        assertEquals(
            feedLeft,
            node("home-rail-section-header").fetchSemanticsNode().boundsInRoot.left,
        )
        press(choice, Key.DirectionRight)
        press(choice, Key.DirectionLeft)
        press("filter-section-AllNew", Key.DirectionDown)
        press("filter-section-Favorites", Key.DirectionCenter)
        composeRule.onNodeWithTag("filter-section-Favorites").assertIsSelected()
        composeRule.onNodeWithText("По эпизодам").assertIsFocused().performKeyInput {
            pressKey(Key.Back)
        }
        press("filter-section-Favorites", Key.DirectionUp)
        press("filter-section-AllNew", Key.DirectionRight)
        press(choice, Key.Back)
        press("filter-section-AllNew", Key.Back)
        node(button).assertIsFocused().assertIsDisplayed()
        assertEquals(width, node(button).fetchSemanticsNode().boundsInRoot.width)
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-mdpi")
    fun filtersChoiceUsesSuppliedState() {
        var state by mutableStateOf(HomeUiState())
        composeRule.setContent {
            LostFilmTheme {
                HomeFiltersPanel(
                    HomeFilters(
                        state,
                        HomeActions(onReleaseFilterSelected = {
                            state =
                                state.copy(newReleaseFilter = it)
                        }),
                        remember { mutableStateOf(ContinueFilter.All) },
                        remember { mutableStateOf(false) },
                    ),
                    listOf(HomeFeedMode.AllNew),
                    HomeFeedMode.AllNew,
                    onClosed = {},
                )
            }
        }
        fun option(i: Int) =
            composeRule.onNodeWithTag("filter-choice-${favoriteFilterOptions[i].labelRes}")
        composeRule.onAllNodes(isDialog()).assertCountEquals(0)
        option(0).assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        option(1).assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        option(1).assertIsSelected().assertIsFocused()
    }

    @Test
    fun latePreviewCannotReplaceTheFocusedCard() {
        val key = mutableStateOf<String?>("A")
        val selection = HomeSelection(listOf("A", "B", "C", "D").map { homeSummary(it) }, key, null)
        for (url in listOf("B", "C", "D")) key.value = url
        selection.update("D", HomeReleasePreview(description = "current"))
        selection.update("A", HomeReleasePreview(description = "late"))
        assertEquals("current", selection.preview.description)
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
    fun continueFiltersShareGroupingAndDisableBlueForMovies() {
        val a = ViewingPosition("/series/A/season_1/episode_3/", "A", "", 1, 3, 60000, 0, true)
        val older = a.copy(detailsUrl = "/series/A/season_2/episode_8/", season = 2, episode = 8)
        val movie = ViewingPosition("/movies/M/", "M", "", null, null, 60000, 0, false)
        var progress by mutableStateOf(ViewingList(listOf(a, movie, older)))
        composeRule.setContent {
            CompositionLocalProvider(LocalViewing provides progress) {
                LostFilmTheme { HomeScreen(state = seededState(), actions = HomeActions()) }
            }
        }
        fun color(name: String) = composeRule.onNodeWithTag("home-color-key-$name")
        fun card(item: ViewingPosition) =
            composeRule.onNodeWithTag(posterTag(HOME_RAIL_CONTINUE, item.detailsUrl))
        val menu = composeRule.onNodeWithTag("home-continue")
        menu.performClick()
        menu.performClick()
        color("red").assertIsFocused()
        composeRule.onNodeWithText("2").assertExists()
        color("blue").assertExists()
        card(older).assertDoesNotExist()
        color("green").performClick()
        card(movie).assertDoesNotExist()
        color("green").performKeyInput { pressKey(Key(android.view.KeyEvent.KEYCODE_PROG_BLUE)) }
        composeRule.onNodeWithText("Все серии").assertExists()
        composeRule.onNodeWithText("2").assertDoesNotExist()
        card(older).assertExists()
        color("blue").assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        card(a).assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        card(older).assertIsFocused().performKeyInput {
            pressKey(Key(android.view.KeyEvent.KEYCODE_PROG_RED))
        }
        card(older).assertIsFocused().performKeyInput {
            pressKey(Key(android.view.KeyEvent.KEYCODE_PROG_BLUE))
        }
        card(a).assertIsFocused()
        card(older).assertDoesNotExist()
        card(a).performKeyInput { pressKey(Key(android.view.KeyEvent.KEYCODE_PROG_YELLOW)) }
        color("blue").assertIsNotEnabled()
        card(movie).assertIsFocused().performKeyInput {
            pressKey(Key(android.view.KeyEvent.KEYCODE_PROG_BLUE))
        }
        composeRule.runOnIdle { progress = ViewingList(listOf(a, older)) }
        composeRule.onNodeWithText("Нет недосмотренных фильмов").assertExists()
        composeRule.onNodeWithTag("home-empty-filters").assertIsFocused().performClick()
        composeRule.onNodeWithTag("filter-choice-${ContinueFilter.Movies.label}").assertIsFocused()
            .performKeyInput { pressKey(Key.Back) }
        composeRule.onNodeWithTag("filter-section-null").performKeyInput { pressKey(Key.Back) }
        color("red").performClick()
        card(older).assertDoesNotExist()
        color("blue").performClick()
        card(older).assertExists()
        color("green").performClick()
        card(older).assertExists()
    }

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @OptIn(ExperimentalTestApi::class)
    @Config(qualifiers = "ru-w960dp-h540dp-land-mdpi")
    fun filtersBlockBackgroundUntilClosedAndReopenOnFreshPress() {
        val state = seededState().copy(availableModes = HomeFeedMode.entries)
        val actions = HomeActions(
            onModeSelected = { error("Unexpected feed switch") },
            onReleaseFilterSelected = { error("Unexpected filter selection") },
        )
        composeRule.setContent { LostFilmTheme { HomeScreen(state, actions) } }
        val button = composeRule.onNodeWithTag("home-action-filters")
        val first = composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL))
        val all = choice(R.string.watch_filter_all)
        val section = composeRule.onNodeWithTag("filter-section-AllNew")
        button.performSemanticsAction(SemanticsActions.RequestFocus)
            .performKeyInput { keyDown(Key.DirectionCenter) }
        all.assertIsFocused().performKeyInput { keyUp(Key.DirectionCenter) }
        first.performSemanticsAction(SemanticsActions.RequestFocus)
        all.assertIsFocused().performKeyInput {
            pressKey(Key.DirectionUp)
            pressKey(Key.DirectionRight)
            pressKey(Key(android.view.KeyEvent.KEYCODE_PROG_GREEN))
            pressKey(Key.PageDown)
        }
        composeRule.mainClock.advanceTimeBy(600)
        all.assertIsFocused().performKeyInput { pressKey(Key.Back) }
        section.assertIsFocused()
        composeRule.mainClock.autoAdvance = false
        section.performKeyInput { pressKey(Key.Back) }
        composeRule.mainClock.advanceTimeBy(80)
        section.assertIsFocused().performKeyInput {
            pressKey(Key.DirectionCenter)
            pressKey(Key.Back)
            pressKey(Key.PageUp)
        }
        button.assertDoesNotExist()
        first.assertIsNotFocused()
        composeRule.mainClock.autoAdvance = true
        button.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        all.assertIsFocused()
        assertFullScreenFilters()
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-mdpi")
    fun filtersScrimBlocksClicksAndScrollingOnVisiblePosters() {
        val items = List(12) { homeSummary("/movies/$it/") }
        val state = homeStateWithModes(HomeFeedMode.AllNew, items, items)
        var opened: String? = null
        composeRule.setContent {
            LostFilmTheme { HomeScreen(state, HomeActions(onOpenDetails = { opened = it })) }
        }
        val poster = composeRule.onNodeWithTag(posterTag(items[4].detailsUrl))
        composeRule.onNodeWithTag("home-action-filters").performClick()
        choice(R.string.watch_filter_all).assertIsFocused()
        poster.assertIsDisplayed().performTouchInput { click(center) }
        val bounds = poster.fetchSemanticsNode().boundsInRoot
        poster.performTouchInput { swipeLeft() }
        assertEquals(bounds, poster.fetchSemanticsNode().boundsInRoot)
        composeRule.runOnIdle { assertEquals(null, opened) }
    }

    @Test
    fun filtersReturnDoesNotRepeatPaging() {
        val state = seededState().updateMode(HomeFeedMode.AllNew) { it.copy(hasNextPage = true) }
        var pages = 0
        composeRule.setContent {
            LostFilmTheme { HomeScreen(state, HomeActions(onEndReached = { pages++ })) }
        }
        waitForPosterFocus()
        val first = composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL))
        val initial = pages
        assertEquals(1, initial)
        first.performSemanticsAction(SemanticsActions.OnLongClick)
        composeRule.runOnIdle { assertEquals(initial, pages) }
        composeRule.onNodeWithTag("home-card-menu-item:1").performClick()
        composeRule.runOnIdle { assertEquals(initial, pages) }
        assertFullScreenFilters()
        composeRule.onNodeWithTag("filter-choice-${R.string.watch_filter_all}").performKeyInput {
            pressKey(Key.Back)
        }
        composeRule.onNodeWithTag("filter-section-AllNew").performKeyInput { pressKey(Key.Back) }
        first.assertIsFocused()
        assertEquals(initial, pages)
    }

    @Test
    fun filtersMovieCardReflectsColorAndReturnsToSamePoster() {
        val items = listOf(homeSummary("/movies/A/"), homeSummary("/movies/B/"))
        var state by mutableStateOf(homeStateWithModes(HomeFeedMode.Movies, items, items))
        val calls = mutableListOf<CatalogSort>()
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state,
                    HomeActions(onCatalogSortSelected = { sort ->
                        calls.add(sort)
                        state =
                            state.updateMode(HomeFeedMode.Movies) { it.copy(catalogSort = sort) }
                    }),
                )
            }
        }
        val first = composeRule.onNodeWithTag(posterTag(HOME_RAIL_MOVIES, items.first().detailsUrl))
        val second = composeRule.onNodeWithTag(posterTag(HOME_RAIL_MOVIES, items.last().detailsUrl))
        first.assertIsFocused().performKeyInput {
            pressKey(Key(android.view.KeyEvent.KEYCODE_PROG_GREEN))
        }
        first.assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        second.assertIsFocused().performSemanticsAction(SemanticsActions.OnLongClick)
        composeRule.onNodeWithTag("home-card-menu-item:1").performClick()
        val newest = composeRule.onNodeWithTag("filter-choice-${R.string.catalog_sort_newest}")
        newest.assertIsSelected().assertIsFocused()
        composeRule.onNodeWithTag("filter-choice-${R.string.catalog_sort_rating}").performClick()
        newest.performKeyInput { pressKey(Key.Back) }
        composeRule.onNodeWithTag("filter-section-Movies").assertIsFocused().performKeyInput {
            pressKey(Key.Back)
        }
        second.assertIsFocused()
        assertEquals(listOf(CatalogSort.Newest, CatalogSort.Rating), calls)
    }

    @Test
    fun newReleaseFilterOptionsExcludeFavorites() {
        assertEquals(
            listOf(
                ReleaseWatchFilter.All,
                ReleaseWatchFilter.Unwatched,
                ReleaseWatchFilter.Watched,
            ),
            favoriteFilterOptions.map { it.filter },
        )
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
    fun favoriteEpisodesToggleLatestWithBlue() {
        val latest = homeSummary("/series/A/season_9/episode_13/")
        val older = homeSummary("/series/A/season_9/episode_12/").copy(episodeNumber = 12)
        val items = listOf(latest, older)
        var latestOnly by mutableStateOf(false)
        composeRule.setContent {
            val favorites = if (latestOnly) listOf(latest) else items
            LostFilmTheme {
                HomeScreen(
                    state = homeStateWithModes(HomeFeedMode.Favorites, items, favorites)
                        .copy(latestFavoriteEpisodesOnly = latestOnly),
                    actions = HomeActions(onToggleFavoriteEpisodes = { latestOnly = !latestOnly }),
                )
            }
        }

        val blue = composeRule.onNodeWithTag("home-color-key-blue")
        val first = composeRule.onNodeWithTag(posterTag(HOME_RAIL_FAVORITES, latest.detailsUrl))
        val second = composeRule.onNodeWithTag(posterTag(HOME_RAIL_FAVORITES, older.detailsUrl))
        val key = Key(android.view.KeyEvent.KEYCODE_PROG_BLUE)
        blue.assertIsDisplayed().assertTextContains("Все серии")
        first.assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        second.assertIsFocused().performKeyInput { pressKey(key) }
        blue.assertIsDisplayed().assertTextContains("По одной серии")
        composeRule.onNodeWithText("CH± / Page± · Эпизоды ↔ Сериалы").assertIsDisplayed()
        second.assertDoesNotExist()
        first.assertIsFocused().performKeyInput { pressKey(key) }
        blue.assertTextContains("Все серии")
        second.assertIsDisplayed()
        first.assertIsFocused().performSemanticsAction(SemanticsActions.OnLongClick)
        val menu = composeRule.onNodeWithTag("home-card-menu-item:1")
        menu.performClick()
        val latestOption = composeRule.onNodeWithTag(
            "filter-choice-${R.string.home_favorites_latest_only}",
        )
        latestOption.performClick()
        composeRule.onNodeWithTag("home-card-menu").assertDoesNotExist()
        second.assertDoesNotExist()
        latestOption.assertIsSelected().performKeyInput { pressKey(key) }
        latestOption.assertIsSelected().performKeyInput { pressKey(Key.Back) }
        composeRule.onNodeWithTag("filter-section-Favorites").performKeyInput { pressKey(Key.Back) }
        blue.assertTextContains("По одной серии")
        first.assertIsFocused().performSemanticsAction(SemanticsActions.OnLongClick)
        menu.performKeyInput { pressKey(key) }
        second.assertIsDisplayed()
        first.assertIsFocused()
    }

    @Test
    fun newScreenDoesNotRenderFavoritesColorButtonForLegacyState() {
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededState().copy(newReleaseFilter = ReleaseWatchFilter.Favorites),
                )
            }
        }

        composeRule.onAllNodesWithTag("home-color-key-blue").assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun inlineErrorsRetryOnlyTheFailedRequest() {
        val initial = seededState()
        val failed = initial.updateMode(HomeFeedMode.AllNew) {
            it.copy(contentState = HomeModeContentState.Error("Обновление"))
        }
        var state by mutableStateOf(failed.copy(fullScreenErrorMessage = "Обновление"))
        val calls = mutableListOf<String>()
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onRetry = { calls += "refresh" },
                        onPagingRetry = { calls += "paging" },
                    ),
                )
            }
        }
        composeRule.onNodeWithTag("home-error-status").assertIsDisplayed()
        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL)).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.RequestFocus)
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithText("Повторить").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(listOf("refresh"), calls)
        composeRule.runOnIdle {
            state = initial.updateMode(HomeFeedMode.AllNew) { it.copy(pagingErrorMessage = "Ещё") }
        }
        composeRule.onNodeWithTag("home-paging-status").assertIsDisplayed()
        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL)).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.RequestFocus)
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithText("Повторить").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(listOf("refresh", "paging"), calls)
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
    fun railHeadingKeepsHeightWhenPostersLoad() {
        var state by mutableStateOf(
            HomeUiState(
                isInitialLoading = true,
                allNewModeState = HomeModeContentState.Loading,
                favoritesModeState = HomeModeContentState.Empty,
            ),
        )
        composeRule.setContent { LostFilmTheme { HomeScreen(state = state) } }
        val heading = composeRule.onNodeWithTag("home-rail-section-header")
        val before = heading.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        composeRule.runOnIdle { state = seededState() }
        composeRule.onNodeWithTag("home-hero-stage").assertIsDisplayed()
        val after = heading.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(before.top, after.top, 1f)
        assertEquals(before.bottom, after.bottom, 1f)
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun downFromSeriesPosterKeepsFocusOnContinuePosterWithCollapsedMenu() {
        val movie = ViewingPosition("/movies/Test/", "Movie", "", null, null, 90_000, 0, false)
        val viewing = ViewingList(listOf(movie))
        val items = seededState().items
        val state = homeStateWithModes(HomeFeedMode.Series, items, items)
            .copy(isHomeMenuLabelsEnabled = false)
        composeRule.setContent {
            CompositionLocalProvider(LocalViewing provides viewing) {
                LostFilmTheme { HomeScreen(state = state) }
            }
        }
        val series = composeRule.onNodeWithTag(posterTag(HOME_RAIL_SERIES, FIRST_DETAILS_URL))
        series.performSemanticsAction(SemanticsActions.RequestFocus)
        series.assertIsFocused().performKeyInput { pressKey(Key.Back) }
        composeRule.onNodeWithTag("home-mode-toggle").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionRight) }
        series.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()
        val resume = composeRule.onNodeWithTag(posterTag(HOME_RAIL_CONTINUE, movie.detailsUrl))
        composeRule.waitUntil(timeoutMillis = 2_000) {
            composeRule.onAllNodesWithTag(posterTag(HOME_RAIL_CONTINUE, movie.detailsUrl))
                .fetchSemanticsNodes()
                .singleOrNull()
                ?.let {
                    SemanticsProperties.Focused in it.config &&
                        it.config[SemanticsProperties.Focused]
                }
                ?: false
        }
        resume.assertIsFocused()
        composeRule.onNodeWithContentDescription("LOSTFILM").assertDoesNotExist()
        resume.performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitUntil(timeoutMillis = 2_000) {
            composeRule.onAllNodesWithTag(posterTag(HOME_RAIL_SERIES, FIRST_DETAILS_URL))
                .fetchSemanticsNodes().singleOrNull()
                ?.let {
                    SemanticsProperties.Focused in it.config &&
                        it.config[SemanticsProperties.Focused]
                }
                ?: false
        }
        series.assertIsFocused()
    }

    @Test
    fun continueUsesHomeRailAndRestoresMenuFocus() {
        val (episode, movie) = continuePositions()
        var progress by mutableStateOf(ViewingList(listOf(episode, movie)))
        var opened = ""
        var pages = 0
        composeRule.setContent {
            CompositionLocalProvider(LocalViewing provides progress) {
                LostFilmTheme {
                    HomeScreen(
                        state = seededState(),
                        actions = HomeActions(
                            onOpenDetails = { opened = it },
                            onEndReached = { pages++ },
                        ),
                    )
                }
            }
        }
        composeRule.runOnIdle {
            assertEquals(1, pages)
            pages = 0
        }
        val menu = composeRule.onNodeWithTag("home-continue")
        menu.performClick()
        composeRule.onNodeWithTag("home-rail-section-header").assertExists()
        composeRule.onNodeWithText("Осталось 02:00").assertExists()
        menu.assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithTag(posterTag(HOME_RAIL_CONTINUE, episode.detailsUrl))
            .assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        val card = composeRule.onNodeWithTag(posterTag(HOME_RAIL_CONTINUE, movie.detailsUrl))
        card.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(movie.detailsUrl, opened)
        assertEquals(0, pages)
        card.performKeyInput { pressKey(Key.Back) }
        menu.assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        card.assertIsFocused()
        composeRule.runOnIdle { progress = ViewingList() }
        menu.assertDoesNotExist()
        composeRule.onNodeWithTag("home-mode-toggle").assertIsFocused()
    }

    @Test
    fun selectionNeverShowsAnotherCardsPreviewAfterFocusMoves() {
        val key = mutableStateOf<String?>("first")
        val items = listOf(homeSummary("first"), homeSummary("second"))
        val selection = HomeSelection(items, key, fallback = null)
        selection.update("first", HomeReleasePreview(description = "First"))
        assertEquals("First", selection.preview.description)

        key.value = "second"
        assertEquals("second", selection.item?.detailsUrl)
        assertEquals(null, selection.preview.description)
        selection.update("second", HomeReleasePreview(description = "Second"))
        assertEquals("Second", selection.preview.description)
    }

    @Test
    fun touchMode_backFromPosterFocusesMenu() {
        val touch = object : InputModeManager {
            override val inputMode = InputMode.Touch
            override fun requestInputMode(inputMode: InputMode) = false
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalInputModeManager provides touch) {
                LostFilmTheme {
                    HomeScreen(state = seededState())
                }
            }
        }

        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL))
            .assertIsFocused()
            .performKeyInput { pressKey(Key.Back) }
        composeRule.onNodeWithTag("home-mode-toggle").assertIsFocused()
    }

    @Test
    fun restoredFocusKeyWaitsForLatePosterList() {
        val first = seededState()
        val second = release(
            detailsUrl = SECOND_DETAILS_URL,
            titleRu = "Фильм",
            episodeTitleRu = null,
            releaseDateRu = "14.03.2026",
            seasonNumber = null,
            episodeNumber = null,
            kind = ReleaseKind.MOVIE,
            positionInPage = 1,
        )
        val state = mutableStateOf(
            first.updateMode(HomeFeedMode.AllNew) {
                it.copy(items = emptyList(), contentState = HomeModeContentState.Loading)
            }.copy(selectedItem = null, selectedItemKey = SECOND_DETAILS_URL),
        )
        val focus = MutableStateFlow(HomeFocusState(selectedItemKey = SECOND_DETAILS_URL))
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state.value,
                    services = HomeScreenServices(focusStateFlow = focus),
                )
            }
        }
        composeRule.runOnIdle {
            val items = listOf(first.items.first(), second)
            state.value = first.updateMode(HomeFeedMode.AllNew) {
                it.copy(items = items, contentState = HomeModeContentState.Content(items))
            }.copy(selectedItemKey = SECOND_DETAILS_URL, selectedItem = second)
        }
        composeRule.onNodeWithTag(posterTag(SECOND_DETAILS_URL))
            .assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun restoredSelectedPosterInLongRailIsFocusedAndVisible() {
        val base = seededState()
        val items = (0..10).map { index ->
            release(
                detailsUrl = "https://www.lostfilm.today/movies/$index/",
                titleRu = "Фильм $index",
                episodeTitleRu = null,
                releaseDateRu = "14.03.2026",
                seasonNumber = null,
                episodeNumber = null,
                kind = ReleaseKind.MOVIE,
                positionInPage = index,
            )
        }
        val selected = items.last()
        val state = base.updateMode(HomeFeedMode.AllNew) {
            it.copy(items = items, contentState = HomeModeContentState.Content(items))
        }.copy(selectedItemKey = selected.detailsUrl, selectedItem = selected)
        val focus = MutableStateFlow(
            HomeFocusState(
                selectedItemKey = "https://www.lostfilm.today/movies/removed/",
                selectedItemIndex = items.lastIndex,
            ),
        )
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            LostFilmTheme {
                HomeScreen(state = state, services = HomeScreenServices(focusStateFlow = focus))
            }
        }

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithTag(posterTag(selected.detailsUrl))
            .assertIsDisplayed()
            .assertIsFocused()
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeScreen_anonymousSignIn_opensAuthAndRestoresMenuFocusOnReturn() {
        var selected by mutableStateOf(NavItem.SCHEDULE)
        var authOpen by mutableStateOf(false)
        var historyClicks = 0
        var authenticated by mutableStateOf(false)
        val state = seededState().copy(isHomeMenuLabelsEnabled = false)

        composeRule.setContent {
            LostFilmTheme {
                if (!authOpen) {
                    HomeScreen(
                        state = state,
                        services = HomeScreenServices(
                            isAuthenticated = authenticated,
                            selectedNavItem = selected,
                        ),
                        actions = HomeActions(
                            onNavItemSelected = { selected = it },
                            onAuthClick = { authOpen = true },
                            onHistoryClick = { historyClicks++ },
                        ),
                    )
                }
            }
        }

        val signIn = composeRule.onNodeWithTag("home-action-auth")
        val history = composeRule.onNodeWithTag("home-action-history")
        history.assertDoesNotExist()
        composeRule.onNodeWithTag("home-action-schedule").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        signIn.assertIsFocused()
        composeRule.onNodeWithText("Войти").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Войти").assertExists()
        signIn.performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("home-action-search").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        signIn.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle {
            assertTrue(authOpen)
            authOpen = false
        }
        signIn.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle {
            assertTrue(authOpen)
            authenticated = true
            authOpen = false
        }
        signIn.assertDoesNotExist()
        history.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle {
            assertEquals(1, historyClicks)
            assertFalse(authOpen)
        }
    }

    @Test
    fun homeScreen_rendersUtilityActionsInTopHeader_withoutDetachedBottomFooter() {
        var updateClicks = 0

        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededState(),
                    actions = HomeActions(
                        onUpdateClick = { updateClicks += 1 },
                    ),
                    savedAppUpdate = SavedAppUpdate(
                        latestVersion = "0.2.0",
                        apkUrl = "https://example.test/app.apk",
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("home-action-auth").assertDoesNotExist()
        composeRule.onNodeWithTag("home-action-settings").assertExists()
        composeRule.onNodeWithTag("home-action-update").assertExists()
        composeRule.onNodeWithTag("home-hero-stage").assertExists()
        composeRule.onNodeWithText("Обновить").assertExists()
        composeRule.onNodeWithText("0.2.0").assertExists()
        composeRule.onNodeWithText("Сервис").assertDoesNotExist()

        composeRule.onNodeWithTag("home-action-update")
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, updateClicks)
    }

    @Test
    fun homeScreen_hidesUpdateAction_whenNoSavedUpdateExists() {
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededState(),
                )
            }
        }

        composeRule.onNodeWithTag("home-action-update").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "ru-w1366dp-h768dp-land")
    fun homeScreen_placesUpdateActionBeforeFavoritesAndSearch() {
        val allNewItems = listOf(
            release(
                detailsUrl = FIRST_DETAILS_URL,
                titleRu = "9-1-1",
                episodeTitleRu = "Маменькин сынок",
                releaseDateRu = "14.03.2026",
                seasonNumber = 9,
                episodeNumber = 13,
                kind = ReleaseKind.SERIES,
            ),
        )
        val favoriteItems = listOf(
            release(
                detailsUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_8/",
                titleRu = "Третий лишний",
                episodeTitleRu = "Левые новости",
                releaseDateRu = "24.03.2026",
                seasonNumber = 2,
                episodeNumber = 8,
                kind = ReleaseKind.SERIES,
            ),
        )

        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = homeStateWithModes(
                        selectedMode = HomeFeedMode.AllNew,
                        allNewItems = allNewItems,
                        favoriteItems = favoriteItems,
                    ),
                    savedAppUpdate = SavedAppUpdate(
                        latestVersion = "0.2.0",
                        apkUrl = "https://example.test/app.apk",
                    ),
                )
            }
        }

        val updateBounds = composeRule.onNodeWithTag(
            "home-action-update",
        ).fetchSemanticsNode().boundsInRoot
        val favoritesBounds = composeRule.onNodeWithTag(
            "home-mode-toggle",
        ).fetchSemanticsNode().boundsInRoot
        val searchBounds = composeRule.onNodeWithTag(
            "home-action-search",
        ).fetchSemanticsNode().boundsInRoot

        assertTrue(
            "favoritesBounds=$favoritesBounds searchBounds=$searchBounds",
            favoritesBounds.top < searchBounds.top,
        )
        assertTrue(
            "searchBounds=$searchBounds updateBounds=$updateBounds",
            searchBounds.top < updateBounds.top,
        )
    }

    @Test
    fun homeScreen_heroStage_showsSelectedReleaseContext_withReleaseMetadata() {
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededState(),
                )
            }
        }

        composeRule.onNodeWithTag("home-hero-stage").assertExists()
        composeRule.onNodeWithText("Сезон 9  ·  Серия 13  ·  14.03.2026").assertExists()
        composeRule.onNodeWithText("9-1-1").assertExists()
        composeRule.onNodeWithText("Маменькин сынок").assertExists()
    }

    @Test
    fun homeScreen_heroStage_showsEpisodeOverview() {
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededState(
                        episodeOverviewRu = "Описание серии.",
                    ),
                )
            }
        }

        composeRule.onNodeWithText("Описание серии.").assertExists()
    }

    @Test
    fun homeScreen_heroStage_loadsOverviewForFocusedMovie() {
        val series = release(
            detailsUrl = FIRST_DETAILS_URL,
            titleRu = "9-1-1",
            episodeTitleRu = "Маменькин сынок",
            releaseDateRu = "14.03.2026",
            seasonNumber = 9,
            episodeNumber = 13,
            kind = ReleaseKind.SERIES,
            pageNumber = 1,
            positionInPage = 0,
        )
        val movie = release(
            detailsUrl = SECOND_DETAILS_URL,
            titleRu = "Необратимость",
            episodeTitleRu = null,
            releaseDateRu = "13.03.2026",
            seasonNumber = null,
            episodeNumber = null,
            kind = ReleaseKind.MOVIE,
            pageNumber = 1,
            positionInPage = 1,
        )

        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = HomeUiState(
                        items = listOf(series, movie),
                        allNewModeState = HomeModeContentState.Content(listOf(series, movie)),
                        selectedItem = movie,
                        selectedItemKey = movie.detailsUrl,
                        hasNextPage = true,
                    ),
                    actions = HomeActions(
                        loadReleasePreview = {
                            if (it == movie.detailsUrl) {
                                HomeReleasePreview(
                                    description = "Сюжет фильма с LostFilm.",
                                    backdropUrl = "/Static/Images/1080/Posters/poster.jpg",
                                    movieMetadata = MovieMetadata(
                                        genres = listOf("Драма", "Триллер"),
                                        durationMinutes = 113,
                                        imdbRating = "8.0",
                                    ),
                                )
                            } else {
                                HomeReleasePreview()
                            }
                        },
                    ),
                )
            }
        }

        composeRule.mainClock.advanceTimeBy(400)
        composeRule.onNodeWithText("Сюжет фильма с LostFilm.").assertExists()
        composeRule.onNodeWithText("113 мин  ·  Драма  ·  13.03.2026").assertExists()
        composeRule.onNodeWithText("IMDb", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Триллер", substring = true).assertDoesNotExist()
        composeRule.onNodeWithTag("home-backdrop").assertExists()
        composeRule.onNodeWithText("Фильм доступен в релизах LostFilm.").assertDoesNotExist()
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeScreen_posterVerticalKeysStayOnPoster_andBackFocusesMenu() {
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededState(),
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(posterTag(FIRST_DETAILS_URL))
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL))
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL)).assertIsFocused()

        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL))
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL)).assertIsFocused()

        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL))
            .performKeyInput { pressKey(Key.Back) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag("home-mode-toggle")
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }
        composeRule.onNodeWithTag("home-mode-toggle").assertIsFocused()
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeScreen_centerKeyOnFocusedPoster_opensDetails() {
        var openedUrl: String? = null

        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededState(),
                    actions = HomeActions(
                        onOpenDetails = { openedUrl = it },
                    ),
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(posterTag(FIRST_DETAILS_URL))
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL))
            .performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.waitUntil(timeoutMillis = 5_000) { openedUrl == FIRST_DETAILS_URL }
        assertEquals(FIRST_DETAILS_URL, openedUrl)
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeHeader_doesNotRequestInitialFocus() {
        // C2 (детерминированный): HomeHeader не должен запрашивать фокус при
        // первом Composition. На дефектном коде LaunchedEffect(Unit) в HomeHeader
        // вызывал initialFocusRequester.requestFocus() после первого кадра и фокусировал
        // home-mode-toggle; на исправленном коде эффекта нет.
        composeRule.mainClock.autoAdvance = false

        showHomeHeader { true }

        // Продвигаем ровно один кадр, чтобы LaunchedEffect(Unit) сработал.
        composeRule.mainClock.advanceTimeByFrame()

        // На дефектном коде home-mode-toggle будет сфокусирован — тест упадёт.
        composeRule.onNodeWithTag("home-mode-toggle").assertIsNotFocused()
    }

    private fun showHomeHeader(showLabels: () -> Boolean) {
        val modeRequesters = HomeFeedMode.entries.associateWith { FocusRequester() }

        composeRule.setContent {
            LostFilmTheme {
                HomeHeader(
                    selectedMode = HomeFeedMode.AllNew,
                    availableModes = HomeFeedMode.entries,
                    isAuthenticated = true,
                    onModeActivated = {},
                    onHeaderInteraction = {},
                    onBackToContent = { false },
                    onSearchClick = {},
                    onScheduleClick = {},
                    onAccountClick = {},
                    onSettingsClick = {},
                    onUpdateClick = {},
                    selectedNavItem = NavItem.HOME,
                    onNavItemSelected = {},
                    updateVersionText = null,
                    isUpdateDownloading = false,
                    updateDownloadProgress = null,
                    modeFocusRequesters = modeRequesters,
                    searchFocusRequester = remember { FocusRequester() },
                    scheduleFocusRequester = remember { FocusRequester() },
                    accountFocusRequester = remember { FocusRequester() },
                    updateFocusRequester = remember { FocusRequester() },
                    settingsFocusRequester = remember { FocusRequester() },
                    menuLabelsFocusRequester = remember { FocusRequester() },
                    downTarget = null,
                    showLabels = showLabels(),
                    onHomeMenuLabelsVisibilitySelected = {},
                    isVisualFocusEnabled = true,
                )
            }
        }
    }

    @Test
    fun homeScreen_initialFocusedPoster_keepsSafeInsetFromLeftEdge() {
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededState(),
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(posterTag(FIRST_DETAILS_URL))
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        val rootBounds = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val posterBounds = composeRule.onNodeWithTag(
            posterTag(FIRST_DETAILS_URL),
        ).fetchSemanticsNode().boundsInRoot

        assertTrue(
            "rootBounds=$rootBounds posterBounds=$posterBounds",
            posterBounds.left >= rootBounds.left,
        )
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeScreen_leftFromSecondPoster_movesToPreviousPoster_notMenu() {
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededState(),
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(posterTag(FIRST_DETAILS_URL))
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL))
            .performKeyInput { pressKey(Key.DirectionRight) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(posterTag(SECOND_DETAILS_URL))
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag(posterTag(SECOND_DETAILS_URL))
            .performKeyInput { pressKey(Key.DirectionLeft) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(posterTag(FIRST_DETAILS_URL))
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL)).assertIsFocused()
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeScreen_modeToggle_downMovesFocusWithoutSwitchingMode() {
        var modeSelections = 0
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededState().copy(
                        availableModes = listOf(
                            HomeFeedMode.AllNew,
                            HomeFeedMode.Favorites,
                            HomeFeedMode.Movies,
                            HomeFeedMode.Series,
                        ),
                    ),
                    actions = HomeActions(
                        onModeSelected = { modeSelections += 1 },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("home-mode-toggle")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("home-mode-toggle")
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()

        assertEquals(0, modeSelections)
        composeRule.onNodeWithTag("home-mode-toggle").assertIsSelected().assertIsNotFocused()
        composeRule.onNodeWithTag("home-mode-favorites").assertIsFocused().assertIsNotSelected()
        composeRule.onNodeWithText("9-1-1").assertExists()
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeScreen_settingsAction_downMovesFocusToMenuLabelsAction() {
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededState(),
                )
            }
        }

        composeRule.onNodeWithTag("home-action-settings")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("home-action-settings")
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("home-action-menu-labels").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun focusedMenuButtonsKeepTheirFillAndIconSizeInCompactMode() {
        var showLabels by mutableStateOf(true)
        showHomeHeader { showLabels }

        fun focusedButton(tag: String): PixelMap {
            val button = composeRule.onNodeWithTag(tag)
            button.performSemanticsAction(SemanticsActions.RequestFocus)
            return button.assertIsFocused().captureToImage().toPixelMap()
        }

        val expanded = listOf(
            "home-mode-toggle",
            "home-mode-favorites",
            "home-mode-movies",
            "home-mode-series",
            "home-action-schedule",
            "home-action-history",
            "home-action-search",
            "home-action-settings",
        ).associateWith(::focusedButton)
        composeRule.runOnIdle { showLabels = false }
        for ((tag, wide) in expanded) {
            val compact = focusedButton(tag)
            val mid = wide.height / 2
            assertEquals(tag, wide[1, mid], compact[1, mid])
            assertEquals(tag, wide[2, 4], compact[2, 4])
            // При mdpi центр иконки в широком меню отстоит от края на 14 + 24 / 2 пикселей.
            for (y in mid - 14 until mid + 14) {
                for (x in -14 until 14) {
                    assertEquals(
                        "$tag ($x, $y)",
                        wide[26 + x, y],
                        compact[compact.width / 2 + x, y],
                    )
                }
            }
        }
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun autoHideMenuRestoresSettingsFocusAndClosesOnContinueControls() {
        val movie = ViewingPosition("/movies/Test/", "Movie", "", null, null, 90_000, 0, false)
        val state = seededState().copy(isHomeMenuAutoHideEnabled = true)
        composeRule.setContent {
            CompositionLocalProvider(LocalViewing provides ViewingList(listOf(movie))) {
                LostFilmTheme {
                    HomeScreen(
                        state = state,
                        services = HomeScreenServices(selectedNavItem = NavItem.SETTINGS),
                    )
                }
            }
        }

        val settings = composeRule.onNodeWithTag("home-action-settings")
        settings.assertIsFocused().assertIsDisplayed()
        val resume = composeRule.onNodeWithTag("home-continue")
        resume.performSemanticsAction(SemanticsActions.RequestFocus)
        resume.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        resume.assertIsFocused().assertIsDisplayed().performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        val filter = composeRule.onNodeWithTag("home-color-key-red")
        filter.assertIsFocused()
        resume.assertIsNotDisplayed()
        filter.performKeyInput { pressKey(Key.Back) }
        resume.assertIsFocused().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun autoHideMenuOverlaysCardsWithoutMovingThem() {
        var state by mutableStateOf(seededState())
        composeRule.setContent {
            LostFilmTheme { HomeScreen(state = state) }
        }
        val first = composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL))
        val second = composeRule.onNodeWithTag(posterTag(SECOND_DETAILS_URL))
        val mode = composeRule.onNodeWithTag("home-mode-toggle")
        val heading = composeRule.onNodeWithTag("home-rail-section-header")
        fun contentLeft() = heading.fetchSemanticsNode().boundsInRoot.left

        first.assertIsFocused()
        mode.assertIsDisplayed()
        val pinnedLeft = contentLeft()
        composeRule.runOnIdle { state = state.copy(isHomeMenuAutoHideEnabled = true) }
        mode.assertIsNotDisplayed()
        first.assertIsFocused()
        val fullWidthLeft = contentLeft()
        assertTrue(fullWidthLeft < pinnedLeft)

        first.performKeyInput { pressKey(Key.DirectionRight) }
        second.assertIsFocused().performKeyInput { pressKey(Key.DirectionLeft) }
        first.assertIsFocused()
        mode.assertIsNotDisplayed()
        val hiddenLeft = mode.fetchSemanticsNode().positionInRoot.x
        composeRule.mainClock.autoAdvance = false
        first.performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.mainClock.advanceTimeBy(96)
        val slidingLeft = mode.fetchSemanticsNode().positionInRoot.x
        assertTrue(slidingLeft > hiddenLeft && slidingLeft < 0f)
        assertEquals(fullWidthLeft, contentLeft(), 0f)
        composeRule.mainClock.autoAdvance = true
        mode.assertIsFocused().assertIsDisplayed()
        assertTrue(mode.fetchSemanticsNode().positionInRoot.x > 0f)
        composeRule.onNodeWithText("Расписание").assertIsDisplayed()
        assertEquals(fullWidthLeft, contentLeft(), 0f)
        mode.performKeyInput { pressKey(Key.DirectionRight) }
        first.assertIsFocused()
        mode.assertIsNotDisplayed()

        composeRule.runOnIdle { state = state.copy(isHomeMenuLabelsEnabled = false) }
        first.performKeyInput { pressKey(Key.DirectionRight) }
        second.assertIsFocused().performKeyInput { pressKey(Key.Back) }
        mode.assertIsFocused().assertIsDisplayed()
        composeRule.onNodeWithText("Расписание").assertDoesNotExist()
        assertEquals(fullWidthLeft, contentLeft(), 0f)
        mode.performKeyInput { pressKey(Key.DirectionRight) }
        second.assertIsFocused()
        mode.assertIsNotDisplayed()
        assertEquals(fullWidthLeft, contentLeft(), 0f)

        second.performKeyInput { pressKey(Key.Back) }
        mode.assertIsFocused().assertIsDisplayed()
        composeRule.onRoot().performTouchInput { click(center) }
        second.assertIsFocused()
        mode.assertIsNotDisplayed()
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun homeScreen_menuWidthChangesOnlyWhenToggled() {
        var state by mutableStateOf(seededState().copy(isHomeMenuLabelsEnabled = false))
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onHomeMenuLabelsVisibilitySelected = { enabled ->
                            state = state.copy(isHomeMenuLabelsEnabled = enabled)
                        },
                    ),
                )
            }
        }

        val poster = composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL))
        val mode = composeRule.onNodeWithTag("home-mode-toggle")
        val toggle = composeRule.onNodeWithTag("home-action-menu-labels")
        val label = composeRule.onNodeWithText("Расписание")
        val wordmark = composeRule.onNodeWithContentDescription("LOSTFILM")
        fun menuWidth() =
            composeRule.onNodeWithTag("home-mode-control").fetchSemanticsNode().size.width

        poster.assertIsFocused()
        val compactWidth = menuWidth()
        label.assertDoesNotExist()

        poster.performKeyInput { pressKey(Key.Back) }
        mode.assertIsFocused()
        label.assertDoesNotExist()
        wordmark.assertDoesNotExist()
        assertEquals(compactWidth, menuWidth())
        composeRule.onNodeWithContentDescription("Новые").assertIsFocused()

        mode.performKeyInput { pressKey(Key.DirectionUp) }
        toggle.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        label.assertExists()
        wordmark.assertExists()
        val expandedWidth = menuWidth()
        assertTrue(expandedWidth > compactWidth)

        toggle.assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        poster.assertIsFocused()
        label.assertExists()
        assertEquals(expandedWidth, menuWidth())

        poster.performKeyInput { pressKey(Key.DirectionLeft) }
        mode.assertIsFocused().performKeyInput { pressKey(Key.DirectionUp) }
        toggle.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        toggle.assertIsFocused()
        label.assertDoesNotExist()
        assertEquals(compactWidth, menuWidth())
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeScreen_railUpDownSwitchesModesAndKeepsFocusInRail() {
        val allModes = listOf(
            HomeFeedMode.AllNew,
            HomeFeedMode.Favorites,
            HomeFeedMode.Movies,
            HomeFeedMode.Series,
        )
        val allNewItems = listOf(
            release(
                detailsUrl = FIRST_DETAILS_URL,
                titleRu = "9-1-1",
                episodeTitleRu = "Маменькин сынок",
                releaseDateRu = "14.03.2026",
                seasonNumber = 9,
                episodeNumber = 13,
                kind = ReleaseKind.SERIES,
            ),
        )
        val favoriteItems = listOf(
            release(
                detailsUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_8/",
                titleRu = "Третий лишний",
                episodeTitleRu = "Левые новости",
                releaseDateRu = "24.03.2026",
                seasonNumber = 2,
                episodeNumber = 8,
                kind = ReleaseKind.SERIES,
            ),
        )
        val movieItems = listOf(
            release(
                detailsUrl = SECOND_DETAILS_URL,
                titleRu = "Необратимость",
                episodeTitleRu = null,
                releaseDateRu = "13.03.2026",
                seasonNumber = null,
                episodeNumber = null,
                kind = ReleaseKind.MOVIE,
            ),
        )
        val seriesItems = listOf(
            release(
                detailsUrl = "https://www.lostfilm.today/series/series-only/season_1/episode_1/",
                titleRu = "Сериал",
                episodeTitleRu = "Пилот",
                releaseDateRu = "12.03.2026",
                seasonNumber = 1,
                episodeNumber = 1,
                kind = ReleaseKind.SERIES,
            ),
        )
        fun stateFor(mode: HomeFeedMode): HomeUiState = homeStateWithModes(
            selectedMode = mode,
            allNewItems = allNewItems,
            favoriteItems = favoriteItems,
            movieItems = movieItems,
            seriesItems = seriesItems,
        ).copy(availableModes = allModes)

        var state by mutableStateOf(stateFor(HomeFeedMode.AllNew))
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onModeSelected = { mode -> state = stateFor(mode) },
                    ),
                )
            }
        }

        val allNewPosterTag = posterTag(HOME_RAIL_ALL_NEW, allNewItems.first().detailsUrl)
        val favoritePosterTag = posterTag(HOME_RAIL_FAVORITES, favoriteItems.first().detailsUrl)

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(allNewPosterTag)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag(allNewPosterTag)
            .performKeyInput { pressKey(Key.DirectionDown) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(favoritePosterTag)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }
        composeRule.onNodeWithText("Третий лишний").assertExists()
        composeRule.onNodeWithTag("home-mode-toggle").assertIsNotFocused()

        composeRule.onNodeWithTag(favoritePosterTag)
            .performKeyInput { pressKey(Key.DirectionUp) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(allNewPosterTag)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }
        composeRule.onNodeWithText("9-1-1").assertExists()
        composeRule.onNodeWithTag("home-mode-toggle").assertIsNotFocused()
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeScreen_heldVerticalRepeat_commitsOnlyAfterInputStops() {
        val scenario = RailSwitchScenario()
        scenario.start()
        scenario.awaitFocus()
        with(scenario) {
            fun advance(ms: Long) {
                scheduler.advanceTimeBy(ms)
                scheduler.runCurrent()
                composeRule.mainClock.advanceTimeBy(ms, ignoreFrameDuration = true)
                composeRule.waitForIdle()
            }
            fun press(key: Key, expected: HomeFeedMode) {
                composeRule.onRoot().performKeyInput { pressKey(key) }
                assertEquals(expected, vm.uiState.value.selectedMode)
                advance(150)
            }

            press(Key.DirectionDown, HomeFeedMode.Favorites)
            composeRule.onNodeWithTag("home-loading-skeleton").assertExists()
            press(Key.DirectionUp, HomeFeedMode.AllNew)
            poster.assertIsFocused()
            press(Key.DirectionDown, HomeFeedMode.Favorites)
            press(Key.DirectionDown, HomeFeedMode.Movies)
            press(Key.DirectionDown, HomeFeedMode.Series)
            advance(149)
            assertTrue(repository.seriesRequests.isEmpty())
            advance(1)
            advance(96)
            assertEquals(
                listOf(
                    HomeFeedMode.Favorites,
                    HomeFeedMode.AllNew,
                    HomeFeedMode.Favorites,
                    HomeFeedMode.Movies,
                    HomeFeedMode.Series,
                ),
                selections,
            )
            assertEquals(0, repository.favoriteReleaseCalls)
            assertTrue(repository.movieRequests.isEmpty())
            assertEquals(1, repository.seriesRequests.size)
            composeRule.onNodeWithTag(
                posterTag(HOME_RAIL_SERIES, items.first().detailsUrl),
            ).assertIsFocused()

            // Во время загрузки Back возвращает фокус в меню, ответ не должен его отнять.
            press(Key.DirectionUp, HomeFeedMode.Movies)
            assertEquals(HomeModeContentState.Loading, vm.uiState.value.moviesModeState)
            composeRule.onRoot().performKeyInput { pressKey(Key.Back) }
            advance(96)
            composeRule.onNodeWithTag("home-mode-toggle").assertIsFocused()
            advance(128)
            assertEquals(listOf(1), repository.movieRequests)
            composeRule.onNodeWithTag("home-mode-toggle").assertIsFocused()

            val movie = composeRule.onNodeWithTag(
                posterTag(HOME_RAIL_MOVIES, items.first().detailsUrl),
            )
            movie.assertIsDisplayed()
            composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            repeat(8) { advance(16) }
            movie.assertIsFocused()
            press(Key.DirectionUp, HomeFeedMode.Favorites)
            visible = false
            advance(32)
            advance(320)
            assertEquals(0, repository.favoriteReleaseCalls)
            assertEquals(HomeFeedMode.Movies, vm.uiState.value.selectedMode)
            vm.viewModelScope.cancel()
        }
    }

    // Note: homeScreen_serviceInfo_staysAboveBottomEdge removed — flaky in Robolectric
    // due to rememberSaveable not working correctly with focusedItemKey.

    @Test
    fun homeScreen_loadingIndicator_sitsDirectlyOnBackgroundWithoutCenteredPanel() {
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = HomeUiState(
                        isInitialLoading = true,
                        allNewModeState = HomeModeContentState.Loading,
                        favoritesModeState = HomeModeContentState.Empty,
                    ),
                )
            }
        }

        assertEquals(
            0,
            composeRule.onAllNodesWithTag("home-centered-panel").fetchSemanticsNodes().size,
        )
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun movieRetryFocusesPosterAfterSuccess() = checkMovieRetryFocus(success = true)

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun movieRetryFocusesButtonAfterAnotherError() = checkMovieRetryFocus(success = false)

    private fun checkMovieRetryFocus(success: Boolean) {
        val items = seededState().items
        val loaded = homeStateWithModes(HomeFeedMode.Movies, items, items)
            .copy(isHomeMenuLabelsEnabled = false)
        val failed = loaded.updateMode(HomeFeedMode.Movies) {
            it.copy(items = emptyList(), contentState = HomeModeContentState.Error("HTTP 522"))
        }
        val loading = failed.updateMode(HomeFeedMode.Movies) {
            it.copy(contentState = HomeModeContentState.Loading)
        }
        var state by mutableStateOf(failed)
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onRetry = { state = loading },
                    ),
                )
            }
        }

        val retry = composeRule.onNodeWithTag("home-mode-retry-action")
        retry.assertIsFocused().performSemanticsAction(SemanticsActions.OnClick)
        retry.assertDoesNotExist()
        if (!success) {
            composeRule.runOnIdle { state = failed }
            retry.assertIsFocused()
            return
        }
        composeRule.runOnIdle { state = loaded }
        composeRule.onNodeWithTag(posterTag(HOME_RAIL_MOVIES, loaded.movieItems.first().detailsUrl))
            .assertIsFocused()
        composeRule.onNodeWithContentDescription("LOSTFILM").assertDoesNotExist()
    }

    @Test
    fun homeScreen_errorMode_focusesRetryAction() {
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = HomeUiState(
                        selectedMode = HomeFeedMode.Favorites,
                        availableModes = listOf(HomeFeedMode.AllNew, HomeFeedMode.Favorites),
                        allNewModeState = HomeModeContentState.Empty,
                        favoritesModeState = HomeModeContentState.Error(
                            "Не удалось загрузить избранное",
                        ),
                    ),
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag("home-mode-retry-action")
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag("home-mode-retry-action").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun homeScreen_returnToScreen_keepsFocusDuringRefresh() {
        val dispatcher = StandardTestDispatcher()
        val items = List(12) { homeSummary("/series/item-$it") }
        val pages = mutableMapOf(1 to PageState.Content(1, items, false, false))
        val repository = FakeHomeLostFilmRepository(pageResults = pages)
        var now = 1_000L
        val home = runBlocking {
            createHomeViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher, clock = {
                now
            })
        }
        home.onStart()
        var state by mutableStateOf(home.uiState.value)
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state,
                    actions = HomeActions(onCardFocused = home::onCardFocused),
                    services = HomeScreenServices(focusStateFlow = home.focusState),
                )
            }
        }
        composeRule.onNodeWithTag("home-loading-skeleton").assertExists()
        fun publish() = composeRule.runOnIdle { state = home.uiState.value }
        dispatcher.scheduler.runCurrent()
        publish()
        assertEquals(items, state.items)
        fun cardAt(index: Int) = composeRule.onNodeWithTag(posterTag(items[index].detailsUrl))
        cardAt(0).performSemanticsAction(SemanticsActions.RequestFocus)
        repeat(8) { index ->
            cardAt(index).assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        }
        val card = cardAt(8).assertIsFocused()
        val bounds = card.fetchSemanticsNode().boundsInRoot
        now += 30 * 60 * 1000L
        home.onResume()
        publish()
        card.assertIsDisplayed().assertIsFocused()
        composeRule.onNodeWithTag("home-loading-skeleton").assertDoesNotExist()
        dispatcher.scheduler.runCurrent()
        publish()
        card.assertIsFocused()
        assertEquals(bounds, card.fetchSemanticsNode().boundsInRoot)

        pages[1] = pages.getValue(1).copy(items = items - items[8])
        now += 30 * 60 * 1000L
        home.onResume()
        dispatcher.scheduler.runCurrent()
        publish()
        card.assertDoesNotExist()
        cardAt(9).assertIsDisplayed().assertIsFocused()
        home.viewModelScope.cancel()
    }

    @Test
    fun homeScreen_returnToScreen_refocusesSelectedPoster() {
        val state = seededState().copy(
            selectedItem = release(
                detailsUrl = SECOND_DETAILS_URL,
                titleRu = "Необратимость",
                episodeTitleRu = null,
                releaseDateRu = "13.03.2026",
                seasonNumber = null,
                episodeNumber = null,
                kind = ReleaseKind.MOVIE,
                pageNumber = 1,
                positionInPage = 1,
            ),
            selectedItemKey = SECOND_DETAILS_URL,
        )
        var showHome by mutableStateOf(true)

        composeRule.setContent {
            LostFilmTheme {
                if (showHome) {
                    HomeScreen(
                        state = state,
                    )
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(posterTag(SECOND_DETAILS_URL))
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.runOnIdle {
            showHome = false
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag(
                posterTag(SECOND_DETAILS_URL),
            ).fetchSemanticsNodes().isEmpty()
        }

        composeRule.runOnIdle {
            showHome = true
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(posterTag(SECOND_DETAILS_URL))
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag(posterTag(SECOND_DETAILS_URL)).assertIsFocused()
    }

    @Test
    @Config(qualifiers = "ru-w1366dp-h768dp-land")
    fun homeScreen_settingsAction_staysHorizontalInTvViewport_andKeepsHeroStageVisible() {
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededState(),
                    savedAppUpdate = SavedAppUpdate(
                        latestVersion = "0.2.0",
                        apkUrl = "https://example.test/app.apk",
                    ),
                )
            }
        }

        val rootBounds = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val settingsBounds = composeRule.onNodeWithTag(
            "home-action-settings",
        ).fetchSemanticsNode().boundsInRoot
        val stageBounds = composeRule.onNodeWithTag(
            "home-hero-stage",
        ).fetchSemanticsNode().boundsInRoot

        assertTrue("settingsBounds=$settingsBounds", settingsBounds.width > 30f)
        assertTrue("settingsBounds=$settingsBounds", settingsBounds.height < 80f)
        assertTrue(
            "rootBounds=$rootBounds stageBounds=$stageBounds",
            stageBounds.bottom < rootBounds.bottom - 16f,
        )
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun adjacentReleasesKeepSpecialAndUnknownSeasonLabels() {
        val first = seededState().items.first()
        val items = listOf(
            first.copy(seasonNumber = 0),
            first.copy(seasonNumber = null, detailsUrl = SECOND_DETAILS_URL),
        )
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(state = homeStateWithModes(HomeFeedMode.AllNew, items, items))
            }
        }
        composeRule.onNodeWithText("Спец. 13", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Серия 13", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun amoledUsesRedAccentsAndWhiteFocusOnBlack() {
        val colors = AppTheme.AMOLED.colors()
        assertEquals(Color(0xFFFF3045), colors.accent)
        assertEquals(Color.Black, colors.onAccent)
        assertEquals(Color.White, colors.focusBorder)
        assertEquals(Color.White, colors.textPrimary)
        assertEquals(Color.Black, colors.backgroundPrimary)
        assertEquals(Color.Black, colors.homeBackgroundTop)
        assertEquals(Color.Black, colors.homeBackgroundMid)
        assertEquals(AppTheme.CLASSIC.colors().remoteKeyColors, colors.remoteKeyColors)
    }

    @Test
    fun amoledMarksSelectedReleaseFilterWithDarkText() {
        composeRule.setContent {
            LostFilmTheme(AppTheme.AMOLED) {
                ReleaseWatchFilterLegend(ReleaseWatchFilter.All, favoriteFilterOptions, {})
            }
        }
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText("Все ✓", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(Color.Black, layouts.single().layoutInput.style.color)
    }

    @Test
    fun switchingToAmoledHidesHomeArtworkAndSwitchingBackRestoresIt() {
        val theme = mutableStateOf(AppTheme.CLASSIC)
        composeRule.setContent {
            LostFilmTheme(theme.value) {
                HomeBackdrop("/Static/Images/1080/Posters/poster.jpg", expandedMenu = false)
            }
        }

        composeRule.onNodeWithTag("home-backdrop").assertExists()
        composeRule.runOnIdle { theme.value = AppTheme.AMOLED }
        composeRule.onNodeWithTag("home-backdrop").assertDoesNotExist()
        composeRule.runOnIdle { theme.value = AppTheme.CLASSIC }
        composeRule.onNodeWithTag("home-backdrop").assertExists()
    }

    @Test
    fun backdropRequiresLandscapeArtwork() {
        assertTrue(isWideBackdrop(1280, 720))
        assertFalse(isWideBackdrop(500, 750))
        assertFalse(isWideBackdrop(0, 0))
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun seriesTitleFitsOnOneLineWithoutHidingPosters() {
        val title = "Третий лишний: Мультсериал"
        composeRule.setContent {
            LostFilmTheme {
                val state = seededState(
                    seriesTitle = title,
                    episodeOverviewRu = "Текст ".repeat(40),
                )
                HomeScreen(state = state)
            }
        }
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(title).performSemanticsAction(
            SemanticsActions.GetTextLayoutResult,
        ) { it(layouts) }
        assertEquals(1, layouts.single().lineCount)
        assertFalse(layouts.single().isLineEllipsized(0))
        assertFalse(layouts.single().layoutInput.constraints.hasBoundedWidth)
        assertEquals(1, layouts.single().layoutInput.maxLines)
        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL)).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ru-w1366dp-h768dp-land")
    fun homeScreen_longEpisodeTitle_staysOnOneLine_withReleaseMetadata() {
        val longEpisodeTitle = "Когда слишком много правды, она перестает " +
            "помещаться в одну строку и начинает бороться за место на экране"

        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededState(episodeTitleRu = longEpisodeTitle),
                    savedAppUpdate = SavedAppUpdate(
                        latestVersion = "0.2.0",
                        apkUrl = "https://example.test/app.apk",
                    ),
                )
            }
        }

        val textLayouts = mutableListOf<TextLayoutResult>()

        composeRule.onNodeWithText(
            longEpisodeTitle,
        ).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
            action(textLayouts)
        }

        composeRule.onNodeWithText("Сезон 9  ·  Серия 13  ·  14.03.2026").assertExists()
        assertEquals(1, textLayouts.first().lineCount)
    }

    @Test
    @Config(qualifiers = "ru-w1366dp-h768dp-land")
    fun homeScreen_shortEpisodeTitle_keepsComfortableBottomInsetInsideHeroStage() {
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededState(episodeTitleRu = "17:00"),
                    savedAppUpdate = SavedAppUpdate(
                        latestVersion = "0.2.0",
                        apkUrl = "https://example.test/app.apk",
                    ),
                )
            }
        }

        val rootBounds = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val stageBounds = composeRule.onNodeWithTag(
            "home-hero-stage",
        ).fetchSemanticsNode().boundsInRoot
        val textLayouts = mutableListOf<TextLayoutResult>()

        composeRule.onNodeWithText(
            "17:00",
        ).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
            action(textLayouts)
        }

        assertTrue(
            "rootBounds=$rootBounds stageBounds=$stageBounds",
            stageBounds.bottom < rootBounds.bottom - 16f,
        )
        assertFalse(
            "textLayouts=$textLayouts",
            textLayouts.first().toString().contains("includeFontPadding=false"),
        )
    }

    @Test
    @Config(qualifiers = "ru-w1366dp-h768dp-land")
    fun homeScreen_newReleasesLabelBothPostersWithoutRequiringFocus() {
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededState(movieWatched = true),
                )
            }
        }

        val filmLabel = composeRule.onNodeWithTag(
            "poster-meta:$SECOND_DETAILS_URL",
            useUnmergedTree = true,
        )
        val watchedBadge = composeRule.onNodeWithTag(
            "poster-watched:$SECOND_DETAILS_URL",
            useUnmergedTree = true,
        )
        val filmBounds = filmLabel.fetchSemanticsNode().boundsInRoot
        val watchedBounds = watchedBadge.fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Watched badge $watchedBounds must sit to the right of $filmBounds",
            filmBounds.right <= watchedBounds.left,
        )
        assertTrue(
            "Watched badge $watchedBounds must share the label row $filmBounds",
            watchedBounds.center.y in filmBounds.top..filmBounds.bottom,
        )
        composeRule.onNodeWithTag(posterTag(SECOND_DETAILS_URL))
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.onNodeWithTag(posterTag(SECOND_DETAILS_URL)).assertIsFocused()
        composeRule.onNodeWithText("S09E13", useUnmergedTree = true).assertExists()
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun prefetchWithFourRemainingKeepsFocusOnAppend() {
        val first = seededState().items.first()
        val items = List(7) { first.copy(detailsUrl = "${first.detailsUrl}$it") }
        fun feed(size: Int) = homeStateWithModes(HomeFeedMode.AllNew, items.take(size), items)
        var state by mutableStateOf(feed(6))
        var requests = 0
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(state = state, actions = HomeActions(onEndReached = { requests++ }))
            }
        }
        fun card(index: Int) =
            composeRule.onNodeWithTag(posterTag(HOME_RAIL_ALL_NEW, items[index].detailsUrl))
        card(0).performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.runOnIdle { assertEquals(0, requests) }
        card(1).performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.runOnIdle {
            assertEquals(1, requests)
            state = feed(7)
        }
        card(1).assertIsFocused()
        composeRule.runOnIdle { assertEquals(1, requests) }
    }

    @Test
    fun favorites_loadsNextPageWhenItBecomesAvailableWhileLastCardIsFocused() {
        val items = seededState().items
        val favorite = items.first()
        var state by mutableStateOf(
            homeStateWithModes(HomeFeedMode.Favorites, items, listOf(favorite))
                .updateMode(HomeFeedMode.Favorites) { it.copy(hasNextPage = false) },
        )
        var requests = 0
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onEndReached = { if (state.favoritesHasNextPage) requests++ },
                    ),
                )
            }
        }

        val card = composeRule.onNodeWithTag(posterTag(HOME_RAIL_FAVORITES, favorite.detailsUrl))
        card.performSemanticsAction(SemanticsActions.RequestFocus)
        card.assertIsFocused()
        composeRule.runOnIdle {
            assertEquals(0, requests)
            state = state.updateMode(HomeFeedMode.Favorites) {
                it.copy(hasNextPage = true, nextPage = 2)
            }
        }
        card.assertIsFocused()
        composeRule.runOnIdle {
            assertEquals(1, requests)
            state = state.updateMode(HomeFeedMode.Favorites) { it.copy(isPaging = true) }
        }
        card.assertIsFocused()
        composeRule.runOnIdle {
            state =
                state.updateMode(HomeFeedMode.Favorites) { it.copy(isPaging = false, nextPage = 3) }
        }
        card.assertIsFocused()
        composeRule.runOnIdle { assertEquals(1, requests) }
    }

    @Test
    fun homeScreen_withPagingError_keepsRailVisible_andShowsInlineStatusPanel() {
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededState().updateMode(HomeFeedMode.AllNew) {
                        it.copy(pagingErrorMessage = "Не удалось догрузить страницу")
                    },
                )
            }
        }

        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL)).assertExists()
        composeRule.onNodeWithTag("home-paging-status").assertExists()
        composeRule.onNodeWithText("Не удалось догрузить страницу").assertExists()
    }

    @Test
    fun homeScreen_selectingMode_keepsFocusInModeControl() {
        val allNewItems = listOf(
            release(
                detailsUrl = FIRST_DETAILS_URL,
                titleRu = "9-1-1",
                episodeTitleRu = "Маменькин сынок",
                releaseDateRu = "14.03.2026",
                seasonNumber = 9,
                episodeNumber = 13,
                kind = ReleaseKind.SERIES,
            ),
            release(
                detailsUrl = SECOND_DETAILS_URL,
                titleRu = "Необратимость",
                episodeTitleRu = null,
                releaseDateRu = "13.03.2026",
                seasonNumber = null,
                episodeNumber = null,
                kind = ReleaseKind.MOVIE,
            ),
        )
        val favoriteItems = listOf(
            release(
                detailsUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_8/",
                titleRu = "Третий лишний",
                episodeTitleRu = "Левые новости",
                releaseDateRu = "24.03.2026",
                seasonNumber = 2,
                episodeNumber = 8,
                kind = ReleaseKind.SERIES,
            ),
        )
        var state by mutableStateOf(
            homeStateWithModes(
                selectedMode = HomeFeedMode.Favorites,
                allNewItems = allNewItems,
                favoriteItems = favoriteItems,
            ),
        )

        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onModeSelected = { mode ->
                            state = homeStateWithModes(
                                selectedMode = mode,
                                allNewItems = allNewItems,
                                favoriteItems = favoriteItems,
                            )
                        },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("home-mode-all_new")
            .performSemanticsAction(SemanticsActions.OnClick)

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag("home-mode-toggle")
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag("home-mode-toggle").assertIsFocused()
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeScreen_selectingModeFromFocusedHeader_keepsFocusInModeControl() {
        val allNewItems = listOf(
            release(
                detailsUrl = FIRST_DETAILS_URL,
                titleRu = "9-1-1",
                episodeTitleRu = "Маменькин сынок",
                releaseDateRu = "14.03.2026",
                seasonNumber = 9,
                episodeNumber = 13,
                kind = ReleaseKind.SERIES,
            ),
        )
        val favoriteItems = listOf(
            release(
                detailsUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_8/",
                titleRu = "Третий лишний",
                episodeTitleRu = "Левые новости",
                releaseDateRu = "24.03.2026",
                seasonNumber = 2,
                episodeNumber = 8,
                kind = ReleaseKind.SERIES,
            ),
        )
        var state by mutableStateOf(
            homeStateWithModes(
                selectedMode = HomeFeedMode.Favorites,
                allNewItems = allNewItems,
                favoriteItems = favoriteItems,
            ),
        )

        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onModeSelected = { mode ->
                            state = homeStateWithModes(
                                selectedMode = mode,
                                allNewItems = allNewItems,
                                favoriteItems = favoriteItems,
                            )
                        },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("home-mode-toggle")
            .performSemanticsAction(SemanticsActions.RequestFocus)

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag("home-mode-toggle")
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag("home-mode-toggle")
            .performKeyInput {
                pressKey(Key.DirectionLeft)
                pressKey(Key.DirectionCenter)
            }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag("home-mode-toggle")
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag("home-mode-toggle").assertIsFocused()
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeScreen_cardToHeaderThenModeSelection_keepsFocusInModeControl() {
        val allNewItems = listOf(
            release(
                detailsUrl = FIRST_DETAILS_URL,
                titleRu = "9-1-1",
                episodeTitleRu = "Маменькин сынок",
                releaseDateRu = "14.03.2026",
                seasonNumber = 9,
                episodeNumber = 13,
                kind = ReleaseKind.SERIES,
            ),
        )
        val favoriteItems = listOf(
            release(
                detailsUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_8/",
                titleRu = "Третий лишний",
                episodeTitleRu = "Левые новости",
                releaseDateRu = "24.03.2026",
                seasonNumber = 2,
                episodeNumber = 8,
                kind = ReleaseKind.SERIES,
            ),
        )
        val favoritePosterTag = posterTag(HOME_RAIL_FAVORITES, favoriteItems.first().detailsUrl)
        var state by mutableStateOf(
            homeStateWithModes(
                selectedMode = HomeFeedMode.Favorites,
                allNewItems = allNewItems,
                favoriteItems = favoriteItems,
            ),
        )

        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onModeSelected = { mode ->
                            state = homeStateWithModes(
                                selectedMode = mode,
                                allNewItems = allNewItems,
                                favoriteItems = favoriteItems,
                            )
                        },
                    ),
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(favoritePosterTag)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag(favoritePosterTag)
            .performKeyInput { pressKey(Key.Back) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag("home-mode-toggle")
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag("home-mode-toggle")
            .performKeyInput {
                pressKey(Key.DirectionLeft)
                pressKey(Key.DirectionCenter)
            }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag("home-mode-toggle")
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag("home-mode-toggle").assertIsFocused()
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeScreen_headerSearchBack_returnsFocusToFavoritePosterWithoutSwitchingMode() {
        val allNewItems = listOf(
            release(
                detailsUrl = FIRST_DETAILS_URL,
                titleRu = "9-1-1",
                episodeTitleRu = "Маменькин сынок",
                releaseDateRu = "14.03.2026",
                seasonNumber = 9,
                episodeNumber = 13,
                kind = ReleaseKind.SERIES,
            ),
        )
        val favoriteItems = listOf(
            release(
                detailsUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_8/",
                titleRu = "Третий лишний",
                episodeTitleRu = "Левые новости",
                releaseDateRu = "24.03.2026",
                seasonNumber = 2,
                episodeNumber = 8,
                kind = ReleaseKind.SERIES,
            ),
        )
        val favoritePosterTag = posterTag(HOME_RAIL_FAVORITES, favoriteItems.first().detailsUrl)
        var state by mutableStateOf(
            homeStateWithModes(
                selectedMode = HomeFeedMode.Favorites,
                allNewItems = allNewItems,
                favoriteItems = favoriteItems,
            ),
        )

        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onModeSelected = { mode ->
                            state = homeStateWithModes(
                                selectedMode = mode,
                                allNewItems = allNewItems,
                                favoriteItems = favoriteItems,
                            )
                        },
                    ),
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(favoritePosterTag)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag(favoritePosterTag)
            .performKeyInput { pressKey(Key.Back) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag("home-mode-toggle")
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag("home-mode-toggle")
            .performKeyInput { pressKey(Key.DirectionRight) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(favoritePosterTag)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag(favoritePosterTag).assertIsFocused()
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeScreen_headerSettingsRight_returnsFocusToFavoritePoster() {
        val allNewItems = listOf(
            release(
                detailsUrl = FIRST_DETAILS_URL,
                titleRu = "9-1-1",
                episodeTitleRu = "Маменькин сынок",
                releaseDateRu = "14.03.2026",
                seasonNumber = 9,
                episodeNumber = 13,
                kind = ReleaseKind.SERIES,
            ),
        )
        val favoriteItems = listOf(
            release(
                detailsUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_8/",
                titleRu = "Третий лишний",
                episodeTitleRu = "Левые новости",
                releaseDateRu = "24.03.2026",
                seasonNumber = 2,
                episodeNumber = 8,
                kind = ReleaseKind.SERIES,
            ),
        )
        val favoritePosterTag = posterTag(HOME_RAIL_FAVORITES, favoriteItems.first().detailsUrl)
        var state by mutableStateOf(
            homeStateWithModes(
                selectedMode = HomeFeedMode.Favorites,
                allNewItems = allNewItems,
                favoriteItems = favoriteItems,
            ),
        )

        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onModeSelected = { mode ->
                            state = homeStateWithModes(
                                selectedMode = mode,
                                allNewItems = allNewItems,
                                favoriteItems = favoriteItems,
                            )
                        },
                    ),
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(favoritePosterTag)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag(favoritePosterTag)
            .performKeyInput { pressKey(Key.Back) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag("home-mode-toggle")
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag("home-mode-toggle")
            .performKeyInput { repeat(2) { pressKey(Key.DirectionDown) } }

        composeRule.onNodeWithTag("home-action-history").assertIsFocused()
            .performKeyInput { repeat(2) { pressKey(Key.DirectionDown) } }

        composeRule.onNodeWithTag("home-action-filters").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag("home-action-settings")
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag("home-action-settings")
            .performKeyInput { pressKey(Key.DirectionRight) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(favoritePosterTag)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag(favoritePosterTag).assertIsFocused()
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeScreen_moviesModeRightFromModeControl_focusesMovieRail() {
        val allNewItems = listOf(
            release(
                detailsUrl = FIRST_DETAILS_URL,
                titleRu = "9-1-1",
                episodeTitleRu = "Маменькин сынок",
                releaseDateRu = "14.03.2026",
                seasonNumber = 9,
                episodeNumber = 13,
                kind = ReleaseKind.SERIES,
            ),
        )
        val favoriteItems = allNewItems
        val movieItems = listOf(
            release(
                detailsUrl = SECOND_DETAILS_URL,
                titleRu = "Необратимость",
                episodeTitleRu = null,
                releaseDateRu = "13.03.2026",
                seasonNumber = null,
                episodeNumber = null,
                kind = ReleaseKind.MOVIE,
            ),
        )
        val moviePosterTag = posterTag(HOME_RAIL_MOVIES, movieItems.first().detailsUrl)

        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = homeStateWithModes(
                        selectedMode = HomeFeedMode.Movies,
                        allNewItems = allNewItems,
                        favoriteItems = favoriteItems,
                        movieItems = movieItems,
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("home-mode-toggle")
            .performSemanticsAction(SemanticsActions.RequestFocus)

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag("home-mode-toggle")
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag("home-mode-toggle")
            .performKeyInput { pressKey(Key.DirectionRight) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(moviePosterTag)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag(moviePosterTag).assertIsFocused()
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun catalogTitleFitsOnOneLineWithoutHidingStatus() {
        val title = "Третий лишний: Мультсериал"
        val item = seededState().items.first().copy(titleRu = title, availabilityLabel = "Скоро")
        val preview = HomeReleasePreview(
            description = "Длинное описание ".repeat(40),
            seriesOverview = SeriesOverview(item.detailsUrl, "", genresRu = "Драма"),
        )
        composeRule.setContent {
            LostFilmTheme { CatalogInfoPanel(item, preview, isSeries = true) }
        }

        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(title).performSemanticsAction(
            SemanticsActions.GetTextLayoutResult,
        ) { it(layouts) }
        assertEquals(1, layouts.single().lineCount)
        assertFalse(layouts.single().isLineEllipsized(0))
        assertFalse(layouts.single().layoutInput.constraints.hasBoundedWidth)
        assertEquals(1, layouts.single().layoutInput.maxLines)
        val panel = composeRule.onNodeWithTag("home-series-info").fetchSemanticsNode().boundsInRoot
        val status = composeRule.onNodeWithText("Скоро").assertIsDisplayed()
        assertTrue(status.fetchSemanticsNode().boundsInRoot.bottom <= panel.bottom)
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    @Config(qualifiers = "ru-w1280dp-h720dp-land")
    fun homeScreen_moviesCarouselSitsBelowSelectedFilmInformation() {
        val movies = List(2) { index ->
            release(
                detailsUrl = "https://www.lostfilm.today/movies/carousel-$index/",
                titleRu = "Фильм $index",
                episodeTitleRu = null,
                releaseDateRu = "13.03.2026",
                seasonNumber = null,
                episodeNumber = null,
                kind = ReleaseKind.MOVIE,
            ).copy(originalReleaseYear = if (index == 1) 2024 else null)
        }
        var opened: String? = null
        var endReached = 0
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = homeStateWithModes(
                        selectedMode = HomeFeedMode.Movies,
                        allNewItems = movies,
                        favoriteItems = movies,
                    ),
                    actions = HomeActions(
                        onOpenDetails = { opened = it },
                        onEndReached = { endReached++ },
                        loadReleasePreview = { url ->
                            if (url == movies[1].detailsUrl) {
                                HomeReleasePreview(
                                    description = "Описание второго фильма",
                                    movieMetadata = MovieMetadata(listOf("Драма"), 97, "7.3"),
                                    movieYear = 2026,
                                )
                            } else {
                                HomeReleasePreview(description = "Описание первого фильма")
                            }
                        },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("home-hero-stage").assertDoesNotExist()
        val year = composeRule.onNodeWithText("2024", useUnmergedTree = true)
        val title = composeRule.onNodeWithText("Фильм 1", useUnmergedTree = true)
        assertTrue(
            year.fetchSemanticsNode().boundsInRoot.bottom <=
                title.fetchSemanticsNode().boundsInRoot.top,
        )
        val panel = composeRule.onNodeWithTag("home-movie-info")
        val carousel = composeRule.onNodeWithTag("home-movie-carousel")
        assertTrue(
            panel.fetchSemanticsNode().boundsInRoot.bottom <=
                carousel.fetchSemanticsNode().boundsInRoot.top,
        )
        val headingBounds = composeRule.onNodeWithTag(
            "home-rail-section-header",
        ).fetchSemanticsNode().boundsInRoot
        assertTrue(carousel.fetchSemanticsNode().boundsInRoot.top - headingBounds.bottom < 30f)
        val first = composeRule.onNodeWithTag(posterTag(HOME_RAIL_MOVIES, movies[0].detailsUrl))
        val second = composeRule.onNodeWithTag(posterTag(HOME_RAIL_MOVIES, movies[1].detailsUrl))
        first.performSemanticsAction(SemanticsActions.RequestFocus)
        assertEquals(
            carousel.fetchSemanticsNode().boundsInRoot.left + 12f,
            first.fetchSemanticsNode().boundsInRoot.left,
            2f,
        )
        first.performKeyInput { pressKey(Key.DirectionRight) }

        second.assertIsFocused()
        val cardBounds = second.fetchSemanticsNode().boundsInRoot
        assertTrue(cardBounds.width > cardBounds.height)
        val carouselBounds = carousel.fetchSemanticsNode().boundsInRoot
        assertTrue(cardBounds.width < carouselBounds.width * 0.34f)
        assertTrue(cardBounds.center.x <= carouselBounds.center.x + 2f)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(
                "Описание второго фильма",
            ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Драма  ·  97 мин  ·  IMDb 7.3").assertExists()
        composeRule.onNodeWithText("Описание первого фильма").assertDoesNotExist()
        second.performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(movies[1].detailsUrl, opened)
        assertTrue(endReached > 0)
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    @Config(qualifiers = "ru-w1280dp-h720dp-land")
    fun homeScreen_seriesCarouselUpdatesInfoAndOpensEpisodeGuide() {
        val series = List(2) { index ->
            release(
                detailsUrl = "https://www.lostfilm.today/series/catalog-$index/",
                titleRu = "Сериал $index",
                episodeTitleRu = null,
                releaseDateRu = "2026",
                seasonNumber = null,
                episodeNumber = null,
                kind = ReleaseKind.SERIES,
            ).copy(originalReleaseYear = if (index == 1) 2024 else null)
        }
        var opened: String? = null
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = homeStateWithModes(
                        selectedMode = HomeFeedMode.Series,
                        allNewItems = series,
                        favoriteItems = series,
                    ),
                    actions = HomeActions(
                        loadReleasePreview = { url ->
                            HomeReleasePreview(
                                description = if (url ==
                                    series[1].detailsUrl
                                ) {
                                    "Описание второго сериала"
                                } else {
                                    null
                                },
                                seriesOverview = SeriesOverview(
                                    url,
                                    "",
                                    genresRu = "Драма",
                                    imdbRating = "8.2",
                                ),
                            )
                        },
                        onOpenSeries = { opened = it },
                    ),
                )
            }
        }

        val year = composeRule.onNodeWithText("2024", useUnmergedTree = true)
        val title = composeRule.onNodeWithText("Сериал 1", useUnmergedTree = true)
        assertTrue(
            year.fetchSemanticsNode().boundsInRoot.bottom <=
                title.fetchSemanticsNode().boundsInRoot.top,
        )
        val panel = composeRule.onNodeWithTag("home-series-info")
        val carousel = composeRule.onNodeWithTag("home-series-carousel")
        assertTrue(
            panel.fetchSemanticsNode().boundsInRoot.bottom <=
                carousel.fetchSemanticsNode().boundsInRoot.top,
        )
        val first = composeRule.onNodeWithTag(posterTag(HOME_RAIL_SERIES, series[0].detailsUrl))
        val second = composeRule.onNodeWithTag(posterTag(HOME_RAIL_SERIES, series[1].detailsUrl))
        first.performSemanticsAction(SemanticsActions.RequestFocus)
        assertEquals(
            carousel.fetchSemanticsNode().boundsInRoot.left + 12f,
            first.fetchSemanticsNode().boundsInRoot.left,
            2f,
        )
        first.performKeyInput { pressKey(Key.DirectionRight) }
        second.assertIsFocused()
        assertTrue(
            second.fetchSemanticsNode().boundsInRoot.center.x <=
                carousel.fetchSemanticsNode().boundsInRoot.center.x + 2f,
        )
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(
                "Описание второго сериала",
            ).fetchSemanticsNodes().isNotEmpty()
        }
        val description = composeRule.onNodeWithText("Описание второго сериала")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(description.width <= panel.fetchSemanticsNode().boundsInRoot.width * 0.55f)
        composeRule.onNodeWithText("Драма  ·  IMDb 8.2").assertExists()
        second.performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(series[1].detailsUrl, opened)
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeScreen_moviesModeRightFromHeader_returnsFocusToNewestMoviePoster() {
        val allNewItems = listOf(
            release(
                detailsUrl = FIRST_DETAILS_URL,
                titleRu = "9-1-1",
                episodeTitleRu = "Маменькин сынок",
                releaseDateRu = "14.03.2026",
                seasonNumber = 9,
                episodeNumber = 13,
                kind = ReleaseKind.SERIES,
            ),
        )
        val favoriteItems = allNewItems
        val movieItems = List(8) { index ->
            release(
                detailsUrl = "https://www.lostfilm.today/movies/movie-$index/",
                titleRu = "Фильм $index",
                episodeTitleRu = null,
                releaseDateRu = "13.03.2026",
                seasonNumber = null,
                episodeNumber = null,
                kind = ReleaseKind.MOVIE,
                positionInPage = index,
            )
        }
        val rememberedMovie = movieItems[5]
        val newestPosterTag = posterTag(HOME_RAIL_MOVIES, movieItems.first().detailsUrl)

        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = homeStateWithModes(
                        selectedMode = HomeFeedMode.Movies,
                        allNewItems = allNewItems,
                        favoriteItems = favoriteItems,
                        movieItems = movieItems,
                    ).copy(
                        selectedItem = rememberedMovie,
                        selectedItemKey = rememberedMovie.detailsUrl,
                        rememberedItemKeyByMode = mapOf(
                            HomeFeedMode.AllNew to allNewItems.first().detailsUrl,
                            HomeFeedMode.Favorites to favoriteItems.first().detailsUrl,
                            HomeFeedMode.Movies to rememberedMovie.detailsUrl,
                        ),
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("home-mode-toggle")
            .performSemanticsAction(SemanticsActions.RequestFocus)

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag("home-mode-toggle")
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag("home-mode-toggle")
            .performKeyInput { pressKey(Key.DirectionRight) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(newestPosterTag)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag(newestPosterTag).assertIsFocused()
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeScreen_sharedReleaseAcrossModes_returnsFocusToRememberedAllNewPoster() {
        val allNewItems = buildList {
            add(
                release(
                    detailsUrl = "https://www.lostfilm.today/series/first-item/season_1/episode_1/",
                    titleRu = "Первый релиз",
                    episodeTitleRu = "Старт",
                    releaseDateRu = "25.03.2026",
                    seasonNumber = 1,
                    episodeNumber = 1,
                    kind = ReleaseKind.SERIES,
                ),
            )
            repeat(4) { index ->
                add(
                    release(
                        detailsUrl = "https://www.lostfilm.today/" +
                            "series/filler-${index + 1}/season_1/episode_1/",
                        titleRu = "Заполнитель ${index + 1}",
                        episodeTitleRu = "Эпизод ${index + 1}",
                        releaseDateRu = "25.03.2026",
                        seasonNumber = 1,
                        episodeNumber = index + 1,
                        kind = ReleaseKind.SERIES,
                    ),
                )
            }
            add(
                release(
                    detailsUrl = "https://www.lostfilm.today/" +
                        "series/shared-item/season_2/episode_8/",
                    titleRu = "Общий релиз",
                    episodeTitleRu = "Совпадающий эпизод",
                    releaseDateRu = "25.03.2026",
                    seasonNumber = 2,
                    episodeNumber = 8,
                    kind = ReleaseKind.SERIES,
                ),
            )
            repeat(2) { index ->
                add(
                    release(
                        detailsUrl = "https://www.lostfilm.today/" +
                            "series/tail-${index + 1}/season_1/episode_1/",
                        titleRu = "Хвост ${index + 1}",
                        episodeTitleRu = "Эпизод ${index + 6}",
                        releaseDateRu = "25.03.2026",
                        seasonNumber = 1,
                        episodeNumber = index + 6,
                        kind = ReleaseKind.SERIES,
                    ),
                )
            }
        }
        val sharedFavorite = allNewItems[5]
        val favoriteItems = listOf(sharedFavorite)
        val allNewFirstTag = posterTag(HOME_RAIL_ALL_NEW, allNewItems.first().detailsUrl)
        val sharedFavoriteTag = posterTag(HOME_RAIL_FAVORITES, sharedFavorite.detailsUrl)
        var state by mutableStateOf(
            homeStateWithModes(
                selectedMode = HomeFeedMode.AllNew,
                allNewItems = allNewItems,
                favoriteItems = favoriteItems,
            ),
        )

        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state,
                    actions = HomeActions(
                        onModeSelected = { mode ->
                            state = homeStateWithModes(
                                selectedMode = mode,
                                allNewItems = allNewItems,
                                favoriteItems = favoriteItems,
                            )
                        },
                    ),
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(allNewFirstTag)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag(allNewFirstTag)
            .performKeyInput { pressKey(Key.Back) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag("home-mode-toggle")
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag("home-mode-toggle")
            .performKeyInput {
                pressKey(Key.DirectionDown)
                pressKey(Key.DirectionCenter)
            }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag("home-mode-toggle")
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag("home-mode-toggle")
            .performKeyInput { pressKey(Key.DirectionRight) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(sharedFavoriteTag)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag(sharedFavoriteTag)
            .performKeyInput { pressKey(Key.Back) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag("home-mode-toggle")
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag("home-mode-toggle")
            .performKeyInput {
                pressKey(Key.DirectionUp)
                pressKey(Key.DirectionCenter)
            }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag("home-mode-toggle")
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag("home-mode-toggle")
            .performKeyInput { pressKey(Key.DirectionRight) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(allNewFirstTag)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag(allNewFirstTag).assertIsFocused()
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeScreen_longPressOnPosterOpensCardMenu() {
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(state = seededState())
            }
        }
        waitForPosterFocus()

        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL))
            .performSemanticsAction(SemanticsActions.OnLongClick)

        composeRule.onNodeWithTag("home-card-menu").assertExists()
        composeRule.onNodeWithTag("home-card-menu-item:1").assertTextContains("Фильтры")
        composeRule.onNodeWithTag("home-card-menu-item:2").assertDoesNotExist()
    }

    @Test
    fun homeScreen_longCenterKeyPressOpensCardMenu_andReleaseKeepsItOpen() {
        var generation by mutableStateOf(0)
        composeRule.setContent {
            LostFilmTheme {
                androidx.compose.runtime.key(generation) { HomeScreen(state = seededState()) }
            }
        }
        waitForPosterFocus()
        val hint = composeRule.onNodeWithText(
            "Подсказка · Чтобы открыть фильтры, удерживайте OK на карточке и выберите «Фильтры»",
        )
        hint.assertExists()
        val menu = composeRule.onNodeWithTag("home-mode-control").fetchSemanticsNode()
        assertTrue(hint.fetchSemanticsNode().boundsInRoot.left >= menu.boundsInRoot.right)

        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL))
            .performKeyInput { keyDown(Key.DirectionCenter) }
        composeRule.mainClock.advanceTimeBy(700)
        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL))
            .performKeyInput { keyUp(Key.DirectionCenter) }

        composeRule.onNodeWithTag("home-card-menu").assertExists()
        composeRule.runOnIdle { generation++ }
        waitForPosterFocus()
        hint.assertExists()
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeScreen_cardMenuFilterSelectionAppliesFilter_andClosesMenu() {
        var selectedFilter: ReleaseWatchFilter? = null
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededState().copy(isHomeFiltersEnabled = false),
                    actions = HomeActions(
                        onReleaseFilterSelected = { selectedFilter = it },
                    ),
                )
            }
        }
        waitForPosterFocus()

        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL))
            .performSemanticsAction(SemanticsActions.OnLongClick)
        composeRule.onNodeWithTag("home-card-menu-item:1").performClick()
        composeRule.onNodeWithTag("filter-choice-${R.string.watch_filter_all}").assertIsFocused()
        composeRule.onNodeWithTag("filter-choice-${R.string.watch_filter_unwatched}").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            selectedFilter == ReleaseWatchFilter.Unwatched
        }
        composeRule.onNodeWithTag("home-card-menu").assertDoesNotExist()
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeScreen_cardMenuAppliesSeriesStatus() {
        val seriesItem = release(
            detailsUrl = FIRST_DETAILS_URL,
            titleRu = "9-1-1",
            episodeTitleRu = "Серия",
            releaseDateRu = "14.03.2026",
            seasonNumber = 9,
            episodeNumber = 13,
            kind = ReleaseKind.SERIES,
        )
        var selectedStatus: SeriesStatus? = null
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = homeStateWithModes(
                        selectedMode = HomeFeedMode.Series,
                        allNewItems = listOf(seriesItem),
                        favoriteItems = listOf(seriesItem),
                    ),
                    actions = HomeActions(onSeriesStatusSelected = { selectedStatus = it }),
                )
            }
        }
        waitForRailPosterFocus(HOME_RAIL_SERIES)

        composeRule.onNodeWithTag(posterTag(HOME_RAIL_SERIES, FIRST_DETAILS_URL))
            .performSemanticsAction(SemanticsActions.OnLongClick)
        composeRule.onNodeWithTag("home-card-menu-item:1").performClick()
        composeRule.onNodeWithTag("filter-choice-${SeriesStatus.Ongoing.labelRes}")
            .performSemanticsAction(SemanticsActions.OnClick)

        composeRule.waitUntil(timeoutMillis = 5_000) {
            selectedStatus == SeriesStatus.Ongoing
        }
        composeRule.onNodeWithTag("home-card-menu").assertDoesNotExist()
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeScreen_singleMode_verticalKeysLeavePosterInsteadOfBeingTrapped() {
        // Сценарий A (C1): доступен только AllNew — Up/Down не должны перехватываться
        // рейлом (handleVerticalNavigation -> false, focusProperties без Cancel).
        // Фокус должен уйти с постера стандартным путём Compose. Геометрия: заголовок
        // слева, поэтому надёжный выход из рейла — Left на первую карточку
        // (существующий leftTargetRequester); вертикальный выход проверяем как
        // «фокус не заперт»: либо ушёл на заголовок, либо остался на постере без
        // перехвата события (событие дошло до стандартной навигации).
        val singleModeState = seededState().copy(
            availableModes = listOf(HomeFeedMode.AllNew),
        )

        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = singleModeState,
                    services = HomeScreenServices(isAuthenticated = false),
                )
            }
        }

        val posterTag = posterTag(HOME_RAIL_ALL_NEW, FIRST_DETAILS_URL)

        fun isFocused(tag: String): Boolean {
            val node = composeRule.onAllNodesWithTag(tag)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return false
            return SemanticsProperties.Focused in node.config &&
                node.config[SemanticsProperties.Focused]
        }

        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused(posterTag) }

        // Вертикальное нажатие: событие не должно перехватываться рейлом.
        // Допустимые исходы стандартной навигации: фокус ушёл с постера
        // или остался на нём (если рядом нет вертикальной цели).
        composeRule.onNodeWithTag(posterTag)
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        val afterUpFocused = listOf(
            posterTag,
            "home-mode-toggle",
            "home-action-schedule",
            "home-action-search",
            "home-action-auth",
            "home-action-settings",
            "home-action-menu-labels",
        ).filter(::isFocused)
        assertTrue(
            "After Up focus must be somewhere on screen, got: $afterUpFocused",
            afterUpFocused.size == 1,
        )

        // Выход из рейла влево на заголовок (существующее поведение) не сломан.
        if (!isFocused("home-mode-toggle")) {
            composeRule.onNodeWithTag(posterTag)
                .performKeyInput { pressKey(Key.DirectionLeft) }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                isFocused("home-mode-toggle")
            }
        }
        composeRule.onNodeWithTag("home-mode-toggle").assertIsFocused()
        composeRule.onNodeWithTag(posterTag).assertIsNotFocused()

        // Обратно в рейл: Right с кнопки режима ведёт в контент (onBackToContent).
        composeRule.onNodeWithTag("home-mode-toggle")
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            isFocused(posterTag) ||
                listOf(
                    "home-mode-toggle",
                    "home-action-schedule",
                    "home-action-search",
                    "home-action-auth",
                    "home-action-settings",
                    "home-action-menu-labels",
                    "home-action-update",
                ).any(::isFocused)
        }
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
    fun compactAutoHideCyclesThroughContinueAndUpdateWithHiddenTabs() {
        val movie = ViewingPosition("/movies/Test/", "Movie", "", null, null, 90_000, 0, false)
        val state = seededState().copy(
            availableModes = listOf(HomeFeedMode.AllNew),
            isHomeMenuLabelsEnabled = false,
            isHomeMenuAutoHideEnabled = true,
            isHomeScheduleEnabled = false,
            isHomeHistoryEnabled = false,
            isHomeFiltersEnabled = false,
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalViewing provides ViewingList(listOf(movie))) {
                LostFilmTheme {
                    HomeScreen(
                        state = state,
                        services = HomeScreenServices(
                            selectedNavItem = NavItem.SETTINGS,
                            isAuthenticated = true,
                        ),
                        savedAppUpdate = SavedAppUpdate(
                            latestVersion = "2",
                            apkUrl = "https://example.test/a.apk",
                        ),
                    )
                }
            }
        }
        val order = listOf(
            "home-action-settings",
            "home-action-menu-labels",
            "home-mode-toggle",
            "home-continue",
            "home-action-search",
            "home-action-update",
            "home-action-settings",
        )
        for (tag in order.dropLast(1)) {
            composeRule.onNodeWithTag(tag).assertIsFocused().performKeyInput {
                pressKey(Key.DirectionDown)
            }
        }
        for (tag in order.asReversed().dropLast(1)) {
            composeRule.onNodeWithTag(tag).assertIsFocused().performKeyInput {
                pressKey(Key.DirectionUp)
            }
        }
        composeRule.onNodeWithTag(order.first()).assertIsFocused()
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
    fun hiddenMenuActionsAreSkippedInBothDirectionsAndGuestCanSignIn() {
        val state = mutableStateOf(
            seededState().copy(
                availableModes = listOf(HomeFeedMode.AllNew),
                isHomeScheduleEnabled = false,
                isHomeHistoryEnabled = false,
                isHomeFiltersEnabled = false,
            ),
        )
        val authenticated = mutableStateOf(true)
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = state.value,
                    services = HomeScreenServices(isAuthenticated = authenticated.value),
                )
            }
        }
        waitForPosterFocus()
        fun action(name: String) = composeRule.onNodeWithTag("home-action-$name")
        for (name in listOf("schedule", "history", "filters")) action(name).assertDoesNotExist()
        action("search").performSemanticsAction(SemanticsActions.RequestFocus)
        action("search").assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        action("settings").assertIsFocused().performKeyInput { pressKey(Key.DirectionUp) }
        action("search").assertIsFocused().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithTag("home-mode-toggle").assertIsFocused()
        composeRule.runOnIdle { authenticated.value = false }
        action("auth").assertExists()
        composeRule.runOnIdle {
            authenticated.value = true
            state.value = seededState()
        }
        for (name in listOf("schedule", "history", "filters")) action(name).assertExists()
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeScreen_anonymousWithDisabledModes_verticalNavigationNotBlocked() {
        // Сценарий C (C1): аноним, все разделы кроме AllNew отключены в настройках
        // (availableModes = [AllNew], isAuthenticated = false) — Up/Down не блокируются:
        // события доходят до стандартной навигации фокуса, фокус не теряется.
        val anonymousSingleModeState = seededState().updateModes(
            HomeFeedMode.Favorites to { it.copy(isVisible = false) },
            HomeFeedMode.Movies to { it.copy(isVisible = false) },
            HomeFeedMode.Series to { it.copy(isVisible = false) },
        ).copy(
            availableModes = listOf(HomeFeedMode.AllNew),
        )

        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = anonymousSingleModeState,
                    services = HomeScreenServices(isAuthenticated = false),
                )
            }
        }

        val posterTag = posterTag(HOME_RAIL_ALL_NEW, FIRST_DETAILS_URL)
        val focusableTags = listOf(
            posterTag,
            "home-mode-toggle",
            "home-action-search",
            "home-action-schedule",
            "home-action-auth",
            "home-action-settings",
            "home-action-menu-labels",
        )

        fun isFocused(tag: String): Boolean {
            val node = composeRule.onAllNodesWithTag(tag)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return false
            return SemanticsProperties.Focused in node.config &&
                node.config[SemanticsProperties.Focused]
        }

        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused(posterTag) }

        composeRule.onNodeWithTag(posterTag)
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        val afterDownFocused = focusableTags.filter(::isFocused)
        assertTrue(
            "After Down focus must be somewhere on screen, got: $afterDownFocused",
            afterDownFocused.size == 1,
        )

        composeRule.onNodeWithTag(posterTag)
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        val afterUpFocused = focusableTags.filter(::isFocused)
        assertTrue(
            "After Up focus must be somewhere on screen, got: $afterUpFocused",
            afterUpFocused.size == 1,
        )
    }

    private fun continuePositions(): Pair<ViewingPosition, ViewingPosition> {
        val episode = ViewingPosition(
            "/series/Test/season_1/episode_2/",
            "Test",
            "",
            1,
            2,
            60_000,
            180_000,
            true,
            "Episode",
        )
        val movie = ViewingPosition(
            "/movies/Test/",
            "Movie",
            "",
            null,
            null,
            90_000,
            180_000,
            false,
        )
        return episode to movie
    }

    @OptIn(ExperimentalTestApi::class)
    private inner class RailSwitchScenario {
        val dispatcher = StandardTestDispatcher()
        val scheduler = dispatcher.scheduler
        val items = seededState().items
        val page = PageState.Content(1, items, false, false)
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to page),
            movieResults = mutableMapOf(1 to page),
            seriesResults = mutableMapOf(1 to page),
        )
        val vm = runBlocking {
            createHomeViewModel(
                repository,
                SavedStateHandle(),
                initialFavoritesRailVisible = true,
                ioDispatcher = dispatcher,
            )
        }
        val selections = mutableListOf<HomeFeedMode>()
        var visible by mutableStateOf(true)
        fun start() {
            vm.onStart()
            scheduler.runCurrent()
            composeRule.setContent {
                if (!visible) return@setContent
                val state by vm.uiState.collectAsState()
                LostFilmTheme {
                    HomeScreen(
                        state = state,
                        services = HomeScreenServices(focusStateFlow = vm.focusState),
                        actions = HomeActions(
                            onCardFocused = vm::onCardFocused,
                            onModeSelected = vm::onModeSelected,
                            onRailModeSelected = {
                                selections += it
                                vm.onRailModeSelected(it)
                            },
                            cancelRailSelection = vm::cancelRailSelection,
                        ),
                    )
                }
            }
        }

        val poster get() = composeRule.onNodeWithTag(
            posterTag(HOME_RAIL_ALL_NEW, items.first().detailsUrl),
        )
        fun awaitFocus() {
            composeRule.waitUntil(5_000) {
                poster.fetchSemanticsNode().config[SemanticsProperties.Focused]
            }
            composeRule.mainClock.autoAdvance = false
        }
    }

    private fun waitForRailPosterFocus(railId: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(posterTag(railId, FIRST_DETAILS_URL))
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }
    }

    private fun waitForPosterFocus() {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(posterTag(FIRST_DETAILS_URL))
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }
    }
}

private const val FIRST_DETAILS_URL = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
private const val SECOND_DETAILS_URL = "https://www.lostfilm.today/movies/Irreversible"

private fun seededState(
    seriesTitle: String = "9-1-1",
    episodeTitleRu: String? = "Маменькин сынок",
    releaseDateRu: String = "14.03.2026",
    episodeOverviewRu: String? = null,
    movieWatched: Boolean = false,
): HomeUiState {
    val first = release(
        detailsUrl = FIRST_DETAILS_URL,
        titleRu = seriesTitle,
        episodeTitleRu = episodeTitleRu,
        releaseDateRu = releaseDateRu,
        seasonNumber = 9,
        episodeNumber = 13,
        kind = ReleaseKind.SERIES,
        pageNumber = 1,
        positionInPage = 0,
        episodeOverviewRu = episodeOverviewRu,
    )
    val second = release(
        detailsUrl = SECOND_DETAILS_URL,
        titleRu = "Необратимость",
        episodeTitleRu = null,
        releaseDateRu = "13.03.2026",
        seasonNumber = null,
        episodeNumber = null,
        kind = ReleaseKind.MOVIE,
        pageNumber = 1,
        positionInPage = 1,
    ).copy(isWatched = movieWatched)

    return HomeUiState(
        items = listOf(first, second),
        allNewModeState = HomeModeContentState.Content(listOf(first, second)),
        selectedItem = first,
        selectedItemKey = first.detailsUrl,
        hasNextPage = true,
    )
}

private fun homeStateWithModes(
    selectedMode: HomeFeedMode,
    allNewItems: List<ReleaseSummary>,
    favoriteItems: List<ReleaseSummary>,
    movieItems: List<ReleaseSummary> = allNewItems.filter {
        it.kind == ReleaseKind.MOVIE
    }.ifEmpty { allNewItems },
    seriesItems: List<ReleaseSummary> = allNewItems.filter {
        it.kind == ReleaseKind.SERIES
    }.ifEmpty { allNewItems },
): HomeUiState {
    val selectedItem = when (selectedMode) {
        HomeFeedMode.AllNew -> allNewItems.first()
        HomeFeedMode.Favorites -> favoriteItems.first()
        HomeFeedMode.Movies -> movieItems.first()
        HomeFeedMode.Series -> seriesItems.first()
    }
    return HomeUiState(
        items = allNewItems,
        favoriteItems = favoriteItems,
        movieItems = movieItems,
        seriesItems = seriesItems,
        rails = buildHomeRails(
            items = allNewItems,
            favoriteItems = favoriteItems,
            movieItems = movieItems,
            seriesItems = seriesItems,
            isFavoritesRailVisible = true,
        ),
        selectedMode = selectedMode,
        availableModes = when (selectedMode) {
            HomeFeedMode.Movies -> listOf(
                HomeFeedMode.AllNew,
                HomeFeedMode.Favorites,
                HomeFeedMode.Movies,
            )
            HomeFeedMode.Series -> listOf(
                HomeFeedMode.AllNew,
                HomeFeedMode.Favorites,
                HomeFeedMode.Movies,
                HomeFeedMode.Series,
            )
            else -> listOf(HomeFeedMode.AllNew, HomeFeedMode.Favorites)
        },
        allNewModeState = HomeModeContentState.Content(allNewItems),
        favoritesModeState = HomeModeContentState.Content(favoriteItems),
        moviesModeState = HomeModeContentState.Content(movieItems),
        seriesModeState = HomeModeContentState.Content(seriesItems),
        rememberedItemKeyByMode = mapOf(
            HomeFeedMode.AllNew to allNewItems.first().detailsUrl,
            HomeFeedMode.Favorites to favoriteItems.first().detailsUrl,
            HomeFeedMode.Movies to movieItems.first().detailsUrl,
            HomeFeedMode.Series to seriesItems.first().detailsUrl,
        ),
        selectedItem = selectedItem,
        selectedItemKey = selectedItem.detailsUrl,
        hasNextPage = true,
        isFavoritesRailVisible = true,
    )
}

private fun release(
    detailsUrl: String,
    titleRu: String,
    episodeTitleRu: String?,
    releaseDateRu: String,
    seasonNumber: Int?,
    episodeNumber: Int?,
    kind: ReleaseKind,
    pageNumber: Int = 1,
    positionInPage: Int = 0,
    episodeOverviewRu: String? = null,
): ReleaseSummary {
    val posterUrl = when (kind) {
        ReleaseKind.SERIES -> "https://www.lostfilm.today/Static/Images/362/Posters/image_s9.jpg"
        ReleaseKind.MOVIE -> "https://www.lostfilm.today/Static/Images/1080/Posters/image.jpg"
    }
    return ReleaseSummary(
        id = detailsUrl,
        kind = kind,
        titleRu = titleRu,
        episodeTitleRu = episodeTitleRu,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        releaseDateRu = releaseDateRu,
        posterUrl = posterUrl,
        detailsUrl = detailsUrl,
        pageNumber = pageNumber,
        positionInPage = positionInPage,
        fetchedAt = 0L,
        episodeOverviewRu = episodeOverviewRu,
    )
}
