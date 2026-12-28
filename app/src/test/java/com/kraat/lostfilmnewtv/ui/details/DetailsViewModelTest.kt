package com.kraat.lostfilmnewtv.ui.details

import androidx.lifecycle.SavedStateHandle
import com.kraat.lostfilmnewtv.data.auth.AuthRepositoryContract
import com.kraat.lostfilmnewtv.data.model.AuthState
import com.kraat.lostfilmnewtv.data.model.FavoriteMetadata
import com.kraat.lostfilmnewtv.data.model.FavoriteMutationResult
import com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult
import com.kraat.lostfilmnewtv.data.model.FavoriteTargetKind
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.TorrentLink
import com.kraat.lostfilmnewtv.data.repository.DetailsResult
import com.kraat.lostfilmnewtv.data.repository.FavoriteChanges
import com.kraat.lostfilmnewtv.data.repository.RepositoryFake
import com.kraat.lostfilmnewtv.data.repository.SeriesOverviewResult
import com.kraat.lostfilmnewtv.navigation.AppDestination
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DetailsViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun seriesDetails_showSeasonEpisodeAndRuDateBeforeAuthStateArrives() = runTest(dispatcher) {
        val repository = FakeDetailsRepository(
            detailsResult = DetailsResult.Success(
                details = details(
                    kind = ReleaseKind.SERIES,
                    titleRu = "9-1-1",
                    seasonNumber = 9,
                    episodeNumber = 13,
                    releaseDateRu = "14 марта 2026",
                ),
                isStale = false,
            ),
        )
        val viewModel = DetailsViewModel(
            repository = repository,
            favoritesRepository = repository,
            authRepository = object : AuthRepositoryContract by DetailsTestAuthRepository() {
                override fun observeAuthState(): Flow<AuthState> = emptyFlow()
            },
            savedStateHandle = SavedStateHandle(
                mapOf(
                    AppDestination.Details.DETAILS_URL_ARG to
                        "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/",
                ),
            ),
            ioDispatcher = dispatcher,
            clock = { 0L },
        )

        assertEquals(true, viewModel.uiState.value.isLoading)
        viewModel.onStart()
        advanceUntilIdle()

        assertEquals("9-1-1", viewModel.uiState.value.details?.titleRu)
        assertEquals(9, viewModel.uiState.value.details?.seasonNumber)
        assertEquals(13, viewModel.uiState.value.details?.episodeNumber)
        assertEquals("14 марта 2026", viewModel.uiState.value.details?.releaseDateRu)
    }

    @Test
    fun movieDetails_hideSeasonEpisode() = runTest(dispatcher) {
        val repository = FakeDetailsRepository(
            detailsResult = DetailsResult.Success(
                details = details(
                    kind = ReleaseKind.MOVIE,
                    titleRu = "Необратимость",
                    seasonNumber = null,
                    episodeNumber = null,
                    releaseDateRu = "13 марта 2026",
                ),
                isStale = false,
            ),
        )
        val viewModel = DetailsViewModel(
            repository = repository,
            favoritesRepository = repository,
            authRepository = DetailsTestAuthRepository(),
            savedStateHandle = SavedStateHandle(
                mapOf(
                    AppDestination.Details.DETAILS_URL_ARG to
                        "https://www.lostfilm.today/movies/Irreversible",
                ),
            ),
            ioDispatcher = dispatcher,
            clock = { 0L },
        )

        viewModel.onStart()
        advanceUntilIdle()

        assertEquals("Необратимость", viewModel.uiState.value.details?.titleRu)
        assertNull(viewModel.uiState.value.details?.seasonNumber)
        assertNull(viewModel.uiState.value.details?.episodeNumber)
    }

    @Test
    fun startAndRetry_doNotExposeRouteOwnedTorrServeMessageState() = runTest(dispatcher) {
        val repository = FakeDetailsRepository(
            detailsResult = DetailsResult.Success(
                details = details(
                    kind = ReleaseKind.SERIES,
                    titleRu = "9-1-1",
                    seasonNumber = 9,
                    episodeNumber = 13,
                    releaseDateRu = "14 марта 2026",
                ),
                isStale = false,
            ),
        )
        val viewModel = DetailsViewModel(
            repository = repository,
            favoritesRepository = repository,
            authRepository = DetailsTestAuthRepository(),
            savedStateHandle = SavedStateHandle(
                mapOf(
                    AppDestination.Details.DETAILS_URL_ARG to
                        "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/",
                ),
            ),
            ioDispatcher = dispatcher,
            clock = { 0L },
        )

        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onRetry()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun retry_ignoresOlderLoadResult_whenPreviousRequestFinishesLater() = runTest(dispatcher) {
        val firstResult = CompletableDeferred<DetailsResult>()
        val secondResult = CompletableDeferred<DetailsResult>()
        val repository = SequencedDetailsRepository(
            results = listOf(firstResult, secondResult),
        )
        val viewModel = DetailsViewModel(
            repository = repository,
            favoritesRepository = repository,
            authRepository = DetailsTestAuthRepository(),
            savedStateHandle = SavedStateHandle(
                mapOf(
                    AppDestination.Details.DETAILS_URL_ARG to
                        "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/",
                ),
            ),
            ioDispatcher = dispatcher,
            clock = { 0L },
        )

        viewModel.onStart()
        runCurrent()
        viewModel.onRetry()
        runCurrent()

        secondResult.complete(
            DetailsResult.Success(
                details = details(
                    kind = ReleaseKind.SERIES,
                    titleRu = "Recovered",
                    seasonNumber = 9,
                    episodeNumber = 13,
                    releaseDateRu = "14 марта 2026",
                ),
                isStale = false,
            ),
        )
        advanceUntilIdle()

        firstResult.complete(
            DetailsResult.Error(
                detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/",
                message = "boom",
            ),
        )
        advanceUntilIdle()

        assertEquals("Recovered", viewModel.uiState.value.details?.titleRu)
        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun feedAndPlaybackDoNotWaitForMetadataOrWatchState() = runTest(dispatcher) {
        val item = details(ReleaseKind.SERIES, "Feed", 1, 2, "today")
        val preview = CompletableDeferred<DetailsResult>()
        val metadata = CompletableDeferred<DetailsResult>()
        val watched = CompletableDeferred<Boolean>()
        val links = listOf(TorrentLink("SD", "https://example.org/video"))
        val repository = object : PreviewThenExtrasRepository(
            DetailsResult.Success(item, false),
            metadata,
        ) {
            override suspend fun loadFeedPreview(detailsUrl: String) = item
            override suspend fun loadDetailsPreview(detailsUrl: String) = preview.await()
            override suspend fun refreshPlayback(details: ReleaseDetails) =
                details.copy(torrentLinks = links)
            override suspend fun loadWatchedState(detailsUrl: String) = watched.await()
        }
        val viewModel = createProgressiveViewModel(repository)
        viewModel.onStart()
        runCurrent()
        assertEquals(item, viewModel.uiState.value.details)
        assertEquals(true, viewModel.uiState.value.isPlaybackLoading)

        val full = item.copy(titleRu = "Preview", playEpisodeId = "42")
        preview.complete(DetailsResult.Success(full, false))
        runCurrent()
        assertEquals(links, viewModel.uiState.value.details?.torrentLinks)
        assertEquals(false, viewModel.uiState.value.isPlaybackLoading)
        assertEquals(true, viewModel.uiState.value.isWatchedStateLoading)

        metadata.complete(DetailsResult.Success(full.copy(isFavorite = true), false))
        watched.complete(true)
        advanceUntilIdle()
        assertEquals(true, viewModel.uiState.value.details?.isFavorite)
        assertEquals(true, viewModel.uiState.value.isWatched)
        assertEquals(links, viewModel.uiState.value.details?.torrentLinks)
    }

    @Test
    fun metadataDoesNotWaitForPlaybackAndSurvivesLateLinks() = runTest(dispatcher) {
        val item = details(ReleaseKind.SERIES, "Preview", 1, 2, "today")
        val playback = CompletableDeferred<ReleaseDetails>()
        val repository = object : PreviewThenExtrasRepository(
            DetailsResult.Success(item, false),
            CompletableDeferred(DetailsResult.Success(item.copy(isFavorite = true), false)),
        ) {
            override suspend fun refreshPlayback(details: ReleaseDetails) = playback.await()
        }
        val viewModel = createProgressiveViewModel(repository)
        viewModel.onStart()
        runCurrent()
        assertEquals(true, viewModel.uiState.value.details?.isFavorite)
        assertEquals(true, viewModel.uiState.value.isPlaybackLoading)
        playback.complete(item.copy(playEpisodeId = "42"))
        advanceUntilIdle()
        assertEquals(true, viewModel.uiState.value.details?.isFavorite)
        assertEquals("42", viewModel.uiState.value.details?.playEpisodeId)
        assertEquals(false, viewModel.uiState.value.isPlaybackLoading)
    }

    @Test
    fun seriesCardShowsImmediatelyThenLoadsResolvedEpisode() = runTest(dispatcher) {
        val target = CompletableDeferred<String>()
        val item = details(ReleaseKind.SERIES, "Episode", 2, 3, "today")
        val repository = object : PreviewThenExtrasRepository(
            DetailsResult.Success(item, false),
            CompletableDeferred(DetailsResult.Success(item, false)),
        ) {
            override suspend fun resolveSeriesEntryUrl(seriesUrl: String) = target.await()
            override suspend fun loadDetailsPreview(detailsUrl: String): DetailsResult {
                assertEquals(item.detailsUrl, detailsUrl)
                return super.loadDetailsPreview(detailsUrl)
            }
        }
        val viewModel = createProgressiveViewModel(repository, "Series")
        assertEquals("Series", viewModel.uiState.value.details?.titleRu)
        viewModel.onStart()
        runCurrent()
        assertNull(viewModel.uiState.value.details?.episodeNumber)
        target.complete(item.detailsUrl)
        advanceUntilIdle()
        assertEquals(3, viewModel.uiState.value.details?.episodeNumber)
        assertNull(viewModel.guideFallback.value)
    }

    @Test
    fun unresolvedSeriesOpensGuide() = runTest(dispatcher) {
        val repository = PreviewThenExtrasRepository(
            DetailsResult.Error("unused", "unexpected"),
            CompletableDeferred(),
        )
        val viewModel = createProgressiveViewModel(repository, "Series")
        viewModel.onStart()
        advanceUntilIdle()
        assertEquals("https://www.lostfilm.today/example", viewModel.guideFallback.value)
    }

    private fun createProgressiveViewModel(
        repository: RepositoryFake,
        seriesTitle: String? = null,
    ) = DetailsViewModel(
        repository = repository,
        favoritesRepository = repository,
        authRepository = DetailsTestAuthRepository(),
        savedStateHandle = SavedStateHandle(
            mapOf(
                AppDestination.Details.DETAILS_URL_ARG to "https://www.lostfilm.today/example",
                AppDestination.Details.SERIES_TITLE to seriesTitle,
            ),
        ),
        ioDispatcher = dispatcher,
        clock = { 0L },
    )

    @Test
    fun onStart_showsPreviewBeforeDetailsExtrasComplete() = runTest(dispatcher) {
        val extrasResult = CompletableDeferred<DetailsResult>()
        val repository = PreviewThenExtrasRepository(
            previewResult = DetailsResult.Success(
                details = details(
                    kind = ReleaseKind.SERIES,
                    titleRu = "Preview",
                    seasonNumber = 9,
                    episodeNumber = 13,
                    releaseDateRu = "14 марта 2026",
                ),
                isStale = false,
            ),
            extrasResult = extrasResult,
        )
        val viewModel = DetailsViewModel(
            repository = repository,
            favoritesRepository = repository,
            authRepository = DetailsTestAuthRepository(),
            savedStateHandle = SavedStateHandle(
                mapOf(
                    AppDestination.Details.DETAILS_URL_ARG to
                        "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/",
                ),
            ),
            ioDispatcher = dispatcher,
            clock = { 0L },
        )

        viewModel.onStart()
        runCurrent()

        assertEquals("Preview", viewModel.uiState.value.details?.titleRu)
        assertEquals(false, viewModel.uiState.value.isLoading)

        extrasResult.complete(
            DetailsResult.Success(
                details = details(
                    kind = ReleaseKind.SERIES,
                    titleRu = "Preview",
                    seasonNumber = 9,
                    episodeNumber = 13,
                    releaseDateRu = "14 марта 2026",
                ).copy(seriesStatusRu = "Enriched"),
                isStale = false,
            ),
        )
        advanceUntilIdle()

        assertEquals("Enriched", viewModel.uiState.value.details?.seriesStatusRu)
    }

    @Test
    fun openEpisodeTracksOnlyChangesForItsSeries() = runTest(dispatcher) {
        val item = (seriesDetailsResult() as DetailsResult.Success).details.copy(
            favoriteTargetKind = FavoriteTargetKind.SERIES,
            favoriteTargetId = 915,
            isFavorite = false,
        )
        val repository = FakeDetailsRepository(DetailsResult.Success(item, false))
        val handle = SavedStateHandle(
            mapOf(
                AppDestination.Details.DETAILS_URL_ARG to item.detailsUrl,
            ),
        )
        val viewModel = playbackViewModel(repository, dispatcher, handle) { 0L }
        viewModel.onStart()
        advanceUntilIdle()
        val changes = repository.favoriteChanges
        fun change(kind: FavoriteTargetKind, favorite: Boolean) {
            changes.value = changes.value.updated(FavoriteMetadata(915, kind, favorite))
        }
        change(FavoriteTargetKind.MOVIE, true)
        advanceUntilIdle()
        assertEquals(false, viewModel.uiState.value.details?.isFavorite)
        change(FavoriteTargetKind.SERIES, true)
        advanceUntilIdle()
        assertEquals(true, viewModel.uiState.value.details?.isFavorite)
        change(FavoriteTargetKind.SERIES, false)
        advanceUntilIdle()
        assertEquals(false, viewModel.uiState.value.details?.isFavorite)
    }

    @Test
    fun onFavoriteClick_setsBusyState_thenMarksFavoriteUpdated() = runTest(dispatcher) {
        val favoriteResult = CompletableDeferred<FavoriteMutationResult>()
        val repository = FakeDetailsRepository(
            detailsResult = DetailsResult.Success(
                details = details(
                    kind = ReleaseKind.SERIES,
                    titleRu = "9-1-1",
                    seasonNumber = 9,
                    episodeNumber = 13,
                    releaseDateRu = "14 марта 2026",
                ).copy(
                    favoriteTargetId = 915,
                    isFavorite = false,
                ),
                isStale = false,
            ),
            favoriteResult = favoriteResult,
        )
        val viewModel = DetailsViewModel(
            repository = repository,
            favoritesRepository = repository,
            authRepository = DetailsTestAuthRepository(),
            savedStateHandle = SavedStateHandle(
                mapOf(
                    AppDestination.Details.DETAILS_URL_ARG to
                        "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/",
                ),
            ),
            ioDispatcher = dispatcher,
            clock = { 0L },
        )

        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onFavoriteClick()
        runCurrent()

        assertEquals(true, viewModel.uiState.value.isFavoriteMutationInFlight)
        assertEquals(
            com.kraat.lostfilmnewtv.R.string.details_saving,
            viewModel.uiState.value.favoriteActionLabelRes,
        )
        assertEquals(false, viewModel.uiState.value.isFavoriteActionEnabled)

        favoriteResult.complete(FavoriteMutationResult.Updated)
        advanceUntilIdle()

        assertEquals(true, viewModel.uiState.value.details?.isFavorite)
        assertEquals(
            com.kraat.lostfilmnewtv.R.string.details_remove_from_favorites,
            viewModel.uiState.value.favoriteActionLabelRes,
        )
        assertEquals(false, viewModel.uiState.value.isFavoriteMutationInFlight)
    }

    @Test
    fun onFavoriteClick_noOpStillSyncsUiToTargetFavoriteState() = runTest(dispatcher) {
        val repository = FakeDetailsRepository(
            detailsResult = DetailsResult.Success(
                details = details(
                    kind = ReleaseKind.MOVIE,
                    titleRu = "Необратимость",
                    seasonNumber = null,
                    episodeNumber = null,
                    releaseDateRu = "13 марта 2026",
                ).copy(
                    favoriteTargetId = 1080,
                    isFavorite = false,
                ),
                isStale = false,
            ),
            favoriteResult = CompletableDeferred(FavoriteMutationResult.NoOp),
        )
        val viewModel = DetailsViewModel(
            repository = repository,
            favoritesRepository = repository,
            authRepository = DetailsTestAuthRepository(),
            savedStateHandle = SavedStateHandle(
                mapOf(
                    AppDestination.Details.DETAILS_URL_ARG to
                        "https://www.lostfilm.today/movies/Irreversible",
                ),
            ),
            ioDispatcher = dispatcher,
            clock = { 0L },
        )

        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onFavoriteClick()
        advanceUntilIdle()

        assertEquals(true, viewModel.uiState.value.details?.isFavorite)
        assertEquals(
            com.kraat.lostfilmnewtv.R.string.details_remove_from_favorites,
            viewModel.uiState.value.favoriteActionLabelRes,
        )
        assertEquals(false, viewModel.uiState.value.isFavoriteMutationInFlight)
    }

    @Test
    fun onStart_loadsWatchedStateFromSiteAndEnablesToggle() = runTest(dispatcher) {
        val repository = FakeDetailsRepository(
            detailsResult = DetailsResult.Success(
                details = details(
                    kind = ReleaseKind.SERIES,
                    titleRu = "9-1-1",
                    seasonNumber = 9,
                    episodeNumber = 13,
                    releaseDateRu = "14 марта 2026",
                ).copy(playEpisodeId = "362009013"),
                isStale = false,
            ),
            watchedStateResult = true,
        )
        val viewModel = DetailsViewModel(
            repository = repository,
            favoritesRepository = repository,
            authRepository = DetailsTestAuthRepository(),
            savedStateHandle = SavedStateHandle(
                mapOf(
                    AppDestination.Details.DETAILS_URL_ARG to
                        "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/",
                ),
            ),
            ioDispatcher = dispatcher,
            clock = { 0L },
        )

        viewModel.onStart()
        advanceUntilIdle()

        assertEquals(true, viewModel.uiState.value.isWatched)
        assertEquals(
            com.kraat.lostfilmnewtv.R.string.details_watched_done,
            viewModel.uiState.value.watchedActionLabelRes,
        )
        assertEquals(true, viewModel.uiState.value.isWatchedActionEnabled)
    }

    @Test
    fun onWatchedClick_togglesStateAfterSuccessfulMutation() = runTest(dispatcher) {
        val repository = FakeDetailsRepository(
            detailsResult = DetailsResult.Success(
                details = details(
                    kind = ReleaseKind.SERIES,
                    titleRu = "9-1-1",
                    seasonNumber = 9,
                    episodeNumber = 13,
                    releaseDateRu = "14 марта 2026",
                ).copy(playEpisodeId = "362009013"),
                isStale = false,
            ),
            watchedStateResult = false,
        )
        val viewModel = DetailsViewModel(
            repository = repository,
            favoritesRepository = repository,
            authRepository = DetailsTestAuthRepository(),
            savedStateHandle = SavedStateHandle(
                mapOf(
                    AppDestination.Details.DETAILS_URL_ARG to
                        "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/",
                ),
            ),
            ioDispatcher = dispatcher,
            clock = { 0L },
        )

        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onWatchedClick()
        advanceUntilIdle()

        assertEquals(true, viewModel.uiState.value.isWatched)
        assertEquals(
            com.kraat.lostfilmnewtv.R.string.details_watched_done,
            viewModel.uiState.value.watchedActionLabelRes,
        )
        assertEquals(false, viewModel.uiState.value.isWatchedMutationInFlight)
    }

    @Test
    fun onFavoriteClick_failure_restoresPreviousStableStateAndMessage() = runTest(dispatcher) {
        val repository = FakeDetailsRepository(
            detailsResult = DetailsResult.Success(
                details = details(
                    kind = ReleaseKind.SERIES,
                    titleRu = "9-1-1",
                    seasonNumber = 9,
                    episodeNumber = 13,
                    releaseDateRu = "14 марта 2026",
                ).copy(
                    favoriteTargetId = 915,
                    isFavorite = true,
                ),
                isStale = false,
            ),
            favoriteResult = CompletableDeferred(FavoriteMutationResult.Error("boom")),
        )
        val viewModel = DetailsViewModel(
            repository = repository,
            favoritesRepository = repository,
            authRepository = DetailsTestAuthRepository(),
            savedStateHandle = SavedStateHandle(
                mapOf(
                    AppDestination.Details.DETAILS_URL_ARG to
                        "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/",
                ),
            ),
            ioDispatcher = dispatcher,
            clock = { 0L },
        )

        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onFavoriteClick()
        advanceUntilIdle()

        assertEquals(1L, viewModel.uiState.value.errorVersion)
        viewModel.onFavoriteClick()
        advanceUntilIdle()
        assertEquals(2L, viewModel.uiState.value.errorVersion)
        assertEquals(
            com.kraat.lostfilmnewtv.R.string.details_favorite_update_failed,
            viewModel.uiState.value.transientErrorRes,
        )
        assertEquals(true, viewModel.uiState.value.details?.isFavorite)
        assertEquals(
            com.kraat.lostfilmnewtv.R.string.details_remove_from_favorites,
            viewModel.uiState.value.favoriteActionLabelRes,
        )
        assertEquals(
            com.kraat.lostfilmnewtv.R.string.details_favorite_update_failed,
            viewModel.uiState.value.favoriteStatusMessageRes,
        )
    }

    @Test
    fun onFavoriteClick_requiresLogin_disablesActionWithLoginMessage() = runTest(dispatcher) {
        val repository = FakeDetailsRepository(
            detailsResult = DetailsResult.Success(
                details = details(
                    kind = ReleaseKind.SERIES,
                    titleRu = "9-1-1",
                    seasonNumber = 9,
                    episodeNumber = 13,
                    releaseDateRu = "14 марта 2026",
                ).copy(
                    favoriteTargetId = 915,
                    isFavorite = false,
                ),
                isStale = false,
            ),
            favoriteResult = CompletableDeferred(FavoriteMutationResult.RequiresLogin),
        )
        val viewModel = DetailsViewModel(
            repository = repository,
            favoritesRepository = repository,
            authRepository = DetailsTestAuthRepository(),
            savedStateHandle = SavedStateHandle(
                mapOf(
                    AppDestination.Details.DETAILS_URL_ARG to
                        "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/",
                ),
            ),
            ioDispatcher = dispatcher,
            clock = { 0L },
        )

        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onFavoriteClick()
        advanceUntilIdle()

        assertEquals(
            com.kraat.lostfilmnewtv.R.string.details_sign_in_required_short,
            viewModel.uiState.value.favoriteActionLabelRes,
        )
        assertEquals(false, viewModel.uiState.value.isFavoriteActionEnabled)
        assertEquals(false, viewModel.uiState.value.isFavoriteMutationInFlight)
    }

    @Test
    fun anonymousDetails_withoutFavoriteMetadata_stillExposeLoginFavoriteAction() =
        runTest(dispatcher) {
            val repository = FakeDetailsRepository(
                detailsResult = DetailsResult.Success(
                    details = details(
                        kind = ReleaseKind.SERIES,
                        titleRu = "9-1-1",
                        seasonNumber = 9,
                        episodeNumber = 13,
                        releaseDateRu = "14 марта 2026",
                    ),
                    isStale = false,
                ),
            )
            val viewModel = DetailsViewModel(
                repository = repository,
                favoritesRepository = repository,
                authRepository = DetailsTestAuthRepository(false),
                savedStateHandle = SavedStateHandle(
                    mapOf(
                        AppDestination.Details.DETAILS_URL_ARG to
                            "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/",
                    ),
                ),
                ioDispatcher = dispatcher,
                clock = { 0L },
            )

            viewModel.onStart()
            advanceUntilIdle()

            assertEquals(
                com.kraat.lostfilmnewtv.R.string.details_sign_in_required_short,
                viewModel.uiState.value.favoriteActionLabelRes,
            )
            assertEquals(false, viewModel.uiState.value.isFavoriteActionEnabled)
        }

    @Test
    fun onAuthenticationChanged_reloadsDetailsWhenFavoriteMetadataBecomesAvailable() =
        runTest(dispatcher) {
            val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
            val repository = ReloadingDetailsRepository(
                results = listOf(
                    DetailsResult.Success(
                        details = details(
                            kind = ReleaseKind.SERIES,
                            titleRu = "9-1-1",
                            seasonNumber = 9,
                            episodeNumber = 13,
                            releaseDateRu = "14 марта 2026",
                        ),
                        isStale = false,
                    ),
                    DetailsResult.Success(
                        details = details(
                            kind = ReleaseKind.SERIES,
                            titleRu = "9-1-1",
                            seasonNumber = 9,
                            episodeNumber = 13,
                            releaseDateRu = "14 марта 2026",
                        ).copy(
                            favoriteTargetId = 915,
                            isFavorite = false,
                        ),
                        isStale = false,
                    ),
                ),
            )
            val authRepository = DetailsTestAuthRepository(false)
            val viewModel = DetailsViewModel(
                repository = repository,
                favoritesRepository = repository,
                authRepository = authRepository,
                savedStateHandle = SavedStateHandle(
                    mapOf(
                        AppDestination.Details.DETAILS_URL_ARG to detailsUrl,
                    ),
                ),
                ioDispatcher = dispatcher,
                clock = { 0L },
            )

            viewModel.onStart()
            advanceUntilIdle()
            assertEquals(
                com.kraat.lostfilmnewtv.R.string.details_sign_in_required_short,
                viewModel.uiState.value.favoriteActionLabelRes,
            )

            authRepository.setAuthenticated(true)
            advanceUntilIdle()

            assertEquals(listOf(detailsUrl, detailsUrl), repository.loadedDetailsUrls)
            assertEquals(
                com.kraat.lostfilmnewtv.R.string.details_add_to_favorites,
                viewModel.uiState.value.favoriteActionLabelRes,
            )
            assertEquals(true, viewModel.uiState.value.isFavoriteActionEnabled)

            authRepository.logout()
            advanceUntilIdle()

            assertEquals(false, viewModel.uiState.value.isAuthenticated)
            assertEquals(false, viewModel.uiState.value.isFavoriteActionEnabled)
            assertEquals(false, viewModel.uiState.value.isWatchedActionEnabled)
        }

    @Test
    fun onPlaybackLaunched_thenReturnTooSoon_doesNotMarkWatched() = runTest(dispatcher) {
        val repository = FakeDetailsRepository(
            detailsResult = seriesDetailsResult().copy(watchedOnOpen = false),
            watchedStateResult = true,
        )
        var nowMs = 1_000L
        val viewModel = playbackViewModel(
            repository = repository,
            dispatcher = dispatcher,
            savedStateHandle = playbackSavedStateHandle(),
            clock = { nowMs },
        )
        viewModel.onStart()
        advanceUntilIdle()
        assertEquals(false, viewModel.uiState.value.isWatched)

        viewModel.onPlaybackLaunched(
            "https://www.lostfilm.today/series/example",
            "362009013",
        )
        nowMs += 599_999L
        viewModel.onReturnedFromPlayback()
        advanceUntilIdle()

        assertEquals(emptyList<Pair<String, String>>(), repository.markedEpisodes)
        // Тихий refresh подтянул актуальную отметку с сервера (изменилась на другом устройстве).
        assertEquals(true, viewModel.uiState.value.isWatched)
        // Фокус всё равно уходит на watched-кнопку — отметить вручную одним нажатием.
        assertEquals(1, viewModel.uiState.value.watchedFocusRequestVersion)
    }

    @Test
    fun onPlaybackLaunched_thenReturnAfterMinSession_marksWatchedOnce() = runTest(dispatcher) {
        val repository = FakeDetailsRepository(detailsResult = seriesDetailsResult())
        var nowMs = 1_000L
        val viewModel = playbackViewModel(
            repository = repository,
            dispatcher = dispatcher,
            savedStateHandle = playbackSavedStateHandle(),
            clock = { nowMs },
        )
        viewModel.onStart()
        advanceUntilIdle()

        viewModel.onPlaybackLaunched(
            "https://www.lostfilm.today/series/example",
            "362009013",
        )
        nowMs += 600_000L
        viewModel.onReturnedFromPlayback()
        advanceUntilIdle()

        assertEquals(
            listOf("https://www.lostfilm.today/series/example" to "362009013"),
            repository.markedEpisodes,
        )
        assertEquals(true, viewModel.uiState.value.isWatched)

        // Повторный вызов без нового запуска ничего не делает.
        viewModel.onReturnedFromPlayback()
        advanceUntilIdle()
        assertEquals(1, repository.markedEpisodes.size)
    }

    @Test
    fun cancelledMatrixSetupDoesNotMarkEpisodeAfterLongWait() = runTest(dispatcher) {
        val repository = FakeDetailsRepository(detailsResult = seriesDetailsResult())
        var nowMs = 0L
        val viewModel = playbackViewModel(
            repository = repository,
            dispatcher = dispatcher,
            savedStateHandle = playbackSavedStateHandle(),
            clock = { nowMs },
        )
        viewModel.onPlaybackLaunched("https://www.lostfilm.today/series/example", "362009013")
        nowMs += 600_000L
        viewModel.clearPendingPlayback()
        viewModel.onReturnedFromPlayback()
        advanceUntilIdle()
        assertEquals(emptyList<Pair<String, String>>(), repository.markedEpisodes)
    }

    @Test
    fun onReturnedFromPlayback_withoutLaunch_doesNotMarkWatched() = runTest(dispatcher) {
        val repository = FakeDetailsRepository(detailsResult = seriesDetailsResult())
        val viewModel = playbackViewModel(
            repository = repository,
            dispatcher = dispatcher,
            savedStateHandle = playbackSavedStateHandle(),
            clock = { 0L },
        )
        viewModel.onStart()
        advanceUntilIdle()

        viewModel.onReturnedFromPlayback()
        advanceUntilIdle()

        assertEquals(emptyList<Pair<String, String>>(), repository.markedEpisodes)
        assertEquals(0, viewModel.uiState.value.watchedFocusRequestVersion)
    }

    @Test
    fun pendingPlaybackReturn_survivesViewModelRecreation_viaSavedStateHandle() =
        runTest(dispatcher) {
            val repository = FakeDetailsRepository(detailsResult = seriesDetailsResult())
            val handle = playbackSavedStateHandle()
            var nowMs = 1_000L
            val clock: () -> Long = { nowMs }

            val first = playbackViewModel(repository, dispatcher, handle, clock)
            first.onStart()
            advanceUntilIdle()
            first.onPlaybackLaunched(
                "https://www.lostfilm.today/series/example",
                "362009013",
            )

            // Процесс умер в плеере: новая VM с тем же SavedStateHandle.
            val restored = playbackViewModel(repository, dispatcher, handle, clock)
            restored.onStart()
            advanceUntilIdle()
            nowMs += MIN_PLAYBACK_SESSION_MS
            restored.onReturnedFromPlayback()
            advanceUntilIdle()

            assertEquals(
                listOf("https://www.lostfilm.today/series/example" to "362009013"),
                repository.markedEpisodes,
            )
            assertEquals(true, restored.uiState.value.isWatched)
        }

    @Test
    fun restoredPendingPlaybackReturn_lessThanMin_doesNotMarkWatched() = runTest(dispatcher) {
        val repository = FakeDetailsRepository(detailsResult = seriesDetailsResult())
        val handle = playbackSavedStateHandle()
        var nowMs = 1_000L
        val clock: () -> Long = { nowMs }

        val first = playbackViewModel(repository, dispatcher, handle, clock)
        first.onStart()
        advanceUntilIdle()
        first.onPlaybackLaunched(
            "https://www.lostfilm.today/series/example",
            "362009013",
        )

        val restored = playbackViewModel(repository, dispatcher, handle, clock)
        restored.onStart()
        advanceUntilIdle()
        nowMs += 5_000L
        restored.onReturnedFromPlayback()
        advanceUntilIdle()

        assertEquals(emptyList<Pair<String, String>>(), repository.markedEpisodes)
        assertEquals(false, restored.uiState.value.isWatched)
        assertEquals(1, restored.uiState.value.watchedFocusRequestVersion)
    }

    @Test
    fun staleAutomaticMarkFailure_doesNotOverwriteNewerSuccessfulMark() = runTest(dispatcher) {
        val firstMark = CompletableDeferred<Boolean?>()
        val repository = FakeDetailsRepository(
            detailsResult = seriesDetailsResult(),
            markedResults = mutableListOf(true),
            markedGates = mutableListOf(firstMark),
        )
        var nowMs = 1_000L
        val viewModel = playbackViewModel(
            repository = repository,
            dispatcher = dispatcher,
            savedStateHandle = playbackSavedStateHandle(),
            clock = { nowMs },
        )
        viewModel.onStart()
        advanceUntilIdle()

        viewModel.onPlaybackLaunched(
            "https://www.lostfilm.today/series/example",
            "362009013",
        )
        nowMs += MIN_PLAYBACK_SESSION_MS
        viewModel.onReturnedFromPlayback()
        runCurrent()

        viewModel.onPlaybackLaunched(
            "https://www.lostfilm.today/series/example",
            "362009013",
        )
        nowMs += MIN_PLAYBACK_SESSION_MS
        viewModel.onReturnedFromPlayback()
        advanceUntilIdle()
        assertEquals(true, viewModel.uiState.value.isWatched)
        assertEquals(
            com.kraat.lostfilmnewtv.R.string.details_marked_watched,
            viewModel.uiState.value.watchedStatusMessageRes,
        )

        firstMark.complete(null)
        advanceUntilIdle()

        assertEquals(true, viewModel.uiState.value.isWatched)
        assertEquals(
            com.kraat.lostfilmnewtv.R.string.details_marked_watched,
            viewModel.uiState.value.watchedStatusMessageRes,
        )
        assertFalse(viewModel.uiState.value.hasFailedWatchedMark)
    }

    @Test
    fun markEpisodeWatched_failure_showsFailedMessageAndKeepsUnwatched() = runTest(dispatcher) {
        val repository = FakeDetailsRepository(
            detailsResult = seriesDetailsResult(),
            markedResults = mutableListOf(null),
        )
        val viewModel = playbackViewModel(
            repository = repository,
            dispatcher = dispatcher,
            savedStateHandle = playbackSavedStateHandle(),
            clock = { 0L },
        )
        viewModel.onStart()
        advanceUntilIdle()

        val marked = viewModel.markEpisodeWatched(
            "https://www.lostfilm.today/series/example",
            "362009013",
        )
        advanceUntilIdle()

        assertEquals(false, marked)
        assertEquals(false, viewModel.uiState.value.isWatched)
        assertEquals(
            com.kraat.lostfilmnewtv.R.string.details_watched_mark_failed,
            viewModel.uiState.value.watchedStatusMessageRes,
        )
    }
}

private fun playbackViewModel(
    repository: FakeDetailsRepository,
    dispatcher: kotlinx.coroutines.test.TestDispatcher,
    savedStateHandle: SavedStateHandle,
    clock: () -> Long,
): DetailsViewModel = DetailsViewModel(
    repository = repository,
    favoritesRepository = repository,
    authRepository = DetailsTestAuthRepository(),
    savedStateHandle = savedStateHandle,
    ioDispatcher = dispatcher,
    clock = clock,
)

private fun seriesDetailsResult(): DetailsResult.Success = DetailsResult.Success(
    details = ReleaseDetails(
        detailsUrl = "https://www.lostfilm.today/series/example",
        kind = ReleaseKind.SERIES,
        titleRu = "Example",
        seasonNumber = 1,
        episodeNumber = 2,
        releaseDateRu = "14 марта 2026",
        posterUrl = "https://www.lostfilm.today/poster.jpg",
        fetchedAt = 0L,
        playEpisodeId = "362009013",
    ),
    isStale = false,
)

private fun playbackSavedStateHandle(): SavedStateHandle = SavedStateHandle(
    mapOf(
        AppDestination.Details.DETAILS_URL_ARG to "https://www.lostfilm.today/series/example",
    ),
)

private abstract class DetailsRepositoryFake : RepositoryFake() {
    override suspend fun loadSeriesOverview(detailsUrl: String): SeriesOverviewResult =
        SeriesOverviewResult.Error("Unavailable")
}

private open class PreviewThenExtrasRepository(
    private val previewResult: DetailsResult,
    private val extrasResult: CompletableDeferred<DetailsResult>,
) : DetailsRepositoryFake() {
    override fun observeFavoriteReleases(
        pageNumber: Int,
        filter: ReleaseWatchFilter,
        latestOnly: Boolean,
    ): Flow<FavoriteReleasesResult> = flow { emit(FavoriteReleasesResult.Unavailable()) }
    override suspend fun invalidateCache() {}
    override suspend fun loadPage(pageNumber: Int): PageState {
        error("Page loading is not used in details tests")
    }

    override suspend fun loadDetails(detailsUrl: String): DetailsResult = previewResult

    override suspend fun loadDetailsPreview(detailsUrl: String): DetailsResult = previewResult

    override suspend fun refreshDetailsMetadata(details: ReleaseDetails): ReleaseDetails =
        (extrasResult.await() as DetailsResult.Success).details

    override suspend fun loadSeriesGuide(
        detailsUrl: String,
    ): com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult =
        com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult.Error("not needed")

    override suspend fun loadWatchedState(detailsUrl: String): Boolean? = false

    override suspend fun setEpisodeWatched(
        detailsUrl: String,
        playEpisodeId: String,
        targetWatched: Boolean,
    ): Boolean? = targetWatched

    override suspend fun setFavorite(
        detailsUrl: String,
        targetFavorite: Boolean,
    ): FavoriteMutationResult = FavoriteMutationResult.RequiresLogin
}

private class FakeDetailsRepository(
    private val detailsResult: DetailsResult,
    private val watchedStateResult: Boolean? = false,
    private val markedResults: MutableList<Boolean?> = mutableListOf(),
    private val favoriteResult: CompletableDeferred<FavoriteMutationResult> =
        CompletableDeferred(FavoriteMutationResult.RequiresLogin),
    private val markedGates: MutableList<CompletableDeferred<Boolean?>> = mutableListOf(),
) : DetailsRepositoryFake() {
    override val favoriteChanges = MutableStateFlow(FavoriteChanges(sessionRevision))
    val markedEpisodes = mutableListOf<Pair<String, String>>()
    override fun observeFavoriteReleases(
        pageNumber: Int,
        filter: ReleaseWatchFilter,
        latestOnly: Boolean,
    ): Flow<FavoriteReleasesResult> = flow { emit(FavoriteReleasesResult.Unavailable()) }
    override suspend fun invalidateCache() {}
    override suspend fun loadPage(pageNumber: Int): PageState {
        error("Page loading is not used in details tests")
    }

    override suspend fun loadDetails(detailsUrl: String): DetailsResult = detailsResult

    override suspend fun loadSeriesGuide(
        detailsUrl: String,
    ): com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult =
        com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult.Error("not needed")

    override suspend fun loadWatchedState(detailsUrl: String): Boolean? = watchedStateResult

    override suspend fun setEpisodeWatched(
        detailsUrl: String,
        playEpisodeId: String,
        targetWatched: Boolean,
    ): Boolean? {
        markedEpisodes += detailsUrl to playEpisodeId
        val gate = markedGates.removeFirstOrNull()
        if (gate != null) return gate.await()
        return if (markedResults.isEmpty()) targetWatched else markedResults.removeAt(0)
    }

    override suspend fun setFavorite(
        detailsUrl: String,
        targetFavorite: Boolean,
    ): FavoriteMutationResult = favoriteResult.await()
}

private class SequencedDetailsRepository(
    private val results: List<CompletableDeferred<DetailsResult>>,
) : DetailsRepositoryFake() {
    override fun observeFavoriteReleases(
        pageNumber: Int,
        filter: ReleaseWatchFilter,
        latestOnly: Boolean,
    ): Flow<FavoriteReleasesResult> = flow { emit(FavoriteReleasesResult.Unavailable()) }
    override suspend fun invalidateCache() {}
    private var index = 0
    override suspend fun loadPage(pageNumber: Int): PageState {
        error("Page loading is not used in details tests")
    }

    override suspend fun loadDetails(detailsUrl: String): DetailsResult = results[index++].await()

    override suspend fun loadSeriesGuide(
        detailsUrl: String,
    ): com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult =
        com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult.Error("not needed")

    override suspend fun loadWatchedState(detailsUrl: String): Boolean? = false

    override suspend fun setEpisodeWatched(
        detailsUrl: String,
        playEpisodeId: String,
        targetWatched: Boolean,
    ): Boolean? = targetWatched

    override suspend fun setFavorite(
        detailsUrl: String,
        targetFavorite: Boolean,
    ): FavoriteMutationResult = FavoriteMutationResult.RequiresLogin
}

private class ReloadingDetailsRepository(private val results: List<DetailsResult>) :
    DetailsRepositoryFake() {
    override fun observeFavoriteReleases(
        pageNumber: Int,
        filter: ReleaseWatchFilter,
        latestOnly: Boolean,
    ): Flow<FavoriteReleasesResult> = flow { emit(FavoriteReleasesResult.Unavailable()) }
    override suspend fun invalidateCache() {}
    val loadedDetailsUrls = mutableListOf<String>()
    private var index = 0

    override suspend fun loadPage(pageNumber: Int): PageState {
        error("Page loading is not used in details tests")
    }

    override suspend fun loadDetails(detailsUrl: String): DetailsResult {
        loadedDetailsUrls += detailsUrl
        return results[index++]
    }

    override suspend fun loadSeriesGuide(
        detailsUrl: String,
    ): com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult =
        com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult.Error("not needed")

    override suspend fun loadWatchedState(detailsUrl: String): Boolean? = false

    override suspend fun setEpisodeWatched(
        detailsUrl: String,
        playEpisodeId: String,
        targetWatched: Boolean,
    ): Boolean? = targetWatched

    override suspend fun setFavorite(
        detailsUrl: String,
        targetFavorite: Boolean,
    ): FavoriteMutationResult = FavoriteMutationResult.RequiresLogin
}

private fun details(
    kind: ReleaseKind,
    titleRu: String,
    seasonNumber: Int?,
    episodeNumber: Int?,
    releaseDateRu: String,
): ReleaseDetails = ReleaseDetails(
    detailsUrl = "https://www.lostfilm.today/example",
    kind = kind,
    titleRu = titleRu,
    seasonNumber = seasonNumber,
    episodeNumber = episodeNumber,
    releaseDateRu = releaseDateRu,
    posterUrl = "https://www.lostfilm.today/poster.jpg",
    fetchedAt = 0L,
)

internal class DetailsTestAuthRepository(isAuthenticated: Boolean = true) : AuthRepositoryContract {
    private val state = MutableStateFlow(AuthState(isAuthenticated = isAuthenticated))

    fun setAuthenticated(isAuthenticated: Boolean) {
        state.value = AuthState(isAuthenticated = isAuthenticated)
    }

    override suspend fun getAuthState() = state.value
    override fun observeAuthState() = state
    override suspend fun logout() = setAuthenticated(false)
}
