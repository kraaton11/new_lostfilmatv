package com.kraat.lostfilmnewtv.ui.details

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kraat.lostfilmnewtv.data.model.FavoriteMutationResult
import com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult
import com.kraat.lostfilmnewtv.data.model.MovieMetadata
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesOverview
import com.kraat.lostfilmnewtv.data.model.TorrentLink
import com.kraat.lostfilmnewtv.data.repository.DetailsResult
import com.kraat.lostfilmnewtv.data.repository.EpisodeWatchedChange
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.data.repository.RepositoryFake
import com.kraat.lostfilmnewtv.data.repository.SeriesOverviewResult
import com.kraat.lostfilmnewtv.navigation.AppDestination
import com.kraat.lostfilmnewtv.platform.torrserve.StreamProgress
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeActionHandler
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeAvailabilityChecker
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeLinkBuilder
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeOpenResult
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeSourceBuilder
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeTrace
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeUrlLauncher
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class DetailsRouteTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun route_maps_torrent_rows_with_stable_ids_and_support_flags() {
        val detailsUrl = "https://www.lostfilm.today/series/test"
        val repository = RouteFakeDetailsRepository(
            detailsResults = mapOf(
                detailsUrl to mutableListOf(
                    DetailsResult.Success(
                        details = details(
                            detailsUrl = detailsUrl,
                            torrentLinks = listOf(
                                TorrentLink(
                                    label = "HTTP",
                                    url = "https://example.com/file.torrent",
                                ),
                                TorrentLink(label = "FTP", url = "ftp://example.com/file.torrent"),
                            ),
                        ),
                        isStale = false,
                    ),
                ),
            ),
        )

        composeRule.setContent {
            DetailsRoute(
                detailsUrl = detailsUrl,
                viewModel = routeViewModel(detailsUrl, repository),
                actionHandler = succeedingActionHandler(),
                linkBuilder = TorrServeLinkBuilder(),
            )
        }

        composeRule.waitForNodeWithTag(torrServeButtonTag(routeRowId(detailsUrl, 0)))

        composeRule.onNodeWithTag(torrServeButtonTag(routeRowId(detailsUrl, 0))).assertIsEnabled()
        composeRule.onNodeWithTag(
            torrServeButtonTag(routeRowId(detailsUrl, 1)),
        ).assertDoesNotExist()
    }

    @Test
    fun route_usesPreferredQuality_whenMultipleRowsAreAvailable() {
        val detailsUrl = "https://www.lostfilm.today/series/preferred"
        val repository = RouteFakeDetailsRepository(
            detailsResults = mapOf(
                detailsUrl to mutableListOf(
                    DetailsResult.Success(
                        details = details(
                            detailsUrl = detailsUrl,
                            torrentLinks = listOf(
                                TorrentLink(
                                    label = "1080p",
                                    url = "https://example.com/file-1080.torrent",
                                ),
                                TorrentLink(
                                    label = "720p",
                                    url = "https://example.com/file-720.torrent",
                                ),
                            ),
                        ),
                        isStale = false,
                    ),
                ),
            ),
        )

        composeRule.setContent {
            DetailsRoute(
                detailsUrl = detailsUrl,
                viewModel = routeViewModel(detailsUrl, repository),
                preferredPlaybackQuality = PlaybackQualityPreference.Q720,
                actionHandler = succeedingActionHandler(),
                linkBuilder = TorrServeLinkBuilder(),
            )
        }

        composeRule.waitForNodeWithTag(torrServeButtonTag(routeRowId(detailsUrl, 1)))
        composeRule.onNodeWithTag(torrServeButtonTag(routeRowId(detailsUrl, 1))).assertExists()
        composeRule.onNodeWithTag(
            torrServeButtonTag(routeRowId(detailsUrl, 0)),
        ).assertDoesNotExist()
    }

    @Test
    fun route_disablesPlaybackWhenNothingSupportedRemains() {
        val detailsUrl = "https://www.lostfilm.today/series/unsupported"
        val repository = RouteFakeDetailsRepository(
            detailsResults = mapOf(
                detailsUrl to mutableListOf(
                    DetailsResult.Success(
                        details = details(
                            detailsUrl = detailsUrl,
                            torrentLinks = listOf(
                                TorrentLink(
                                    label = "1080p",
                                    url = "ftp://example.com/file.torrent",
                                ),
                            ),
                        ),
                        isStale = false,
                    ),
                ),
            ),
        )

        composeRule.setContent {
            DetailsRoute(
                detailsUrl = detailsUrl,
                viewModel = routeViewModel(detailsUrl, repository),
                preferredPlaybackQuality = PlaybackQualityPreference.Q1080,
                actionHandler = succeedingActionHandler(),
                linkBuilder = TorrServeLinkBuilder(),
            )
        }

        composeRule.waitForNodeWithTag("details-primary-action")
        composeRule.onNodeWithTag(
            torrServeButtonTag(routeRowId(detailsUrl, 0)),
        ).assertDoesNotExist()
        composeRule.onNodeWithTag("details-primary-action").assertExists()
        composeRule.onNodeWithText("Недоступно").assertExists()
    }

    @Test
    fun route_passesFullSizeSeasonPosterToTorrServe() {
        val detailsUrl = "https://www.lostfilm.today/series/poster"
        val details = details(
            detailsUrl,
        ).copy(posterUrl = "/Static/Images/362/Posters/image_s9.jpg")
        val viewModel =
            routeViewModel(detailsUrl, RouteFakeDetailsRepository.success(detailsUrl, details))
        val posters = CopyOnWriteArrayList<String>()

        composeRule.setContent {
            DetailsRoute(
                detailsUrl = detailsUrl,
                viewModel = viewModel,
                actionHandler = succeedingActionHandler(),
                linkBuilder = TorrServeLinkBuilder(),
                openTorrServe = { _, _, _, poster, _ ->
                    posters += poster
                    TorrServeOpenResult.Unavailable
                },
            )
        }

        val buttonTag = torrServeButtonTag(routeRowId(detailsUrl, 0))
        composeRule.waitForNodeWithTag(buttonTag)
        composeRule.onNodeWithTag(buttonTag).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(
            listOf("https://www.lostfilm.today/Static/Images/362/Posters/shmoster_s9.jpg"),
            posters,
        )
        assertTrue(TorrServeTrace.report().any { "Launch: unavailable" in it })
    }

    @Test
    fun route_suppresses_repeated_torrserve_clicks_while_busy() {
        val detailsUrl = "https://www.lostfilm.today/series/busy"
        val result = CompletableDeferred<TorrServeOpenResult>()
        val launchCount = AtomicInteger(0)
        val activeLaunches = AtomicInteger(0)

        composeRule.setContent {
            DetailsRoute(
                detailsUrl = detailsUrl,
                viewModel = routeViewModel(
                    detailsUrl,
                    RouteFakeDetailsRepository.success(detailsUrl),
                ),
                actionHandler = succeedingActionHandler(),
                linkBuilder = TorrServeLinkBuilder(),
                openTorrServe = { _, _, _, _, report ->
                    report?.invoke(StreamProgress.Stats(7))
                    report?.invoke(StreamProgress.Buffer(37))
                    launchCount.incrementAndGet()
                    activeLaunches.incrementAndGet()
                    try {
                        result.await()
                    } finally {
                        activeLaunches.decrementAndGet()
                    }
                },
            )
        }

        composeRule.waitForNodeWithTag(torrServeButtonTag(routeRowId(detailsUrl, 0)))

        composeRule.onNodeWithTag(
            torrServeButtonTag(routeRowId(detailsUrl, 0)),
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 5_000) { launchCount.get() == 1 }
        composeRule.waitUntil(timeoutMillis = 5_000) { activeLaunches.get() == 1 }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("37%").assertExists()
        composeRule.onNodeWithTag(
            torrServeButtonTag(routeRowId(detailsUrl, 0)),
        ).performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(1, launchCount.get())

        result.complete(TorrServeOpenResult.Success)
        composeRule.waitUntil(timeoutMillis = 5_000) { activeLaunches.get() == 0 }
        composeRule.onNodeWithTag(torrServeButtonTag(routeRowId(detailsUrl, 0))).assertIsEnabled()
    }

    @Test
    fun route_opensAuthInsteadOfTorrServe_whenAnonymousClicksWatch() {
        val detailsUrl = "https://www.lostfilm.today/series/login-required"
        val authClicks = AtomicInteger(0)
        val launchCount = AtomicInteger(0)

        composeRule.setContent {
            DetailsRoute(
                detailsUrl = detailsUrl,
                viewModel = routeViewModel(
                    detailsUrl = detailsUrl,
                    repository = RouteFakeDetailsRepository.success(detailsUrl),
                    isAuthenticated = false,
                ),
                actionHandler = succeedingActionHandler(),
                linkBuilder = TorrServeLinkBuilder(),
                onAuthClick = { authClicks.incrementAndGet() },
                openTorrServe = { _, _, _, _, _ ->
                    launchCount.incrementAndGet()
                    TorrServeOpenResult.Success
                },
            )
        }

        composeRule.waitForNodeWithTag("details-series-overview-action")
        composeRule.onNodeWithText("Войти в LostFilm").assertExists()
        composeRule.onNodeWithTag("details-series-overview-action").assertIsEnabled()
        composeRule.onNodeWithTag("details-watched-action").assertDoesNotExist()
        composeRule.onNodeWithTag("details-favorite-action").assertDoesNotExist()
        composeRule.onNodeWithTag("details-series-guide-action").assertIsEnabled()
        composeRule.onNodeWithTag("details-primary-action").assertIsEnabled()
        composeRule.onNodeWithTag("details-primary-action")
            .performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(1, authClicks.get())
        assertEquals(0, launchCount.get())
    }

    @Test
    fun route_opensMovieOverview_whenMovieDescriptionActionClicked() {
        val detailsUrl = "https://www.lostfilm.today/movies/Zootopia_2"
        val overviewClicks = CopyOnWriteArrayList<String>()

        composeRule.setContent {
            DetailsRoute(
                detailsUrl = detailsUrl,
                viewModel = routeViewModel(
                    detailsUrl = detailsUrl,
                    repository = RouteFakeDetailsRepository.success(
                        detailsUrl = detailsUrl,
                        details = movieDetails(detailsUrl),
                    ),
                ),
                actionHandler = succeedingActionHandler(),
                linkBuilder = TorrServeLinkBuilder(),
                onOpenMovieOverview = { overviewClicks += it },
            )
        }

        composeRule.waitForNodeWithTag("details-movie-description-action")
        composeRule.onNodeWithTag("details-movie-description-action")
            .performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf(detailsUrl), overviewClicks.toList())
    }

    @Test
    fun serverFailureWaitsForExplicitRetryAndKeepsSelectedLink() {
        val detailsUrl = "https://www.lostfilm.today/series/retry"
        val urls = mutableListOf<String>()
        composeRule.setContent {
            DetailsRoute(
                detailsUrl = detailsUrl,
                viewModel = routeViewModel(
                    detailsUrl,
                    RouteFakeDetailsRepository.success(detailsUrl),
                ),
                actionHandler = succeedingActionHandler(),
                linkBuilder = TorrServeLinkBuilder(),
                openTorrServe = { _, url, _, _, _ ->
                    urls += url
                    if (urls.size == 1) {
                        TorrServeOpenResult.Unavailable
                    } else {
                        TorrServeOpenResult.Success
                    }
                },
            )
        }
        val tag = torrServeButtonTag(routeRowId(detailsUrl, 0))
        composeRule.waitForNodeWithTag(tag)
        composeRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.mainClock.advanceTimeBy(5000)
        composeRule.onNodeWithText("Повторить").assertIsFocused().performClick()
        composeRule.waitForIdle()
        assertEquals(2, urls.size)
        assertEquals(urls.first(), urls.last())
        composeRule.onNodeWithText("Повторить").assertDoesNotExist()
    }

    @Test
    fun route_maps_torrserve_errors_clears_message_and_ignores_stale_completion_after_reentry() {
        val detailsUrl = "https://www.lostfilm.today/series/errors"
        val staleCompletion = CompletableDeferred<TorrServeOpenResult>()
        val responses = CopyOnWriteArrayList(
            listOf(
                CompletableDeferred(TorrServeOpenResult.Unavailable),
                staleCompletion,
                CompletableDeferred(TorrServeOpenResult.LaunchError),
            ),
        )
        var showRoute by mutableStateOf(true)

        composeRule.setContent {
            if (showRoute) {
                DetailsRoute(
                    detailsUrl = detailsUrl,
                    viewModel = routeViewModel(
                        detailsUrl,
                        RouteFakeDetailsRepository.success(detailsUrl),
                    ),
                    actionHandler = succeedingActionHandler(),
                    linkBuilder = TorrServeLinkBuilder(),
                    openTorrServe = { _, _, _, _, _ ->
                        val next = responses.removeAt(0)
                        next.await()
                    },
                )
            }
        }

        composeRule.waitForNodeWithTag(torrServeButtonTag(routeRowId(detailsUrl, 0)))

        composeRule.onNodeWithTag(
            torrServeButtonTag(routeRowId(detailsUrl, 0)),
        ).performSemanticsAction(SemanticsActions.OnClick)

        composeRule.runOnIdle {
            showRoute = false
        }
        staleCompletion.complete(TorrServeOpenResult.LaunchError)

        composeRule.runOnIdle {
            showRoute = true
        }

        composeRule.waitForNodeWithTag(torrServeButtonTag(routeRowId(detailsUrl, 0)))
    }

    @Test
    fun route_state_restoration_with_message_does_not_crash() {
        val detailsUrl = "https://www.lostfilm.today/series/restore"
        val restorationTester = StateRestorationTester(composeRule)

        restorationTester.setContent {
            DetailsRoute(
                detailsUrl = detailsUrl,
                viewModel = routeViewModel(
                    detailsUrl,
                    RouteFakeDetailsRepository.success(detailsUrl),
                ),
                actionHandler = succeedingActionHandler(),
                linkBuilder = TorrServeLinkBuilder(),
                openTorrServe = { _, _, _, _, _ -> TorrServeOpenResult.Unavailable },
            )
        }

        composeRule.waitForNodeWithTag(torrServeButtonTag(routeRowId(detailsUrl, 0)))
        composeRule.onNodeWithTag(
            torrServeButtonTag(routeRowId(detailsUrl, 0)),
        ).performSemanticsAction(SemanticsActions.OnClick)

        restorationTester.emulateSavedInstanceStateRestore()

        composeRule.waitForNodeWithTag(torrServeButtonTag(routeRowId(detailsUrl, 0)))
    }

    @Test
    fun route_recreates_view_model_when_details_url_changes() {
        val firstUrl = "https://www.lostfilm.today/series/first"
        val secondUrl = "https://www.lostfilm.today/series/second"
        val repository = RouteFakeDetailsRepository(
            detailsResults = mapOf(
                firstUrl to
                    mutableListOf(
                        DetailsResult.Success(details(firstUrl, titleRu = "First"), false),
                    ),
                secondUrl to
                    mutableListOf(
                        DetailsResult.Success(details(secondUrl, titleRu = "Second"), false),
                    ),
            ),
        )
        var currentUrl by mutableStateOf(firstUrl)

        composeRule.setContent {
            DetailsRoute(
                detailsUrl = currentUrl,
                viewModel = routeViewModel(currentUrl, repository),
                actionHandler = succeedingActionHandler(),
                linkBuilder = TorrServeLinkBuilder(),
            )
        }

        composeRule.waitForNodeWithText("First")
        composeRule.onNodeWithText("First").assertExists()

        composeRule.runOnIdle {
            currentUrl = secondUrl
        }

        composeRule.waitForNodeWithText("Second")
        composeRule.onNodeWithText("Second").assertExists()
        assertEquals(listOf(firstUrl, secondUrl), repository.loadedDetailsUrls)
    }

    @Test
    fun route_keeps_loading_error_and_retry_behavior_after_moving_view_model_ownership() {
        val detailsUrl = "https://www.lostfilm.today/series/retry"
        val repository = RouteFakeDetailsRepository(
            detailsResults = mapOf(
                detailsUrl to mutableListOf(
                    DetailsResult.Error(detailsUrl, "boom"),
                    DetailsResult.Success(details(detailsUrl, titleRu = "Recovered"), false),
                ),
            ),
        )

        composeRule.setContent {
            DetailsRoute(
                detailsUrl = detailsUrl,
                viewModel = routeViewModel(detailsUrl, repository),
                actionHandler = succeedingActionHandler(),
                linkBuilder = TorrServeLinkBuilder(),
            )
        }

        composeRule.waitForNodeWithText("boom")
        composeRule.onNodeWithText("boom").assertExists()
        composeRule.onNodeWithText("Повторить").performClick()
        composeRule.waitForNodeWithText("Recovered")
        composeRule.onNodeWithText("Recovered").assertExists()
    }

    @Test
    fun route_marksEpisodeWatchedAfterSuccessfulTorrServeOpen_andNotifiesHome() {
        val detailsUrl = "https://www.lostfilm.today/series/mark"
        val repository = RouteFakeDetailsRepository.success(detailsUrl)
        val watchedDetailsUrls = CopyOnWriteArrayList<String>()
        val channelSyncCalls = AtomicInteger(0)
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this)
        }
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        var nowMs = 1_000L

        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                DetailsRoute(
                    detailsUrl = detailsUrl,
                    viewModel = routeViewModel(detailsUrl, repository, clock = { nowMs }),
                    actionHandler = succeedingActionHandler(),
                    linkBuilder = TorrServeLinkBuilder(),
                    onMarkedWatched = { watchedDetailsUrls += it },
                    onChannelContentChanged = { channelSyncCalls.incrementAndGet() },
                    openTorrServe = { _, _, _, _, _ -> TorrServeOpenResult.Success },
                )
            }
        }

        composeRule.waitForNodeWithTag("details-watched-action")
        composeRule.onNodeWithTag("details-watched-action").assertIsNotSelected()
        composeRule.waitForNodeWithTag(torrServeButtonTag(routeRowId(detailsUrl, 0)))
        composeRule.onNodeWithTag(torrServeButtonTag(routeRowId(detailsUrl, 0)))
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        // Сразу после запуска плеера серия ещё не отмечена.
        assertEquals(emptyList<Pair<String, String>>(), repository.markedEpisodes)

        // Возврат из плеера после достаточной по длительности сессии.
        nowMs += MIN_PLAYBACK_SESSION_MS
        composeRule.runOnIdle {
            owner.lifecycle.currentState = Lifecycle.State.STARTED
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
        }
        composeRule.waitUntil(timeoutMillis = 5_000) { watchedDetailsUrls.isNotEmpty() }

        assertEquals(listOf(detailsUrl to "362009013"), repository.markedEpisodes)
        assertEquals(listOf(detailsUrl), watchedDetailsUrls)
        assertEquals(1, channelSyncCalls.get())
        composeRule.onNodeWithTag("details-watched-action").assertIsSelected()
        // Фокус после возврата из плеера — на кнопке «Просмотрено».
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching {
                composeRule.onNodeWithTag("details-watched-action").assertIsFocused()
                true
            }.getOrDefault(false)
        }
    }

    @Test
    fun route_doesNotMarkWatched_whenLeavingPlayerTooSoon() {
        val detailsUrl = "https://www.lostfilm.today/series/too-soon"
        val repository = RouteFakeDetailsRepository.success(detailsUrl)
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this)
        }
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        var nowMs = 1_000L

        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                DetailsRoute(
                    detailsUrl = detailsUrl,
                    viewModel = routeViewModel(detailsUrl, repository, clock = { nowMs }),
                    actionHandler = succeedingActionHandler(),
                    linkBuilder = TorrServeLinkBuilder(),
                    openTorrServe = { _, _, _, _, _ -> TorrServeOpenResult.Success },
                )
            }
        }

        val playTag = torrServeButtonTag(routeRowId(detailsUrl, 0))
        composeRule.waitForNodeWithTag(playTag)
        composeRule.onNodeWithTag(playTag).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(emptyList<Pair<String, String>>(), repository.markedEpisodes)

        // Вернулись почти сразу — серия не должна отметиться.
        composeRule.runOnIdle {
            owner.lifecycle.currentState = Lifecycle.State.STARTED
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
        }
        composeRule.waitForIdle()
        assertEquals(emptyList<Pair<String, String>>(), repository.markedEpisodes)

        // Повторный запуск и достаточно долгий просмотр — отметка ставится один раз.
        composeRule.onNodeWithTag(playTag).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        nowMs += MIN_PLAYBACK_SESSION_MS
        composeRule.runOnIdle {
            owner.lifecycle.currentState = Lifecycle.State.STARTED
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
        }
        composeRule.waitUntil(timeoutMillis = 5_000) { repository.markedEpisodes.isNotEmpty() }
        assertEquals(listOf(detailsUrl to "362009013"), repository.markedEpisodes)

        // Ещё один ON_RESUME без нового запуска ничего не добавляет.
        composeRule.runOnIdle {
            owner.lifecycle.currentState = Lifecycle.State.STARTED
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
        }
        composeRule.waitForIdle()
        assertEquals(listOf(detailsUrl to "362009013"), repository.markedEpisodes)
    }

    @Test
    fun route_marksWatchedAfterUnexpectedResume_onlyWithPendingLaunch() {
        val detailsUrl = "https://www.lostfilm.today/series/resume-only"
        val repository = RouteFakeDetailsRepository.success(detailsUrl)
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this)
        }
        owner.lifecycle.currentState = Lifecycle.State.RESUMED

        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                DetailsRoute(
                    detailsUrl = detailsUrl,
                    viewModel = routeViewModel(detailsUrl, repository),
                    actionHandler = succeedingActionHandler(),
                    linkBuilder = TorrServeLinkBuilder(),
                    openTorrServe = { _, _, _, _, _ -> TorrServeOpenResult.Success },
                )
            }
        }

        composeRule.waitForNodeWithTag(torrServeButtonTag(routeRowId(detailsUrl, 0)))

        // Обычный возврат на экран без запуска плеера не должен ничего отмечать.
        composeRule.runOnIdle {
            owner.lifecycle.currentState = Lifecycle.State.STARTED
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
        }
        composeRule.waitForIdle()
        assertEquals(emptyList<Pair<String, String>>(), repository.markedEpisodes)
    }

    @Test
    fun route_showsWatchedMarkFailedMessage_whenServerRejectsMark() {
        val detailsUrl = "https://www.lostfilm.today/series/mark-failed"
        val repository = RouteFakeDetailsRepository.success(
            detailsUrl = detailsUrl,
            markedResults = mutableListOf(null),
        )
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this)
        }
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        var nowMs = 1_000L

        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                DetailsRoute(
                    detailsUrl = detailsUrl,
                    viewModel = routeViewModel(detailsUrl, repository, clock = { nowMs }),
                    actionHandler = succeedingActionHandler(),
                    linkBuilder = TorrServeLinkBuilder(),
                    openTorrServe = { _, _, _, _, _ -> TorrServeOpenResult.Success },
                )
            }
        }

        ShadowToast.reset()
        val playTag = torrServeButtonTag(routeRowId(detailsUrl, 0))
        composeRule.waitForNodeWithTag(playTag)
        composeRule.onNodeWithTag(playTag).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        nowMs += MIN_PLAYBACK_SESSION_MS
        composeRule.runOnIdle {
            owner.lifecycle.currentState = Lifecycle.State.STARTED
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
        }
        val message =
            "Не удалось отметить как просмотренное. Проверьте соединение и попробуйте ещё раз"
        composeRule.waitForNodeWithText(message)
        composeRule.onNodeWithTag("details-watched-mark-failed").assertIsDisplayed()
        composeRule.onAllNodesWithText(message).assertCountEquals(1)
        assertFalse(ShadowToast.showedToast(message))
        assertEquals(listOf(detailsUrl to "362009013"), repository.markedEpisodes)
    }

    @Test
    fun route_notifiesHome_afterManualWatchedMutation() {
        val detailsUrl = "https://www.lostfilm.today/series/manual-mark"
        val repository = RouteFakeDetailsRepository.success(detailsUrl)
        val watchedDetailsUrls = CopyOnWriteArrayList<String>()
        val channelSyncCalls = AtomicInteger(0)

        composeRule.setContent {
            DetailsRoute(
                detailsUrl = detailsUrl,
                viewModel = routeViewModel(detailsUrl, repository),
                actionHandler = succeedingActionHandler(),
                linkBuilder = TorrServeLinkBuilder(),
                onMarkedWatched = { watchedDetailsUrls += it },
                onChannelContentChanged = { channelSyncCalls.incrementAndGet() },
            )
        }

        composeRule.waitForNodeWithTag("details-watched-action")
        composeRule.onNodeWithTag("details-watched-action")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 5_000) { watchedDetailsUrls.isNotEmpty() }

        assertEquals(listOf(detailsUrl to "362009013"), repository.markedEpisodes)
        assertEquals(listOf(detailsUrl), watchedDetailsUrls)
        assertEquals(1, channelSyncCalls.get())
    }

    @Test
    fun route_notifiesHome_afterReadingWatchedStateAndAfterManualUnwatchedMutation() {
        val detailsUrl = "https://www.lostfilm.today/series/manual-unmark"
        val repository = RouteFakeDetailsRepository.success(detailsUrl, watchedStateResult = true)
        val watchedChanges = CopyOnWriteArrayList<Pair<String, Boolean>>()
        val channelSyncCalls = AtomicInteger(0)
        var collectJob: Job? = null

        composeRule.setContent {
            DetailsRoute(
                detailsUrl = detailsUrl,
                viewModel = routeViewModel(detailsUrl, repository),
                actionHandler = succeedingActionHandler(),
                linkBuilder = TorrServeLinkBuilder(),
                onChannelContentChanged = { channelSyncCalls.incrementAndGet() },
            )
        }

        // Подписываемся на Flow репозитория, как это делают Home/Guide/History.
        composeRule.runOnIdle {
            collectJob = CoroutineScope(Dispatchers.Unconfined).launch {
                repository.observeEpisodeWatchedChanges().collect { change ->
                    watchedChanges += change.detailsUrl to change.isWatched
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            watchedChanges == listOf(detailsUrl to true)
        }
        assertEquals(emptyList<Pair<String, String>>(), repository.markedEpisodes)
        assertEquals(0, channelSyncCalls.get())
        composeRule.waitForNodeWithTag("details-watched-action")
        composeRule.onNodeWithTag("details-watched-action")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            watchedChanges == listOf(detailsUrl to true, detailsUrl to false)
        }
        composeRule.runOnIdle { collectJob?.cancel() }

        assertEquals(listOf(detailsUrl to "362009013"), repository.markedEpisodes)
        assertEquals(listOf(detailsUrl to true, detailsUrl to false), watchedChanges)
        assertEquals(1, channelSyncCalls.get())
    }

    @Test
    fun route_notifiesFavoriteContentChanged_afterSuccessfulFavoriteMutation() {
        val detailsUrl = "https://www.lostfilm.today/series/favorite"
        val repository = RouteFakeDetailsRepository.success(
            detailsUrl = detailsUrl,
            details = details(detailsUrl).copy(
                favoriteTargetId = 915,
                isFavorite = false,
            ),
        ).apply {
            favoriteResults += FavoriteMutationResult.Updated
        }
        val favoriteChanges = CopyOnWriteArrayList<Pair<String, Boolean>>()

        composeRule.setContent {
            DetailsRoute(
                detailsUrl = detailsUrl,
                viewModel = routeViewModel(detailsUrl, repository),
                actionHandler = succeedingActionHandler(),
                linkBuilder = TorrServeLinkBuilder(),
                onFavoriteContentChanged = { changedDetailsUrl, isFavorite ->
                    favoriteChanges += changedDetailsUrl to isFavorite
                },
            )
        }

        composeRule.waitForNodeWithTag("details-favorite-action")
        composeRule.onNodeWithTag("details-favorite-action")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 5_000) { favoriteChanges.size == 1 }

        assertEquals(listOf(detailsUrl to true), favoriteChanges)
        assertEquals(listOf(detailsUrl to true), repository.favoriteRequests)
    }

    @Test
    fun route_updatesFavoriteActionWhenAuthenticationStateChanges() {
        val detailsUrl = "https://www.lostfilm.today/series/auth-sync"
        val authRepository = DetailsTestAuthRepository(false)
        val repository = RouteFakeDetailsRepository.success(
            detailsUrl = detailsUrl,
            details = details(detailsUrl).copy(
                favoriteTargetId = 915,
                isFavorite = false,
            ),
        ).apply {
            favoriteResults += FavoriteMutationResult.Updated
        }
        val viewModel = DetailsViewModel(
            repository = repository,
            favoritesRepository = repository,
            authRepository = authRepository,
            savedStateHandle = SavedStateHandle(
                mapOf(
                    AppDestination.Details.DETAILS_URL_ARG to detailsUrl,
                ),
            ),
            ioDispatcher = Dispatchers.Unconfined,
            clock = { 0L },
        )

        composeRule.setContent {
            DetailsRoute(
                detailsUrl = detailsUrl,
                viewModel = viewModel,
                actionHandler = succeedingActionHandler(),
                linkBuilder = TorrServeLinkBuilder(),
            )
        }

        composeRule.waitForNodeWithTag("details-primary-action")
        composeRule.onNodeWithText("Войти в LostFilm").assertExists()
        composeRule.onNodeWithTag("details-favorite-action").assertDoesNotExist()

        assertEquals(emptyList<Pair<String, Boolean>>(), repository.favoriteRequests)

        composeRule.runOnIdle {
            authRepository.setAuthenticated(true)
        }

        composeRule.waitForNodeWithText("В избранное")
        composeRule.onNodeWithTag("details-favorite-action")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 5_000) { repository.favoriteRequests.size == 1 }

        assertEquals(listOf(detailsUrl to true), repository.favoriteRequests)
    }

    @Test
    fun route_showsSeriesDescriptionWhenEpisodeHasNoOverview() {
        val url = "https://www.lostfilm.today/series/example/season_1/episode_2/"
        val repository = RouteFakeDetailsRepository.success(url)
        composeRule.setContent {
            DetailsRoute(
                detailsUrl = url,
                viewModel = routeViewModel(url, repository),
                actionHandler = succeedingActionHandler(),
                linkBuilder = TorrServeLinkBuilder(),
            )
        }

        composeRule.waitForNodeWithTag("details-series-guide-action")
        composeRule.onNodeWithText("О сериале · Описание сериала").assertExists()
    }

    @Test
    fun route_callsOnOpenSeriesGuide_whenGuideActionIsClicked() {
        val detailsUrl = "https://www.lostfilm.today/series/guide"
        var openedGuideUrl: String? = null

        composeRule.setContent {
            DetailsRoute(
                detailsUrl = detailsUrl,
                viewModel = routeViewModel(
                    detailsUrl,
                    RouteFakeDetailsRepository.success(detailsUrl),
                ),
                actionHandler = succeedingActionHandler(),
                linkBuilder = TorrServeLinkBuilder(),
                onOpenSeriesGuide = { openedGuideUrl = it },
            )
        }

        composeRule.waitForNodeWithTag("details-series-guide-action")
        composeRule.onNodeWithTag("details-series-guide-action")
            .performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(detailsUrl, openedGuideUrl)
    }
}

