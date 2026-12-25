package com.kraat.lostfilmnewtv.ui.details

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.MovieMetadata
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.TorrentLink
import com.kraat.lostfilmnewtv.playback.ViewingList
import com.kraat.lostfilmnewtv.playback.ViewingPosition
import com.kraat.lostfilmnewtv.ui.components.LocalViewing
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.colors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru")
class DetailsScreenStateTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun movieOverviewReturnRestoresDescriptionFocus() {
        checkOverviewReturn(movieDetails(), "details-movie-description-action")
    }

    @Test
    fun seriesOverviewReturnRestoresDescriptionFocus() {
        checkOverviewReturn(seriesDetails(), "details-series-overview-action")
    }

    private fun checkOverviewReturn(details: ReleaseDetails, tag: String) {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            LostFilmTheme {
                DetailsScreen(
                    state = DetailsUiState(details = details),
                    isAuthenticated = true,
                    availableTorrentRowsCount = 1,
                    playbackRow = DetailsTorrentRowUiModel("film", "1080p", "test"),
                    torrServeMessage = null,
                    activeTorrServeRowId = null,
                    isTorrServeBusy = false,
                    onRetry = {},
                    onOpenTorrServe = { _, _ -> },
                )
            }
        }
        composeRule.onNodeWithTag(tag).performClick()
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithTag(tag).assertIsFocused()
    }

    @Test
    fun seriesGuideReturnRestoresSeriesButtonFocus() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            LostFilmTheme {
                DetailsScreen(
                    state = DetailsUiState(details = seriesDetails()),
                    isAuthenticated = true,
                    availableTorrentRowsCount = 1,
                    playbackRow = DetailsTorrentRowUiModel("film", "1080p", "test"),
                    torrServeMessage = null,
                    activeTorrServeRowId = null,
                    isTorrServeBusy = false,
                    onRetry = {},
                    onOpenTorrServe = { _, _ -> },
                )
            }
        }
        composeRule.onNodeWithTag("details-series-guide-action").performClick()
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithTag("details-series-guide-action").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun resumeShowsTimesAndProgressAboveCompactActions() {
        showSavedMovie(duration = 4_593_000)
        val progress = composeRule.onNodeWithTag("details-progress").assertIsDisplayed()
        val play = composeRule.onNodeWithTag("torrent-torrserve-film")
        val buttonTop = play.fetchSemanticsNode().boundsInRoot.top
        assertTrue(progress.fetchSemanticsNode().boundsInRoot.bottom < buttonTop)
        composeRule.onNodeWithText("01:25").assertIsDisplayed()
        composeRule.onNodeWithText("01:16:33").assertIsDisplayed()
        composeRule.onNodeWithText("Продолжить").assertIsDisplayed()
        composeRule.onNodeWithText("1080p").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun resumeWithoutDurationShowsOnlySavedTime() {
        showSavedMovie(duration = 0)
        composeRule.onNodeWithText("01:25").assertIsDisplayed()
        composeRule.onNodeWithText("Продолжить").assertIsDisplayed()
        composeRule.onNodeWithTag("details-progress").assertDoesNotExist()
        composeRule.onNodeWithText("00:00").assertDoesNotExist()
    }

    private fun showSavedMovie(duration: Long) {
        val movie = movieDetails()
        val saved = ViewingPosition(
            movie.detailsUrl,
            movie.titleRu,
            "",
            null,
            null,
            85_000,
            duration,
            false,
        )
        composeRule.setContent {
            LostFilmTheme {
                CompositionLocalProvider(LocalViewing provides ViewingList(listOf(saved))) {
                    DetailsScreen(
                        state = DetailsUiState(details = movie),
                        isAuthenticated = true,
                        availableTorrentRowsCount = 1,
                        playbackRow = DetailsTorrentRowUiModel("film", "1080p", "test"),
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

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun seriesDetailsKeepsLongDescriptionAboveAllRemoteActions() {
        val details = seriesDetails().copy(
            titleRu = "Третий лишний: Мультсериал",
            episodeOverviewRu = "Длинное описание серии. ".repeat(40),
            favoriteTargetId = 42,
            playEpisodeId = "13",
        )
        val rows = listOf("1080p", "720p").map { quality ->
            DetailsTorrentRowUiModel(quality, quality, "https://example.com/$quality", true)
        }
        composeRule.setContent {
            LostFilmTheme {
                DetailsScreen(
                    state = DetailsUiState(
                        details = details,
                        isWatched = false,
                        isWatchedActionEnabled = true,
                        isFavoriteActionEnabled = true,
                    ),
                    isAuthenticated = true,
                    availableTorrentRowsCount = rows.size,
                    playbackRow = rows.first(),
                    torrentRows = rows,
                    torrServeMessage = null,
                    activeTorrServeRowId = null,
                    isTorrServeBusy = false,
                    onRetry = {},
                    onOpenTorrServe = { _, _ -> },
                )
            }
        }

        composeRule.onNodeWithContentDescription("LOSTFILM").assertIsDisplayed()
        val description = composeRule.onNodeWithTag("details-description").fetchSemanticsNode()
        val status = composeRule.onNodeWithTag("details-hero-status").fetchSemanticsNode()
        assertTrue(description.boundsInRoot.bottom <= status.boundsInRoot.top)
        val watch = composeRule.onNodeWithTag("torrent-torrserve-1080p")
        composeRule.waitUntil(timeoutMillis = 5_000) {
            watch.fetchSemanticsNode().config[SemanticsProperties.Focused]
        }
        watch.assertIsFocused()
        assertTrue(status.boundsInRoot.bottom < watch.fetchSemanticsNode().boundsInRoot.top)
        composeRule.onNodeWithText("Просмотрено").assertIsDisplayed()
        composeRule.onNodeWithTag("details-progress").assertDoesNotExist()
        var focused = watch
        for (action in listOf("series-overview", "series-guide", "favorite", "watched", "more")) {
            focused.performKeyInput { pressKey(Key.DirectionRight) }
            focused = composeRule.onNodeWithTag("details-$action-action")
                .assertIsDisplayed().assertIsFocused()
        }
    }

    @Test
    fun detailsScreen_showsLoadingState_whenLoadingWithoutDetails() {
        composeRule.setContent {
            LostFilmTheme {
                DetailsScreen(
                    state = DetailsUiState(isLoading = true),
                    isAuthenticated = true,
                    availableTorrentRowsCount = 0,
                    playbackRow = null,
                    torrServeMessage = null,
                    activeTorrServeRowId = null,
                    isTorrServeBusy = false,
                    onRetry = {},
                    onOpenTorrServe = { _, _ -> },
                )
            }
        }

        assertEquals(1, composeRule.onAllNodesWithTag("details-loading").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Details").fetchSemanticsNodes().size)
    }

    @Test
    fun detailsScreen_keepsContentVisible_duringBackgroundRefresh() {
        composeRule.setContent {
            LostFilmTheme {
                DetailsScreen(
                    state = DetailsUiState(
                        details = seriesDetails(),
                        isLoading = true,
                    ),
                    isAuthenticated = true,
                    availableTorrentRowsCount = 1,
                    playbackRow = DetailsTorrentRowUiModel(
                        rowId = "row-0",
                        label = "1080p",
                        url = "https://example.com/1080",
                        isTorrServeSupported = true,
                    ),
                    torrServeMessage = null,
                    activeTorrServeRowId = null,
                    isTorrServeBusy = false,
                    onRetry = {},
                    onOpenTorrServe = { _, _ -> },
                )
            }
        }

        assertEquals(1, composeRule.onAllNodesWithText("9-1-1").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("details-loading").fetchSemanticsNodes().size)
    }

    @Test
    fun detailsScreen_showsStaleBanner_whenStateRequestsIt() {
        composeRule.setContent {
            LostFilmTheme {
                DetailsScreen(
                    state = DetailsUiState(
                        details = seriesDetails(),
                        showStaleBanner = true,
                    ),
                    isAuthenticated = true,
                    availableTorrentRowsCount = 1,
                    playbackRow = DetailsTorrentRowUiModel(
                        rowId = "row-0",
                        label = "1080p",
                        url = "https://example.com/1080",
                        isTorrServeSupported = true,
                    ),
                    torrServeMessage = null,
                    activeTorrServeRowId = null,
                    isTorrServeBusy = false,
                    onRetry = {},
                    onOpenTorrServe = { _, _ -> },
                )
            }
        }

        assertEquals(
            1,
            composeRule.onAllNodesWithTag("details-stale-banner").fetchSemanticsNodes().size,
        )
        assertEquals(
            1,
            composeRule.onAllNodesWithText(
                "Данные показаны из кэша и могут быть устаревшими",
            ).fetchSemanticsNodes().size,
        )
        assertEquals(1, composeRule.onAllNodesWithText("9-1-1").fetchSemanticsNodes().size)
    }

    @Test
    fun detailsScreen_focusesPrimaryAction_whenPlaybackIsAvailable() {
        composeRule.setContent {
            LostFilmTheme {
                DetailsScreen(
                    state = DetailsUiState(
                        details = seriesDetails(),
                    ),
                    isAuthenticated = true,
                    availableTorrentRowsCount = 1,
                    playbackRow = DetailsTorrentRowUiModel(
                        rowId = "row-0",
                        label = "1080p",
                        url = "https://example.com/1080",
                        isTorrServeSupported = true,
                    ),
                    torrServeMessage = null,
                    activeTorrServeRowId = null,
                    isTorrServeBusy = false,
                    onRetry = {},
                    onOpenTorrServe = { _, _ -> },
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag("torrent-torrserve-row-0")
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag("torrent-torrserve-row-0").assertIsFocused()
    }

    @Test
    fun detailsScreen_focusesPrimaryAction_whenPlaybackIsUnavailable() {
        composeRule.setContent {
            LostFilmTheme {
                DetailsScreen(
                    state = DetailsUiState(
                        details = seriesDetails(),
                    ),
                    isAuthenticated = true,
                    availableTorrentRowsCount = 0,
                    playbackRow = null,
                    torrServeMessage = null,
                    activeTorrServeRowId = null,
                    isTorrServeBusy = false,
                    onRetry = {},
                    onOpenTorrServe = { _, _ -> },
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag("details-primary-action")
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag("details-primary-action").assertIsFocused()
    }

    @Test
    fun detailsScreen_rendersHeroMeta_withSeasonAndEpisode() {
        composeRule.setContent {
            LostFilmTheme {
                DetailsScreen(
                    state = DetailsUiState(
                        details = seriesDetails(),
                    ),
                    isAuthenticated = true,
                    availableTorrentRowsCount = 1,
                    playbackRow = DetailsTorrentRowUiModel(
                        rowId = "row-0",
                        label = "1080p",
                        url = "https://example.com/1080",
                        isTorrServeSupported = true,
                    ),
                    torrServeMessage = null,
                    activeTorrServeRowId = null,
                    isTorrServeBusy = false,
                    onRetry = {},
                    onOpenTorrServe = { _, _ -> },
                )
            }
        }

        composeRule.onNodeWithTag("details-hero-meta").assertExists()
    }

    @Test
    fun detailsScreen_rendersSeriesStatus_whenAvailable() {
        composeRule.setContent {
            LostFilmTheme {
                DetailsScreen(
                    state = DetailsUiState(
                        details = seriesDetails(),
                    ),
                    isAuthenticated = true,
                    availableTorrentRowsCount = 1,
                    playbackRow = DetailsTorrentRowUiModel(
                        rowId = "row-0",
                        label = "1080p",
                        url = "https://example.com/1080",
                        isTorrServeSupported = true,
                    ),
                    torrServeMessage = null,
                    activeTorrServeRowId = null,
                    isTorrServeBusy = false,
                    onRetry = {},
                    onOpenTorrServe = { _, _ -> },
                )
            }
        }

        composeRule.onNodeWithTag("details-hero-status").assertExists()
        composeRule.onNodeWithText(
            "Идет 1 сезон · следующая серия 12 апреля 2026 года",
        ).assertExists()
    }

    @Test
    fun detailsScreen_showsMovieDescriptionAction_forMovieOnly() {
        composeRule.setContent {
            LostFilmTheme {
                DetailsScreen(
                    state = DetailsUiState(
                        details = movieDetails(),
                    ),
                    isAuthenticated = true,
                    availableTorrentRowsCount = 1,
                    playbackRow = DetailsTorrentRowUiModel(
                        rowId = "row-0",
                        label = "1080p",
                        url = "https://example.com/1080",
                        isTorrServeSupported = true,
                    ),
                    torrServeMessage = null,
                    activeTorrServeRowId = null,
                    isTorrServeBusy = false,
                    onRetry = {},
                    onOpenTorrServe = { _, _ -> },
                )
            }
        }

        assertEquals(
            1,
            composeRule.onAllNodesWithTag(
                "details-movie-description-action",
            ).fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            composeRule.onAllNodesWithTag(
                "details-series-overview-action",
            ).fetchSemanticsNodes().size,
        )
    }

    @Test
    fun detailsScreen_hidesMovieDescriptionAction_forSeries() {
        composeRule.setContent {
            LostFilmTheme {
                DetailsScreen(
                    state = DetailsUiState(
                        details = seriesDetails(),
                    ),
                    isAuthenticated = true,
                    availableTorrentRowsCount = 1,
                    playbackRow = DetailsTorrentRowUiModel(
                        rowId = "row-0",
                        label = "1080p",
                        url = "https://example.com/1080",
                        isTorrServeSupported = true,
                    ),
                    torrServeMessage = null,
                    activeTorrServeRowId = null,
                    isTorrServeBusy = false,
                    onRetry = {},
                    onOpenTorrServe = { _, _ -> },
                )
            }
        }

        assertEquals(
            0,
            composeRule.onAllNodesWithTag(
                "details-movie-description-action",
            ).fetchSemanticsNodes().size,
        )
        assertEquals(
            1,
            composeRule.onAllNodesWithTag(
                "details-series-overview-action",
            ).fetchSemanticsNodes().size,
        )
    }

    @Test
    fun detailsScreen_showsLostFilmSynopsisAndMovieMetadata() {
        composeRule.setContent {
            LostFilmTheme {
                DetailsScreen(
                    state = DetailsUiState(
                        details = movieDetails().copy(
                            originalReleaseYear = 1991,
                            movieMetadata = MovieMetadata(listOf("Комедия"), 99, "7.0"),
                        ),
                    ),
                    isAuthenticated = true,
                    availableTorrentRowsCount = 1,
                    playbackRow = DetailsTorrentRowUiModel(
                        rowId = "row-0",
                        label = "1080p",
                        url = "https://example.com/1080",
                        isTorrServeSupported = true,
                    ),
                    torrServeMessage = null,
                    activeTorrServeRowId = null,
                    isTorrServeBusy = false,
                    onRetry = {},
                    onOpenTorrServe = { _, _ -> },
                )
            }
        }

        composeRule.onNodeWithTag("details-movie-stage").assertExists()
        composeRule.onNodeWithText("Полное описание фильма с LostFilm").assertExists()
        composeRule.onNodeWithText("Комедия").assertExists()
        composeRule.onNodeWithText("99 мин").assertExists()
        composeRule.onNodeWithText("IMDb 7.0").assertExists()
    }

    @Test
    fun detailsScreen_errorState_usesRetryPanelAndHidesHeroContent() {
        var retries = 0
        composeRule.setContent {
            LostFilmTheme {
                DetailsScreen(
                    state = DetailsUiState(
                        errorMessage = "boom",
                    ),
                    isAuthenticated = true,
                    availableTorrentRowsCount = 0,
                    playbackRow = null,
                    torrServeMessage = null,
                    activeTorrServeRowId = null,
                    isTorrServeBusy = false,
                    onRetry = { retries++ },
                    onOpenTorrServe = { _, _ -> },
                )
            }
        }

        assertEquals(1, composeRule.onAllNodesWithText("boom").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Повторить").assertIsFocused().performClick()
        assertEquals(1, retries)
        assertEquals(0, composeRule.onAllNodesWithText("9-1-1").fetchSemanticsNodes().size)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru")
class DetailsErrorPanelTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun repeatedErrorsRestartTimeoutWithoutMovingFocus() {
        val state = mutableStateOf(DetailsUiState(details = seriesDetails()))
        val failed = state.value.copy(
            favoriteStatusMessageRes = R.string.details_favorite_update_failed,
        ).withError(R.string.details_favorite_update_failed)
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            LostFilmTheme(AppTheme.PORCELAIN) {
                PlaybackDetails(state.value)
            }
        }
        val watch = composeRule.onNodeWithTag("torrent-torrserve-row-0")
        watch.assertIsFocused()
        ShadowToast.reset()
        val message = "Не удалось обновить избранное"
        val error = composeRule.onNodeWithText(message)
        val clock = composeRule.mainClock
        fun showFailure(version: Long) {
            clock.autoAdvance = true
            composeRule.runOnIdle { state.value = failed.copy(errorVersion = version) }
            composeRule.waitForIdle()
            clock.autoAdvance = false
        }
        showFailure(1)
        clock.advanceTimeBy(2500)
        error.assertIsDisplayed()
        assertFalse(ShadowToast.showedToast(message))
        showFailure(2)
        clock.advanceTimeBy(3000)
        error.assertIsDisplayed()
        watch.assertIsFocused()
        clock.advanceTimeBy(2200)
        error.assertDoesNotExist()
        clock.autoAdvance = true
        state.value = failed.copy(errorVersion = 3)
        error.assertIsDisplayed()
        state.value = failed.copy(
            transientErrorRes = R.string.details_watched_update_failed,
            errorVersion = 4,
        )
        error.assertDoesNotExist()
        composeRule.onNodeWithText("Не удалось обновить статус просмотра").assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("Не удалось обновить статус просмотра").assertDoesNotExist()
        state.value = failed.copy(errorVersion = 5)
        error.assertIsDisplayed()
        state.value = DetailsUiState(details = seriesDetails(), isWatched = true)
        error.assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun playbackErrorKeepsWatchFocus() {
        val failure = mutableStateOf<String?>(null)
        composeRule.setContent {
            LostFilmTheme {
                PlaybackDetails(DetailsUiState(details = seriesDetails()), failure.value)
            }
        }
        val watch = composeRule.onNodeWithTag("torrent-torrserve-row-0")
        watch.assertIsFocused()
        composeRule.runOnIdle { failure.value = "Ошибка воспроизведения" }
        composeRule.onNodeWithText("Ошибка воспроизведения").assertIsDisplayed()
        watch.assertIsFocused()
    }

    @Test
    @Config(qualifiers = "ru-w853dp-h480dp-land-hdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun longPlaybackErrorWrapsAboveWatchActionInEveryTheme() {
        val theme = mutableStateOf(AppTheme.CLASSIC)
        val failure = mutableStateOf<String?>(null)
        val message = "Не удалось запустить воспроизведение. " +
            "Проверьте адрес сервера и подключение к сети, затем снова нажмите «Смотреть»."
        composeRule.setContent {
            LostFilmTheme(theme.value) {
                PlaybackDetails(DetailsUiState(details = seriesDetails()), failure.value)
            }
        }
        val watch = composeRule.onNodeWithTag("torrent-torrserve-row-0")
        composeRule.runOnIdle { failure.value = message }
        for (palette in AppTheme.entries) {
            composeRule.runOnIdle { theme.value = palette }
            val error = composeRule.onNodeWithText(message).assertIsDisplayed()
            val layouts = mutableListOf<TextLayoutResult>()
            error.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertTrue(layout.lineCount > 1)
            assertFalse(layout.hasVisualOverflow)
            assertEquals(palette.colors().textPrimary, layout.layoutInput.style.color)
            assertEquals(
                LostFilmTypography.StateMessage.fontSize,
                layout.layoutInput.style.fontSize,
            )
            watch.assertIsDisplayed()
            val bounds = error.fetchSemanticsNode().boundsInRoot
            assertTrue(bounds.bottom < watch.fetchSemanticsNode().boundsInRoot.top)
        }
    }

    @Composable
    private fun PlaybackDetails(state: DetailsUiState, error: String? = null) {
        DetailsScreen(
            state = state,
            isAuthenticated = true,
            availableTorrentRowsCount = 1,
            playbackRow = DetailsTorrentRowUiModel("row-0", "1080p", "test"),
            torrServeMessage = error?.let { TorrServeMessage("row-0", it) },
            activeTorrServeRowId = null,
            isTorrServeBusy = false,
            onRetry = {},
            onOpenTorrServe = { _, _ -> },
        )
    }
}

private fun seriesDetails(): ReleaseDetails = ReleaseDetails(
    detailsUrl = "https://example.com/series",
    kind = ReleaseKind.SERIES,
    titleRu = "9-1-1",
    seasonNumber = 9,
    episodeNumber = 13,
    releaseDateRu = "14 марта 2026",
    posterUrl = "https://example.com/poster.jpg",
    fetchedAt = 0L,
    episodeTitleRu = "Маменькин сынок",
    seriesStatusRu = "Идет 1 сезон. Следующая серия: 12 апреля 2026 года",
    torrentLinks = listOf(
        TorrentLink(
            label = "1080p",
            url = "https://example.com/1080",
        ),
    ),
)

private fun movieDetails(): ReleaseDetails = ReleaseDetails(
    detailsUrl = "https://example.com/movie",
    kind = ReleaseKind.MOVIE,
    titleRu = "Необратимость",
    seasonNumber = null,
    episodeNumber = null,
    releaseDateRu = "14 марта 2026",
    posterUrl = "https://example.com/poster.jpg",
    fetchedAt = 0L,
    episodeOverviewRu = "Полное описание фильма с LostFilm",
    torrentLinks = listOf(
        TorrentLink(
            label = "1080p",
            url = "https://example.com/1080",
        ),
    ),
)
