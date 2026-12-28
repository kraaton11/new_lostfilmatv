package com.kraat.lostfilmnewtv.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.Lifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.kraat.lostfilmnewtv.data.model.LostFilmSearchItem
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.ScheduleDay
import com.kraat.lostfilmnewtv.data.model.ScheduleItem
import com.kraat.lostfilmnewtv.data.model.ScheduleMonth
import com.kraat.lostfilmnewtv.playback.ViewingList
import com.kraat.lostfilmnewtv.playback.ViewingPosition
import com.kraat.lostfilmnewtv.ui.components.LocalViewing
import com.kraat.lostfilmnewtv.ui.home.HOME_RAIL_CONTINUE
import com.kraat.lostfilmnewtv.ui.home.HomeActions
import com.kraat.lostfilmnewtv.ui.home.HomeFeedMode
import com.kraat.lostfilmnewtv.ui.home.HomeModeContentState
import com.kraat.lostfilmnewtv.ui.home.HomeScreen
import com.kraat.lostfilmnewtv.ui.home.HomeUiState
import com.kraat.lostfilmnewtv.ui.home.favoriteFilterOptions
import com.kraat.lostfilmnewtv.ui.home.posterTag
import com.kraat.lostfilmnewtv.ui.schedule.ScheduleScreen
import com.kraat.lostfilmnewtv.ui.schedule.ScheduleUiState
import com.kraat.lostfilmnewtv.ui.search.SearchScreen
import com.kraat.lostfilmnewtv.ui.search.SearchUiState
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
class RemoteRemovalTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val cards = List(5) { i ->
        ReleaseSummary(
            id = "$i",
            kind = ReleaseKind.MOVIE,
            titleRu = "Кино $i",
            episodeTitleRu = null,
            seasonNumber = null,
            episodeNumber = null,
            releaseDateRu = "14.03.2026",
            posterUrl = "",
            detailsUrl = "/movies/$i/",
            pageNumber = 1,
            positionInPage = i,
            fetchedAt = 0L,
        )
    }
    private var opened = ""
    private fun press(key: Key) {
        rule.onNode(isFocused()).assertIsDisplayed().performKeyInput { pressKey(key) }
    }

    private fun tag(name: String) = rule.onNodeWithTag(name).assertIsDisplayed().assertIsFocused()

    private fun home(items: List<ReleaseSummary>, filter: ReleaseWatchFilter) = HomeUiState(
        items = items,
        selectedItem = items.firstOrNull(),
        selectedItemKey = items.firstOrNull()?.detailsUrl,
        hasNextPage = false,
        allNewModeState = if (items.isEmpty()) {
            HomeModeContentState.Empty
        } else {
            HomeModeContentState.Content(items)
        },
    ).copy(newReleaseFilter = filter)

    @Test
    fun middlePosterDisappears() = removePoster(2, 5, false)

    @Test
    fun finalPosterDisappears() = removePoster(4, 5, false)

    @Test
    fun onlyPosterDisappears() = removePoster(0, 1, false)

    @Test
    fun firstContinueDisappears() = removePoster(0, 5, true)

    @Test
    fun middleContinueDisappears() = removePoster(2, 5, true)

    @Test
    fun finalContinueDisappears() = removePoster(4, 5, true)

    @Test
    fun onlyContinueDisappears() = removePoster(0, 1, true)

    @OptIn(ExperimentalTestApi::class)
    private fun removePoster(index: Int, count: Int, resume: Boolean) {
        val items = mutableStateOf(cards.take(count))
        rule.setContent {
            val progress = items.value.takeIf { resume }.orEmpty().map {
                ViewingPosition(it.detailsUrl, it.titleRu, "", null, null, 60_000, 180_000, false)
            }
            CompositionLocalProvider(LocalViewing provides ViewingList(progress)) {
                LostFilmTheme {
                    HomeScreen(
                        state = home(if (resume) cards else items.value, ReleaseWatchFilter.All),
                        actions = HomeActions(onOpenDetails = { opened = it }),
                    )
                }
            }
        }
        tag(posterTag(cards.first().detailsUrl))
        if (resume) {
            press(Key.DirectionDown)
            val first = posterTag(HOME_RAIL_CONTINUE, cards.first().detailsUrl)
            rule.waitUntilExactlyOneExists(hasTestTag(first) and isFocused(), 5_000)
        }
        fun checkCard(i: Int) {
            val url = cards[i].detailsUrl
            tag(if (resume) posterTag(HOME_RAIL_CONTINUE, url) else posterTag(url))
        }
        repeat(index) {
            checkCard(it)
            press(Key.DirectionRight)
        }
        checkCard(index)
        val slot = rule.onNode(isFocused()).fetchSemanticsNode().id
        if (resume) rule.onNode(isFocused()).performSemanticsAction(SemanticsActions.OnLongClick)
        rule.runOnIdle { items.value = items.value - cards[index] }
        rule.mainClock.advanceTimeBy(1_100)
        if (count == 1) {
            tag(if (resume) "home-mode-toggle" else "home-empty-filters")
        } else {
            val next = if (index == count - 1) index - 1 else index + 1
            checkCard(next)
            if (resume &&
                next > index
            ) {
                assertEquals(slot, rule.onNode(isFocused()).fetchSemanticsNode().id)
            }
            press(Key.DirectionCenter)
            rule.runOnIdle { assertEquals(cards[next].detailsUrl, opened) }
        }
    }

    @Test
    fun filtersRestoreMovedPoster() =
        closeFiltersAfterUpdate(listOf(cards[2], cards[1], cards[0]), 2)

    @Test
    fun filtersRestoreNearestPosterAfterLoading() =
        closeFiltersAfterUpdate(cards - cards[2], 3, true)

    @Test
    fun filtersRestoreEmptyAction() = closeFiltersAfterUpdate(emptyList(), null)

    private fun closeFiltersAfterUpdate(
        items: List<ReleaseSummary>,
        expected: Int?,
        loading: Boolean = false,
    ) {
        val state = mutableStateOf(home(cards, ReleaseWatchFilter.All))
        rule.setContent {
            LostFilmTheme { HomeScreen(state = state.value) }
        }
        repeat(2) { press(Key.DirectionRight) }
        tag(posterTag(cards[2].detailsUrl)).performSemanticsAction(SemanticsActions.OnLongClick)
        tag("home-card-menu-item:1").performKeyInput { pressKey(Key.DirectionCenter) }
        rule.onNodeWithTag("home-card-menu").assertDoesNotExist()
        val result = home(items, ReleaseWatchFilter.All)
        rule.runOnIdle {
            state.value = if (loading) {
                home(emptyList(), ReleaseWatchFilter.All).updateMode(HomeFeedMode.AllNew) {
                    it.copy(contentState = HomeModeContentState.Loading)
                }
            } else {
                result
            }
        }
        tag("filter-choice-${favoriteFilterOptions.first().labelRes}").performKeyInput {
            pressKey(Key.Back)
        }
        tag("filter-section-AllNew").performKeyInput { pressKey(Key.Back) }
        rule.onNodeWithTag("home-card-menu").assertDoesNotExist()
        if (loading) rule.runOnIdle { state.value = result }
        if (expected == null) {
            tag("home-empty-filters")
            rule.onNodeWithText("Пока нет новых релизов").assertIsDisplayed()
        } else {
            tag(posterTag(cards[expected].detailsUrl))
        }
    }

    @Test
    fun filteredPagingFailureOffersRetryInsteadOfEmptyResults() {
        val state = home(cards, ReleaseWatchFilter.Watched).updateMode(HomeFeedMode.AllNew) {
            it.copy(pagingErrorMessage = "Сеть недоступна", hasNextPage = true)
        }
        var retries = 0
        rule.setContent {
            LostFilmTheme { HomeScreen(state, HomeActions(onPagingRetry = { retries++ })) }
        }
        rule.onNodeWithTag("home-empty-filters").assertDoesNotExist()
        tag("home-mode-retry-action").performKeyInput { pressKey(Key.DirectionCenter) }
        rule.runOnIdle { assertEquals(1, retries) }
    }

    @Test
    fun emptyFilterCanBeClearedWithCenter() {
        emptyHome()
        press(Key.DirectionCenter)
        tag("filter-choice-${favoriteFilterOptions.last().labelRes}")
            .performKeyInput { repeat(2) { pressKey(Key.DirectionUp) } }
        tag("filter-choice-${favoriteFilterOptions.first().labelRes}")
            .performKeyInput { pressKey(Key.DirectionCenter) }
            .performKeyInput { pressKey(Key.Back) }
        tag("filter-section-AllNew").performKeyInput { pressKey(Key.Back) }
        tag(posterTag(cards.first().detailsUrl))
    }

    @Test
    fun emptyFilterBackReturnsToMenu() {
        emptyHome()
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        tag("home-mode-toggle")
        press(Key.DirectionRight)
        tag("home-empty-filters")
    }

    @Test
    fun backFromOptionsRestoresEmptyButton() {
        emptyHome()
        tag("home-empty-filters")
        press(Key.DirectionCenter)
        tag("filter-choice-${favoriteFilterOptions.last().labelRes}").performKeyInput {
            pressKey(Key.Back)
        }
        tag("filter-section-AllNew").performKeyInput { pressKey(Key.Back) }
        tag("home-empty-filters")
    }

    @Test
    fun menuKeepsFocusWhenPosterDisappears() {
        val items = mutableStateOf(cards)
        rule.setContent {
            LostFilmTheme { HomeScreen(state = home(items.value, ReleaseWatchFilter.All)) }
        }
        tag(posterTag(cards.first().detailsUrl))
        press(Key.DirectionLeft)
        tag("home-mode-toggle")
        rule.runOnIdle { items.value = cards.drop(1) }
        tag("home-mode-toggle")
        press(Key.DirectionRight)
        tag(posterTag(cards[1].detailsUrl))
    }

    @Test
    fun firstPosterReplacesEmptyButton() {
        val items = mutableStateOf(emptyList<ReleaseSummary>())
        rule.setContent {
            LostFilmTheme { HomeScreen(state = home(items.value, ReleaseWatchFilter.All)) }
        }
        tag("home-empty-filters")
        rule.runOnIdle { items.value = cards }
        tag(posterTag(cards.first().detailsUrl))
    }

    @Test
    fun emptyOptionsInTouchMode() {
        emptyHome(touch = true)
        tag("home-empty-filters")
        press(Key.DirectionCenter)
        tag("filter-choice-${favoriteFilterOptions.last().labelRes}")
    }

    @Test
    fun searchInTouchMode() = removeRow(search = true, empty = false, touch = true)

    @Test
    fun scheduleInTouchMode() = removeRow(search = false, empty = false, touch = true)

    private fun content(touch: Boolean, screen: @Composable () -> Unit) {
        val touchMode = object : InputModeManager {
            override val inputMode = InputMode.Touch
            override fun requestInputMode(inputMode: InputMode) = false
        }
        rule.setContent {
            if (touch) {
                CompositionLocalProvider(LocalInputModeManager provides touchMode) { screen() }
            } else {
                screen()
            }
        }
    }

    private fun emptyHome(touch: Boolean = false) {
        val filter = mutableStateOf(ReleaseWatchFilter.Watched)
        content(touch) {
            LostFilmTheme {
                HomeScreen(
                    state = home(cards, filter.value),
                    actions = HomeActions(onReleaseFilterSelected = { filter.value = it }),
                )
            }
        }
        rule.onNodeWithText("Нет просмотренных релизов").assertIsDisplayed()
    }

    @Test
    fun searchMiddleDisappears() = removeRow(true, false)

    @Test
    fun scheduleMiddleDisappears() = removeRow(false, false)

    @Test
    fun searchBecomesEmpty() = removeRow(true, true)

    @Test
    fun scheduleBecomesEmpty() = removeRow(false, true)

    private fun removeRow(search: Boolean, empty: Boolean, touch: Boolean = false) {
        val items = mutableStateOf(cards)
        val today = LocalDate.now()
        content(touch) {
            LostFilmTheme {
                if (search) {
                    val results = items.value.map {
                        LostFilmSearchItem(it.titleRu, targetUrl = it.detailsUrl, kind = it.kind)
                    }
                    SearchScreen(
                        SearchUiState("Кино", "Кино", results),
                        onQueryChanged = {},
                        onSearchTriggered = {},
                        onRetry = {},
                        onOpenItem = { opened = it.targetUrl },
                    )
                } else {
                    val day = ScheduleDay(
                        today,
                        "Сегодня",
                        true,
                        items.value.map { ScheduleItem(it.titleRu, null, it.detailsUrl, it.kind) },
                    )
                    ScheduleScreen(
                        ScheduleUiState(schedule = ScheduleMonth("Месяц", listOf(day))),
                        onRetry = {},
                        onOpenItem = { opened = it.targetUrl },
                    )
                }
            }
        }
        if (search) {
            tag("search-query-input")
            press(Key.DirectionDown)
        }
        repeat(3) { i ->
            rule.onNode(hasText(cards[i].titleRu) and hasClickAction()).assertIsFocused()
            if (i < 2) press(Key.DirectionDown)
        }
        rule.runOnIdle { items.value = if (empty) emptyList() else cards - cards[2] }
        if (empty) {
            if (search) tag("search-query-input") else rule.onNodeWithText("Все").assertIsFocused()
        } else {
            rule.onNode(hasText(cards[3].titleRu) and hasClickAction()).assertIsFocused()
            press(Key.DirectionCenter)
            rule.runOnIdle { assertEquals(cards[3].detailsUrl, opened) }
        }
    }

    @Test
    fun scheduleFarDaySurvivesResumeAndRestoration() {
        val today = LocalDate.now()
        val days = (0..25).map { day ->
            val item = ScheduleItem("Кино $day", null, "/movies/$day/", ReleaseKind.MOVIE)
            ScheduleDay(today.plusDays(day.toLong()), "День $day", day == 0, listOf(item))
        }
        val schedule = mutableStateOf(ScheduleMonth("Месяц", days))
        val restoration = StateRestorationTester(rule)
        restoration.setContent {
            LostFilmTheme {
                val nav = rememberNavController()
                NavHost(nav, startDestination = "schedule") {
                    composable("schedule") {
                        ScheduleScreen(
                            ScheduleUiState(schedule = schedule.value),
                            onRetry = {},
                            onOpenItem = {
                                opened = it.targetUrl
                                nav.navigate("detail")
                            },
                        )
                    }
                    composable("detail") { androidx.compose.material3.Text("Карточка") }
                }
            }
        }
        fun checkDay(day: Int) {
            rule.onNode(hasText("Кино $day") and hasClickAction())
                .assertIsDisplayed().assertIsFocused()
        }
        repeat(20) {
            checkDay(it)
            press(Key.DirectionDown)
        }
        checkDay(20)
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        checkDay(20)
        press(Key.DirectionCenter)
        rule.onNodeWithText("Карточка").assertIsDisplayed()
        rule.runOnIdle {
            assertEquals("/movies/20/", opened)
            rule.activity.onBackPressedDispatcher.onBackPressed()
        }
        checkDay(20)
        rule.runOnIdle {
            schedule.value = ScheduleMonth("Месяц", days.drop(5))
        }
        checkDay(20)
        restoration.emulateSavedInstanceStateRestore()
        checkDay(20)
        press(Key.DirectionDown)
        checkDay(21)
    }

    @Test
    fun searchRightFromEmptyFieldAndBack() {
        rule.setContent {
            LostFilmTheme {
                SearchScreen(SearchUiState(), {}, {}, {}, {})
            }
        }
        tag("search-query-input")
        press(Key.DirectionRight)
        tag("search-submit")
        press(Key.DirectionLeft)
        tag("search-query-input")
    }

    @Test
    fun searchRestoresFarResultWithoutOpeningIt() {
        val rows = (0..40).map {
            LostFilmSearchItem("Фильм $it", targetUrl = "/movies/$it/", kind = ReleaseKind.MOVIE)
        }
        val restoration = StateRestorationTester(rule)
        restoration.setContent {
            LostFilmTheme {
                SearchScreen(
                    SearchUiState("Фильм", "Фильм", rows),
                    onQueryChanged = {},
                    onSearchTriggered = {},
                    onRetry = {},
                    onOpenItem = { opened = it.targetUrl },
                )
            }
        }
        tag("search-query-input")
        for (index in 0..20) {
            press(Key.DirectionDown)
            tag("search-result-$index")
        }
        restoration.emulateSavedInstanceStateRestore()
        tag("search-result-20")
        press(Key.DirectionDown)
        tag("search-result-21")
        press(Key.DirectionCenter)
        rule.runOnIdle { assertEquals("/movies/21/", opened) }
    }

    @Test
    fun searchRightMovesCursorBeforeLeavingField() {
        rule.setContent {
            LostFilmTheme {
                SearchScreen(SearchUiState("Я"), {}, {}, {}, {})
            }
        }
        tag("search-query-input")
        press(Key.DirectionRight)
        tag("search-query-input")
        press(Key.DirectionRight)
        tag("search-submit")
    }

    @Test
    fun searchCenterReopensDismissedKeyboard() {
        var shows = 0
        val keyboard = object : SoftwareKeyboardController {
            override fun show() {
                shows++
            }

            override fun hide() = Unit
        }
        rule.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                LostFilmTheme {
                    SearchScreen(SearchUiState(), {}, {}, {}, {})
                }
            }
        }
        tag("search-query-input")
        val initial = rule.runOnIdle { shows }
        press(Key.DirectionCenter)
        rule.runOnIdle { assertEquals(initial + 1, shows) }
        tag("search-query-input")
    }
}