private fun ComposeContentTestRule.waitForNodeWithTag(tag: String) {
    waitUntil(timeoutMillis = 5_000) {
        onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }
}

private fun ComposeContentTestRule.waitForNodeWithText(text: String) {
    waitUntil(timeoutMillis = 5_000) {
        onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }
}

private fun routeViewModel(
    detailsUrl: String,
    repository: LostFilmRepository,
    isAuthenticated: Boolean = true,
    clock: () -> Long = { System.currentTimeMillis() },
    savedStateHandle: SavedStateHandle = SavedStateHandle(
        mapOf(
            AppDestination.Details.DETAILS_URL_ARG to detailsUrl,
        ),
    ),
): DetailsViewModel = DetailsViewModel(
    repository = repository,
    favoritesRepository = repository as FavoritesRepository,
    authRepository = DetailsTestAuthRepository(isAuthenticated),
    savedStateHandle = savedStateHandle,
    ioDispatcher = Dispatchers.Unconfined,
    clock = clock,
)

private fun succeedingActionHandler(): TorrServeActionHandler = TorrServeActionHandler(
    builder = IdentityBuilder(),
    probe = AlwaysAvailableChecker(),
    launcher = ImmediateLauncher(TorrServeOpenResult.Success),
)

private fun torrServeButtonTag(rowId: String) = "torrent-torrserve-$rowId"
private fun routeRowId(detailsUrl: String, index: Int) = "$detailsUrl-$index"

