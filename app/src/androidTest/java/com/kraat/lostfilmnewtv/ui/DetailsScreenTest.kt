package com.kraat.lostfilmnewtv.ui

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.platform.app.InstrumentationRegistry
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.MovieMetadata
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.TorrentLink
import com.kraat.lostfilmnewtv.platform.torrserve.StreamProgress
import com.kraat.lostfilmnewtv.playback.ViewingList
import com.kraat.lostfilmnewtv.playback.ViewingPosition
import com.kraat.lostfilmnewtv.ui.components.LocalViewing
import com.kraat.lostfilmnewtv.ui.details.DetailsScreen
import com.kraat.lostfilmnewtv.ui.details.DetailsTorrentRowUiModel
import com.kraat.lostfilmnewtv.ui.details.DetailsUiState
import com.kraat.lostfilmnewtv.ui.details.PlaybackLoadingDialog
import com.kraat.lostfilmnewtv.ui.details.TorrServeMessage
import com.kraat.lostfilmnewtv.ui.home.HomeActions
import com.kraat.lostfilmnewtv.ui.home.HomeModeContentState
import com.kraat.lostfilmnewtv.ui.home.HomeScreen
import com.kraat.lostfilmnewtv.ui.home.HomeUiState
import com.kraat.lostfilmnewtv.ui.home.posterTag
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class DetailsScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun resumeButtonShortPressContinuesAndHoldRestartsOnlyOnce() {
        val details = seriesDetails().copy(playEpisodeId = "test-episode")
        val saved = ViewingPosition(
            detailsUrl = details.detailsUrl,
            title = details.titleRu,
            poster = details.posterUrl,
            season = details.seasonNumber,
            episode = details.episodeNumber,
            position = 138000,
            duration = 3411000,
            series = true,
        )
        val actions = java.util.concurrent.CopyOnWriteArrayList<String>()
        composeRule.setContent {
            LostFilmTheme {
                CompositionLocalProvider(LocalViewing provides ViewingList(listOf(saved))) {
                    DetailsScreen(
                        state = DetailsUiState(details = details, isWatched = false),
                        isAuthenticated = true,
                        availableTorrentRowsCount = 1,
                        playbackRow = row("row-0", "1080p", "test", true),
                        torrServeMessage = null,
                        activeTorrServeRowId = null,
                        isTorrServeBusy = false,
                        onRetry = {},
                        onRestart = { actions.add("restart") },
                        onOpenTorrServe = { _, _ -> actions.add("resume") },
                    )
                }
            }
        }
        val watched = composeRule.activity.getString(R.string.details_watched_done)
        composeRule.onNodeWithText(watched).assertIsDisplayed()
        val hint = composeRule.activity.getString(R.string.resume_restart_hint)
        composeRule.onNodeWithText(hint, substring = true).assertIsDisplayed()
        val button = composeRule.onNodeWithTag(torrServeTag("row-0"))
        button.assertIsFocused().performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        composeRule.runOnIdle { assertEquals(listOf("resume"), actions) }
        button.performKeyInput { keyDown(Key.DirectionCenter) }
        composeRule.waitUntil(3000) { actions.size == 2 }
        button.performKeyInput { keyUp(Key.DirectionCenter) }
        composeRule.runOnIdle { assertEquals(listOf("resume", "restart"), actions) }
        button.performKeyInput {
            keyDown(Key.DirectionRight)
            keyUp(Key.DirectionRight)
        }
        composeRule.onNodeWithTag("details-series-overview-action").assertIsFocused()
        composeRule.onNodeWithText(hint, substring = true).assertIsDisplayed()
    }

    @Test
    fun loadingDialogShowsActivePeers() {
        val peers = mutableStateOf<Int?>(null)
        val tail = mutableStateOf(false)
        composeRule.setContent {
            LostFilmTheme {
                PlaybackLoadingDialog(
                    stats = peers.value?.let { StreamProgress.Stats(it, 3, 1572864, 4194304) },
                    waitingForTail = tail.value,
                    details = seriesDetails().copy(titleRu = "Медленные лошади"),
                    quality = "1080p",
                    percent = peers.value?.let { if (it > 0) 42 else 0 },
                ) {}
            }
        }
        composeRule.onNodeWithText("Подготовка видео").assertIsDisplayed()
        composeRule.onNodeWithText("1080p").assertIsDisplayed()
        composeRule.runOnIdle { peers.value = 0 }
        composeRule.onNodeWithText("Поиск пиров").assertIsDisplayed()
        composeRule.onNodeWithText("0 пиров").assertIsDisplayed()
        composeRule.runOnIdle { peers.value = 7 }
        composeRule.onNodeWithText("Загрузка видео").assertIsDisplayed()
        composeRule.onNodeWithText("1,5 МБ/с").assertIsDisplayed()
        composeRule.onNodeWithText("7 пиров").assertIsDisplayed()
        composeRule.onNodeWithText("42%").assertIsDisplayed()
        composeRule.onNodeWithText("В кеше 4 МБ").assertIsDisplayed()
        composeRule.runOnIdle { tail.value = true }
        composeRule.onNodeWithText("Загрузка конца файла").assertIsDisplayed()
        composeRule.onNodeWithText("42%").assertDoesNotExist()
    }

    @Test
    fun seriesDetails_showsEpisodeMetadataAndPlaybackQuality() {
        composeRule.setDetailsContent(state = DetailsUiState(details = seriesDetails()))

        assertTrue(composeRule.onAllNodesWithText("9-1-1").fetchSemanticsNodes().isNotEmpty())
        assertTrue(
            composeRule.onAllNodesWithText("Маменькин сынок").fetchSemanticsNodes().isNotEmpty(),
        )
        val hint = composeRule.activity.getString(R.string.resume_restart_hint)
        composeRule.onNodeWithText(hint, substring = true).assertDoesNotExist()
        composeRule.onNodeWithTag("details-hero-meta").assertExists()
        composeRule.onNodeWithText("9 сезон · 13 серия").assertExists()
        composeRule.onNodeWithText("1080p").assertExists()
        assertEquals(1, composeRule.onAllNodesWithText("14 марта 2026").fetchSemanticsNodes().size)
    }

    @Test
    fun movieDetails_showsMovieMetadataAndPlaybackQuality() {
        val movie = movieDetails().copy(
            movieMetadata = MovieMetadata(genres = listOf("Драма"), durationMinutes = 97),
        )
        composeRule.setDetailsContent(state = DetailsUiState(details = movie))

        assertTrue(
            composeRule.onAllNodesWithText("Необратимость").fetchSemanticsNodes().isNotEmpty(),
        )
        assertTrue(
            composeRule.onAllNodesWithText("Маменькин сынок").fetchSemanticsNodes().isEmpty(),
        )
        composeRule.onNodeWithTag("details-hero-meta").assertExists()
        composeRule.onNodeWithText("Драма").assertExists()
        composeRule.onNodeWithText("97 мин").assertExists()
        composeRule.onNodeWithText("1080p").assertExists()
    }

    @Test
    fun detailsScreen_showsSingleResolvedWatchAction() {
        val playbackRow = row("preferred", "720p", "https://example.com/720.torrent", true)

        composeRule.setDetailsContent(
            state = DetailsUiState(details = detailsWithRows(listOf(playbackRow))),
            availableTorrentRowsCount = 2,
            playbackRow = playbackRow,
        )

        composeRule.onNodeWithTag(torrServeTag("preferred")).assertIsDisplayed()
        composeRule.onNodeWithText("720p").assertExists()
        composeRule.onNodeWithText("1080p").assertDoesNotExist()
    }

    @Test
    fun detailsScreen_clicksResolvedWatchAction() {
        val playbackRow = row("preferred", "1080p", "https://example.com/1080.torrent", true)
        val openedTorrServe = mutableListOf<Pair<String, String>>()

        composeRule.setDetailsContent(
            state = DetailsUiState(details = detailsWithRows(listOf(playbackRow))),
            availableTorrentRowsCount = 1,
            playbackRow = playbackRow,
            onOpenTorrServe = { rowId, url -> openedTorrServe += rowId to url },
        )

        composeRule.onNodeWithTag(torrServeTag("preferred")).assertIsEnabled()
        composeRule.onNodeWithTag(torrServeTag("preferred")).performClick()

        assertEquals(listOf("preferred" to "https://example.com/1080.torrent"), openedTorrServe)
    }

    @Test
    fun detailsScreen_opensTorrentChoices_andRestoresFocusOnBack() {
        val preferred = row("preferred", "1080p", "https://example.com/1080.torrent", true)
        val alternative = row("alternative", "720p", "https://example.com/720.torrent", true)
        val rows = listOf(preferred, alternative)
        val openedTorrServe = mutableListOf<Pair<String, String>>()

        composeRule.setDetailsContent(
            state = DetailsUiState(details = detailsWithRows(rows)),
            playbackRow = preferred,
            torrentRows = rows,
            onOpenTorrServe = { rowId, url -> openedTorrServe += rowId to url },
        )

        val watch = composeRule.onNodeWithTag(torrServeTag(preferred.rowId))
        val description = composeRule.onNodeWithTag("details-series-overview-action")
        val series = composeRule.onNodeWithTag("details-series-guide-action")
        val more = composeRule.onNodeWithTag("details-more-action")
        watch.assertIsFocused()
        watch.performKeyInput {
            keyDown(Key.DirectionRight)
            keyUp(Key.DirectionRight)
        }
        description.assertIsFocused()
        description.performKeyInput {
            keyDown(Key.DirectionDown)
            keyUp(Key.DirectionDown)
        }
        description.assertIsFocused()
        description.performKeyInput {
            keyDown(Key.DirectionRight)
            keyUp(Key.DirectionRight)
        }
        series.assertIsFocused()
        series.performKeyInput {
            keyDown(Key.DirectionRight)
            keyUp(Key.DirectionRight)
        }
        more.assertIsFocused()
        more.performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        composeRule.onNodeWithText("720p").assertIsDisplayed()

        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        composeRule.onNodeWithText("720p").assertDoesNotExist()
        more.assertIsFocused()

        more.performClick()
        composeRule.onNodeWithText("720p").performClick()
        assertEquals(listOf(alternative.rowId to alternative.url), openedTorrServe)
    }

    @Test
    fun detailsScreen_placesPlaybackBelowMetadata_andAboveBottomEdge() {
        val playbackRow = row("preferred", "1080p", "https://example.com/1080.torrent", true)

        composeRule.setDetailsContent(
            state = DetailsUiState(details = detailsWithRows(listOf(playbackRow))),
            availableTorrentRowsCount = 1,
            playbackRow = playbackRow,
        )

        composeRule.waitForIdle()

        val rootBounds = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val buttonBounds = composeRule.onNodeWithTag(
            torrServeTag("preferred"),
        ).fetchSemanticsNode().boundsInRoot
        val metadataBounds = composeRule.onNodeWithTag(
            "details-hero-meta",
        ).fetchSemanticsNode().boundsInRoot

        assertTrue(buttonBounds.top > metadataBounds.bottom)
        assertTrue(buttonBounds.bottom < rootBounds.bottom - 16f)
    }

    @Test
    fun busyState_disablesSingleWatchButton_andShowsStatusFeedback() {
        val playbackRow = row("preferred", "1080p", "https://example.com/1080.torrent", true)

        composeRule.setDetailsContent(
            state = DetailsUiState(details = detailsWithRows(listOf(playbackRow))),
            availableTorrentRowsCount = 1,
            playbackRow = playbackRow,
            torrServeMessage = TorrServeMessage(
                rowId = "preferred",
                text = "Не удалось открыть TorrServe",
            ),
            activeTorrServeRowId = "preferred",
            isTorrServeBusy = true,
        )

        composeRule.onNodeWithTag(torrServeTag("preferred")).assertIsNotEnabled()
        composeRule.onNodeWithText("Не удалось открыть TorrServe").assertExists()
    }

    @Test
    fun detailsScreen_showsDisabledPrimaryActionWhenNoPlaybackRowExists() {
        composeRule.setDetailsContent(
            state = DetailsUiState(details = seriesDetails().copy(torrentLinks = emptyList())),
            availableTorrentRowsCount = 0,
            playbackRow = null,
        )

        composeRule.onNodeWithTag("details-primary-action").assertIsNotEnabled()
        composeRule.onNodeWithText("Недоступно").assertExists()
    }

    @Test
    fun detailsScreen_unavailablePlaybackAction_keepsBottomInset() {
        composeRule.setDetailsContent(
            state = DetailsUiState(details = seriesDetails().copy(torrentLinks = emptyList())),
            availableTorrentRowsCount = 0,
            playbackRow = null,
        )

        composeRule.waitForIdle()

        val rootBounds = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val actionBounds = composeRule.onNodeWithTag(
            "details-primary-action",
        ).fetchSemanticsNode().boundsInRoot

        assertTrue(rootBounds.bottom - actionBounds.bottom > 18f)
    }

    @Test
    fun detailsScreen_directionalInput_keepsFocusOnPrimaryWatchAction() {
        val playbackRow = row("preferred", "1080p", "https://example.com/1080.torrent", true)

        composeRule.setDetailsContent(
            state = DetailsUiState(details = detailsWithRows(listOf(playbackRow))),
            availableTorrentRowsCount = 1,
            playbackRow = playbackRow,
        )

        composeRule.waitUntilExactlyOneExists(
            hasTestTag(torrServeTag("preferred")) and isFocused(),
            5_000,
        )
        composeRule.onNodeWithTag(torrServeTag("preferred")).performKeyInput {
            keyDown(Key.DirectionUp)
            keyUp(Key.DirectionUp)
            keyDown(Key.DirectionLeft)
            keyUp(Key.DirectionLeft)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(torrServeTag("preferred")).assertIsFocused()
    }

    @Test
    fun detailsScreen_rendersFavoriteAction_withoutStealingInitialFocus() {
        val playbackRow = row("preferred", "1080p", "https://example.com/1080.torrent", true)

        composeRule.setDetailsContent(
            state = DetailsUiState(
                details = detailsWithRows(listOf(playbackRow)).copy(
                    favoriteTargetId = 915,
                    isFavorite = false,
                ),
                favoriteActionLabelRes = R.string.details_add_to_favorites,
                isFavoriteActionEnabled = true,
            ),
            availableTorrentRowsCount = 1,
            playbackRow = playbackRow,
        )

        composeRule.onNodeWithTag("details-favorite-action").assertIsDisplayed()
        composeRule.waitUntilExactlyOneExists(
            hasTestTag(torrServeTag("preferred")) and isFocused(),
            5_000,
        )
    }

    @Test
    fun detailsScreen_showsLoginAndBrowsingActions_whenAnonymous() {
        val playbackRow = row("preferred", "1080p", "https://example.com/1080.torrent", true)

        composeRule.setDetailsContent(
            state = DetailsUiState(
                details = detailsWithRows(listOf(playbackRow)),
                favoriteActionLabelRes = R.string.details_sign_in_required_short,
                isFavoriteActionEnabled = false,
            ),
            isAuthenticated = false,
            availableTorrentRowsCount = 1,
            playbackRow = playbackRow,
        )

        composeRule.onNodeWithTag("details-primary-action").assertIsDisplayed()
        composeRule.onNodeWithText("Войти в LostFilm").assertIsDisplayed()
        assertEquals(
            0,
            composeRule.onAllNodesWithTag(torrServeTag("preferred")).fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            composeRule.onAllNodesWithTag("details-favorite-action").fetchSemanticsNodes().size,
        )
        composeRule.onNodeWithTag("details-series-overview-action").assertIsDisplayed()
        composeRule.onNodeWithTag("details-series-guide-action").assertIsDisplayed()
    }

    @Test
    fun backFromDetails_restoresFocusedPosterAfterSystemBack() {
        val movieRow = row("movie", "1080p", "https://example.com/movie.torrent", true)

        composeRule.setContent {
            LostFilmTheme {
                val navController = rememberNavController()
                var homeState by remember { mutableStateOf(seededHomeState()) }
                NavHost(
                    navController = navController,
                    startDestination = "home",
                ) {
                    composable("home") {
                        HomeScreen(
                            state = homeState,
                            actions = HomeActions(
                                onItemFocused = { focusedKey ->
                                    homeState = homeState.copy(
                                        selectedItemKey = focusedKey,
                                        selectedItem = homeState.items.find {
                                            it.detailsUrl ==
                                                focusedKey
                                        },
                                    )
                                },
                                onOpenDetails = { navController.navigate("details") },
                            ),
                        )
                    }
                    composable("details") {
                        DetailsScreen(
                            state = DetailsUiState(
                                details = detailsWithRows(listOf(movieRow), movieDetails()),
                            ),
                            isAuthenticated = true,
                            availableTorrentRowsCount = 1,
                            playbackRow = movieRow,
                            torrServeMessage = null,
                            activeTorrServeRowId = null,
                            isTorrServeBusy = false,
                            onRetry = {},
                            onOpenTorrServe = { _, _ -> },
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag(
            posterTag(SERIES_DETAILS_URL),
        ).performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(posterTag(SERIES_DETAILS_URL)).assertIsFocused()

        composeRule.onNodeWithTag(posterTag(SERIES_DETAILS_URL)).performKeyInput {
            keyDown(Key.DirectionRight)
            keyUp(Key.DirectionRight)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(posterTag(MOVIE_DETAILS_URL)).assertIsFocused()
        assertTrue(
            composeRule.onAllNodesWithText("Необратимость").fetchSemanticsNodes().isNotEmpty(),
        )

        composeRule.onNodeWithTag(posterTag(MOVIE_DETAILS_URL)).performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        composeRule.onNodeWithTag("details-movie-stage").assertIsDisplayed()

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        assertTrue(
            composeRule.onAllNodesWithText("Необратимость").fetchSemanticsNodes().isNotEmpty(),
        )
        composeRule.onNodeWithTag(posterTag(MOVIE_DETAILS_URL)).assertIsFocused()
    }
}

private fun AndroidComposeTestRule<*, *>.setDetailsContent(
    state: DetailsUiState,
    isAuthenticated: Boolean = true,
    availableTorrentRowsCount: Int = state.details?.torrentLinks?.size ?: 0,
    playbackRow: DetailsTorrentRowUiModel? = state.details?.torrentLinks?.firstOrNull()?.let {
        row(
            rowId = "row-0",
            label = it.label,
            url = it.url,
            isSupported = true,
        )
    },
    torrentRows: List<DetailsTorrentRowUiModel> = emptyList(),
    torrServeMessage: TorrServeMessage? = null,
    activeTorrServeRowId: String? = null,
    isTorrServeBusy: Boolean = false,
    onRetry: () -> Unit = {},
    onOpenTorrServe: (String, String) -> Unit = { _, _ -> },
) {
    setContent {
        LostFilmTheme {
            DetailsScreen(
                state = state,
                isAuthenticated = isAuthenticated,
                availableTorrentRowsCount = availableTorrentRowsCount,
                playbackRow = playbackRow,
                torrentRows = torrentRows,
                torrServeMessage = torrServeMessage,
                activeTorrServeRowId = activeTorrServeRowId,
                isTorrServeBusy = isTorrServeBusy,
                onRetry = onRetry,
                onOpenTorrServe = onOpenTorrServe,
            )
        }
    }
}

private fun row(
    rowId: String,
    label: String?,
    url: String,
    isSupported: Boolean,
): DetailsTorrentRowUiModel = DetailsTorrentRowUiModel(
    rowId = rowId,
    label = label,
    url = url,
    isTorrServeSupported = isSupported,
)

private fun detailsWithRows(
    rows: List<DetailsTorrentRowUiModel>,
    base: ReleaseDetails = seriesDetails(),
): ReleaseDetails = base.copy(
    torrentLinks = rows.map { TorrentLink(label = it.label, url = it.url) },
)

private fun torrServeTag(rowId: String) = "torrent-torrserve-$rowId"

private const val SERIES_DETAILS_URL =
    "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
private const val MOVIE_DETAILS_URL = "https://www.lostfilm.today/movies/Irreversible"

private fun seededHomeState(selectedSecond: Boolean = false): HomeUiState {
    val first = ReleaseSummary(
        id = SERIES_DETAILS_URL,
        kind = ReleaseKind.SERIES,
        titleRu = "9-1-1",
        episodeTitleRu = "Маменькин сынок",
        seasonNumber = 9,
        episodeNumber = 13,
        releaseDateRu = "14.03.2026",
        posterUrl = "https://www.lostfilm.today/Static/Images/362/Posters/image_s9.jpg",
        detailsUrl = SERIES_DETAILS_URL,
        pageNumber = 1,
        positionInPage = 0,
        fetchedAt = 0L,
    )
    val second = ReleaseSummary(
        id = MOVIE_DETAILS_URL,
        kind = ReleaseKind.MOVIE,
        titleRu = "Необратимость",
        episodeTitleRu = null,
        seasonNumber = null,
        episodeNumber = null,
        releaseDateRu = "13.03.2026",
        posterUrl = "https://www.lostfilm.today/Static/Images/1080/Posters/image.jpg",
        detailsUrl = MOVIE_DETAILS_URL,
        pageNumber = 1,
        positionInPage = 1,
        fetchedAt = 0L,
    )

    val items = listOf(first, second)
    val selectedItem = if (selectedSecond) second else first

    return HomeUiState(
        items = items,
        allNewModeState = HomeModeContentState.Content(items),
        selectedItem = selectedItem,
        selectedItemKey = selectedItem.detailsUrl,
        hasNextPage = true,
    )
}

private fun seriesDetails(): ReleaseDetails = ReleaseDetails(
    detailsUrl = SERIES_DETAILS_URL,
    kind = ReleaseKind.SERIES,
    titleRu = "9-1-1",
    seasonNumber = 9,
    episodeNumber = 13,
    releaseDateRu = "14 марта 2026",
    posterUrl = "https://www.lostfilm.today/Static/Images/362/Posters/e_9_13.jpg",
    fetchedAt = 0L,
    episodeTitleRu = "Маменькин сынок",
    torrentLinks = listOf(
        TorrentLink(
            label = "1080p",
            url = "https://www.lostfilm.today/V/?fixture=1",
        ),
    ),
)

private fun movieDetails(): ReleaseDetails = ReleaseDetails(
    detailsUrl = MOVIE_DETAILS_URL,
    kind = ReleaseKind.MOVIE,
    titleRu = "Необратимость",
    seasonNumber = null,
    episodeNumber = null,
    releaseDateRu = "13 марта 2026",
    posterUrl = "https://www.lostfilm.today/Static/Images/1080/Posters/poster.jpg",
    fetchedAt = 0L,
    torrentLinks = listOf(
        TorrentLink(
            label = "1080p",
            url = "https://example.com/movie.torrent",
        ),
    ),
)
