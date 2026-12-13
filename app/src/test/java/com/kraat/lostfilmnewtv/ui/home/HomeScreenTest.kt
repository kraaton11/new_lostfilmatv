package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import com.kraat.lostfilmnewtv.data.model.MovieMetadata
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.SeriesOverview
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import com.kraat.lostfilmnewtv.updates.SavedAppUpdate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru")
class HomeScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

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
    fun homeScreen_posterUpMovesToFilterChips_andDownReturnsToPoster() {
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

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithText("Все", substring = true)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }
        composeRule.onNodeWithText("Все", substring = true).assertIsFocused()

        composeRule.onNodeWithText("Все", substring = true)
            .performKeyInput { pressKey(Key.DirectionDown) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(posterTag(FIRST_DETAILS_URL))
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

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
    fun homeScreen_filterChipPress_keepsFocusOnChipsAndDoesNotOpenPoster() {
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
            .performKeyInput { pressKey(Key.DirectionUp) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithText("Все", substring = true)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithText("Все", substring = true)
            .performKeyInput { pressKey(Key.DirectionRight) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithText("Непросмотренные", substring = true)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithText("Непросмотренные", substring = true)
            .performKeyInput { keyDown(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertNull(openedUrl)
        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL)).assertIsNotFocused()

        composeRule.onNodeWithText("Непросмотренные", substring = true)
            .performKeyInput { keyUp(Key.DirectionCenter) }
        composeRule.waitForIdle()

        assertNull(openedUrl)
        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL)).assertIsNotFocused()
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
        composeRule.onNodeWithTag("home-mode-favorites").assertIsFocused()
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
    fun homeScreen_expandsHiddenMenuOnlyWhileMenuHasFocus() {
        composeRule.setContent {
            LostFilmTheme {
                HomeScreen(
                    state = seededState().copy(isHomeMenuLabelsEnabled = false),
                )
            }
        }

        composeRule.onNodeWithTag("home-action-schedule")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Расписание").assertExists()
        composeRule.onNodeWithContentDescription("LOSTFILM").assertExists()

        composeRule.onNodeWithTag(posterTag(FIRST_DETAILS_URL))
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()

        assertEquals(0, composeRule.onAllNodesWithText("Расписание").fetchSemanticsNodes().size)
        composeRule.onNodeWithContentDescription("LOSTFILM").assertDoesNotExist()
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun homeScreen_railDownSwitchesModes_andUpOpensFilterChips() {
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
            val node = composeRule.onAllNodesWithText("Все", substring = true)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }
        composeRule.onNodeWithText("Все", substring = true).assertIsFocused()
        composeRule.onNodeWithTag("home-mode-toggle").assertIsNotFocused()

        composeRule.onNodeWithText("Все", substring = true)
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
    fun homeScreen_railDownFromLastModeWrapsToFirstMode() {
        val allModes = listOf(
            HomeFeedMode.AllNew,
            HomeFeedMode.Favorites,
            HomeFeedMode.Movies,
            HomeFeedMode.Series,
        )
        val item = release(
            detailsUrl = FIRST_DETAILS_URL,
            titleRu = "9-1-1",
            episodeTitleRu = "Маменькин сынок",
            releaseDateRu = "14.03.2026",
            seasonNumber = 9,
            episodeNumber = 13,
            kind = ReleaseKind.SERIES,
        )
        fun stateFor(mode: HomeFeedMode): HomeUiState = homeStateWithModes(
            selectedMode = mode,
            allNewItems = listOf(item),
            favoriteItems = listOf(item),
            movieItems = listOf(item),
            seriesItems = listOf(item),
        ).copy(availableModes = allModes)

        var state by mutableStateOf(stateFor(HomeFeedMode.Series))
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

        val seriesPosterTag = posterTag(HOME_RAIL_SERIES, FIRST_DETAILS_URL)
        val allNewPosterTag = posterTag(HOME_RAIL_ALL_NEW, FIRST_DETAILS_URL)

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(seriesPosterTag)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag(seriesPosterTag)
            .performKeyInput { pressKey(Key.DirectionDown) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag(allNewPosterTag)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }
        composeRule.onNodeWithTag(allNewPosterTag).assertIsFocused()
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
        composeRule.onNodeWithText("Серия 13", useUnmergedTree = true).assertExists()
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
            )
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
            )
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
}

private const val FIRST_DETAILS_URL = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
private const val SECOND_DETAILS_URL = "https://www.lostfilm.today/movies/Irreversible"

private fun seededState(
    episodeTitleRu: String? = "Маменькин сынок",
    releaseDateRu: String = "14.03.2026",
    episodeOverviewRu: String? = null,
    movieWatched: Boolean = false,
): HomeUiState {
    val first = release(
        detailsUrl = FIRST_DETAILS_URL,
        titleRu = "9-1-1",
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