private class IdentityBuilder : TorrServeSourceBuilder {
    override fun build(rawUrl: String): String = rawUrl
}

private class AlwaysAvailableChecker : TorrServeAvailabilityChecker {
    override suspend fun isAvailable(): Boolean = true
}

private class ImmediateLauncher(private val result: TorrServeOpenResult) : TorrServeUrlLauncher {
    override suspend fun launch(
        context: android.content.Context,
        torrServeUrl: String,
        title: String,
        poster: String,
    ): Boolean = result == TorrServeOpenResult.Success
}

private class RouteFakeDetailsRepository(
    detailsResults: Map<String, MutableList<DetailsResult>>,
    private val watchedStateResult: Boolean? = false,
    private val markedResults: MutableList<Boolean?> = mutableListOf(),
) : RepositoryFake() {
    private val scriptedResults = ConcurrentHashMap(detailsResults)
    val loadedDetailsUrls = CopyOnWriteArrayList<String>()
    val markedEpisodes = CopyOnWriteArrayList<Pair<String, String>>()
    val loadedWatchedUrls = CopyOnWriteArrayList<String>()
    val favoriteResults = CopyOnWriteArrayList<FavoriteMutationResult>()
    val favoriteRequests = CopyOnWriteArrayList<Pair<String, Boolean>>()
    val watchedChangesFlow = MutableSharedFlow<EpisodeWatchedChange>(
        replay = 1,
        extraBufferCapacity = 64,
    )

    override fun observeEpisodeWatchedChanges(): Flow<EpisodeWatchedChange> =
        watchedChangesFlow.asSharedFlow()

    override suspend fun loadPage(pageNumber: Int): PageState {
        error("Page loading is not used in details route tests")
    }

    override suspend fun loadDetails(detailsUrl: String): DetailsResult {
        loadedDetailsUrls += detailsUrl
        return scriptedResults[detailsUrl]?.removeAt(0)
            ?: error("No scripted details result for $detailsUrl")
    }

    override suspend fun loadSeriesOverview(detailsUrl: String) = SeriesOverviewResult.Success(
        SeriesOverview(detailsUrl, "Title", descriptionRu = "Описание сериала"),
    )

    override suspend fun loadSeriesGuide(
        detailsUrl: String,
    ): com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult =
        com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult.Error("not needed")

    override suspend fun loadWatchedState(detailsUrl: String): Boolean? {
        loadedWatchedUrls += detailsUrl
        watchedStateResult?.let { isWatched ->
            watchedChangesFlow.tryEmit(
                EpisodeWatchedChange(detailsUrl = detailsUrl, isWatched = isWatched),
            )
        }
        return watchedStateResult
    }

    override suspend fun setEpisodeWatched(
        detailsUrl: String,
        playEpisodeId: String,
        targetWatched: Boolean,
    ): Boolean? {
        markedEpisodes += detailsUrl to playEpisodeId
        val result = if (markedResults.isEmpty()) targetWatched else markedResults.removeAt(0)
        result?.let { isWatched ->
            watchedChangesFlow.tryEmit(
                EpisodeWatchedChange(
                    detailsUrl = detailsUrl,
                    playEpisodeId = playEpisodeId,
                    isWatched = isWatched,
                ),
            )
        }
        return result
    }

    override suspend fun setFavorite(
        detailsUrl: String,
        targetFavorite: Boolean,
    ): FavoriteMutationResult {
        favoriteRequests += detailsUrl to targetFavorite
        return if (favoriteResults.isEmpty()) {
            FavoriteMutationResult.RequiresLogin
        } else {
            favoriteResults.removeAt(0)
        }
    }

    override fun observeFavoriteReleases(
        pageNumber: Int,
        filter: ReleaseWatchFilter,
        latestOnly: Boolean,
    ): Flow<FavoriteReleasesResult> = flow {
        emit(FavoriteReleasesResult.Unavailable())
    }

    override suspend fun invalidateCache() {}

    companion object {
        fun success(
            detailsUrl: String,
            details: ReleaseDetails = details(detailsUrl),
            watchedStateResult: Boolean? = false,
            markedResults: MutableList<Boolean?> = mutableListOf(),
        ): RouteFakeDetailsRepository = RouteFakeDetailsRepository(
            detailsResults = mapOf(
                detailsUrl to mutableListOf(
                    DetailsResult.Success(details, false),
                ),
            ),
            watchedStateResult = watchedStateResult,
            markedResults = markedResults,
        )
    }
}

private fun details(
    detailsUrl: String,
    titleRu: String = "Title",
    torrentLinks: List<TorrentLink> = listOf(
        TorrentLink(label = "Torrent", url = "https://example.com/file.torrent"),
    ),
): ReleaseDetails = ReleaseDetails(
    detailsUrl = detailsUrl,
    kind = ReleaseKind.SERIES,
    titleRu = titleRu,
    seasonNumber = 1,
    episodeNumber = 2,
    releaseDateRu = "14 марта 2026",
    posterUrl = "https://example.com/poster.jpg",
    fetchedAt = 0L,
    playEpisodeId = "362009013",
    torrentLinks = torrentLinks,
)

private fun movieDetails(detailsUrl: String): ReleaseDetails = ReleaseDetails(
    detailsUrl = detailsUrl,
    kind = ReleaseKind.MOVIE,
    movieMetadata = MovieMetadata(),
    titleRu = "Зверополис 2",
    seasonNumber = null,
    episodeNumber = null,
    releaseDateRu = "27 ноября 2025",
    posterUrl = "https://example.com/poster.jpg",
    fetchedAt = 0L,
    playEpisodeId = "1080001001",
    torrentLinks = listOf(
        TorrentLink(label = "1080p", url = "https://example.com/file.torrent"),
    ),
    episodeOverviewRu = "Описание фильма с LostFilm",
)
