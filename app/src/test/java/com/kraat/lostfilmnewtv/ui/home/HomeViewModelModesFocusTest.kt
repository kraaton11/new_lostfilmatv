package com.kraat.lostfilmnewtv.ui.home

import androidx.lifecycle.SavedStateHandle
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class HomeViewModelRailSwitchTest {
    private val dispatcher = StandardTestDispatcher()

    @Test
    fun railSwitch_preloadCannotStartPendingModeEarly() = runTest(dispatcher) {
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
        )
        val vm = createHomeViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher)
        vm.onStart()
        testScheduler.advanceTimeBy(4_900)
        vm.onRailModeSelected(HomeFeedMode.Movies)
        testScheduler.advanceTimeBy(150)
        assertTrue(repository.movieRequests.isEmpty())
        vm.onRailModeSelected(HomeFeedMode.Series)
        testScheduler.advanceTimeBy(300)
        assertTrue(repository.seriesRequests.isEmpty())
        testScheduler.runCurrent()
        assertEquals(1, repository.seriesRequests.size)
        advanceUntilIdle()
        assertEquals(listOf(1), repository.movieRequests)
        assertEquals(1, repository.seriesRequests.size)
    }

    @Test
    fun railSwitch_returnToOriginSkipsPreferenceWrite() = runTest(dispatcher) {
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
        )
        val vm = createHomeViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher)
        vm.onStart()
        val preferences = checkNotNull(lastHomePreferencesStore)
        // Контрольное значение отличает отсутствие записи от повторной записи AllNew.
        preferences.writeHomeSelectedFeedMode(HomeFeedMode.Series)
        vm.onRailModeSelected(HomeFeedMode.Movies)
        testScheduler.advanceTimeBy(150)
        vm.onRailModeSelected(HomeFeedMode.AllNew)
        testScheduler.advanceTimeBy(301)
        assertEquals(HomeFeedMode.Series, preferences.readHomeSelectedFeedMode())
        vm.onRailModeSelected(HomeFeedMode.Movies)
        advanceUntilIdle()
        assertEquals(HomeFeedMode.Movies, preferences.readHomeSelectedFeedMode())
    }

    @Test
    fun railSwitch_defersFilterAndPagingUntilFinalMode() = runTest(dispatcher) {
        val page = PageState.Content(1, listOf(homeSummary("/movie")), true, false)
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to page),
            movieResults = mutableMapOf(
                1 to page,
                2 to PageState.Content(2, emptyList(), false, false),
            ),
        )
        val vm = createHomeViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher)
        vm.onStart()
        vm.onRailModeSelected(HomeFeedMode.Movies)
        vm.onCatalogSortSelected(CatalogSort.Rating)
        testScheduler.advanceTimeBy(299)
        assertTrue(repository.movieRequests.isEmpty())
        vm.onRailModeSelected(HomeFeedMode.Series)
        testScheduler.advanceTimeBy(250)
        vm.onRailModeSelected(HomeFeedMode.AllNew)
        testScheduler.advanceTimeBy(301)
        assertTrue(repository.seriesRequests.isEmpty())
        assertTrue(repository.movieRequests.isEmpty())
        vm.onModeSelected(HomeFeedMode.Movies)
        testScheduler.runCurrent()
        assertEquals(listOf(CatalogSort.Rating), repository.movieSorts)
        vm.onRailModeSelected(HomeFeedMode.AllNew)
        vm.onRailModeSelected(HomeFeedMode.Movies)
        vm.onEndReached()
        testScheduler.advanceTimeBy(300)
        assertEquals(listOf(1), repository.movieRequests)
        testScheduler.runCurrent()
        assertEquals(listOf(1, 2), repository.movieRequests)
    }

    @Test
    fun railSwitch_lateMovieResponseKeepsSeriesAndFocus() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        fun page(url: String) = PageState.Content(1, listOf(homeSummary(url)), false, false)
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to page("/new")),
            movieResults = mutableMapOf(1 to page("/movie")),
            seriesResults = mutableMapOf(1 to page("/series")),
        )
        repository.beforeMovieResult = { gate.await() }
        val vm = createHomeViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher)
        vm.onStart()
        vm.onRailModeSelected(HomeFeedMode.Movies)
        testScheduler.advanceTimeBy(350)
        vm.onRailModeSelected(HomeFeedMode.Series)
        testScheduler.advanceTimeBy(301)
        vm.onCardFocused("/series", 0)
        gate.complete(Unit)
        testScheduler.runCurrent()
        assertEquals(HomeFeedMode.Series, vm.uiState.value.selectedMode)
        assertEquals(
            "/series",
            vm.uiState.value.modeData(HomeFeedMode.Series).items.single().detailsUrl,
        )
        assertEquals("/series", vm.focusState.value.selectedItemKey)
        vm.onModeSelected(HomeFeedMode.Movies)
        testScheduler.runCurrent()
        assertEquals(listOf(1), repository.movieRequests)
        assertEquals("/movie", vm.uiState.value.movieItems.single().detailsUrl)
    }

    @Test
    fun railSwitch_cancelOrMenuLeavesSkippedModePending() = runTest(dispatcher) {
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
        )
        val vm = createHomeViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher)
        vm.onStart()
        vm.onRailModeSelected(HomeFeedMode.Movies)
        vm.cancelRailSelection()
        vm.onContinuingChanged(true)
        testScheduler.advanceTimeBy(400)
        assertEquals(HomeFeedMode.AllNew, vm.uiState.value.selectedMode)
        vm.onRailModeSelected(HomeFeedMode.Movies)
        vm.onContinuingChanged(false)
        testScheduler.advanceTimeBy(150)
        vm.onModeSelected(HomeFeedMode.Series)
        testScheduler.runCurrent()
        assertEquals(1, repository.seriesRequests.size)
        testScheduler.advanceTimeBy(400)
        assertTrue(repository.movieRequests.isEmpty())
        assertEquals(HomeFeedMode.Series, vm.uiState.value.selectedMode)
        vm.onModeSelected(HomeFeedMode.Movies)
        testScheduler.runCurrent()
        assertEquals(listOf(1), repository.movieRequests)
    }

    @Test
    fun pendingNewFeed_waitsForOpeningAfterFilterChange() = runTest(dispatcher) {
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
        )
        val vm = createHomeViewModel(
            repository,
            SavedStateHandle(),
            initialSelectedMode = HomeFeedMode.Movies,
            ioDispatcher = dispatcher,
        )
        vm.onStart()
        vm.onReleaseFilterSelected(HomeFeedMode.AllNew, ReleaseWatchFilter.Watched)
        advanceUntilIdle()
        assertEquals(HomeFeedMode.Movies, vm.uiState.value.selectedMode)
        assertTrue(repository.observePageCalls.isEmpty())
        vm.onModeSelected(HomeFeedMode.AllNew)
        advanceUntilIdle()
        vm.onReleaseFilterSelected(ReleaseWatchFilter.Watched)
        advanceUntilIdle()
        assertEquals(listOf(1), repository.observePageCalls)
    }

    @Test
    fun continueWatching_defersUnderlyingMoviesAndNewFeed() = runTest(dispatcher) {
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
        )
        val vm = createHomeViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher)
        vm.onStart()
        advanceUntilIdle()
        vm.onContinuingChanged(true)
        vm.onReleaseFilterSelected(HomeFeedMode.AllNew, ReleaseWatchFilter.Watched)
        vm.onCatalogSortSelected(HomeFeedMode.Movies, CatalogSort.Rating)
        advanceUntilIdle()
        assertEquals(null, vm.uiState.value.activeMode)
        assertEquals(ReleaseWatchFilter.Watched, vm.uiState.value.newReleaseFilter)
        assertEquals(listOf(1), repository.observePageCalls)
        assertEquals(listOf(CatalogSort.Added), repository.movieSorts)

        vm.onModeSelected(HomeFeedMode.Movies)
        vm.onContinuingChanged(false)
        advanceUntilIdle()
        assertEquals(listOf(CatalogSort.Added, CatalogSort.Rating), repository.movieSorts)
    }

    @Test
    fun backgroundFavorites_preserveBothSelectionsWithoutRequests() = runTest(dispatcher) {
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
        )
        val vm = createHomeViewModel(
            repository,
            SavedStateHandle(),
            initialFavoritesRailVisible = true,
            ioDispatcher = dispatcher,
        )
        val mode = HomeFeedMode.Favorites
        vm.onStart()
        vm.onReleaseFilterSelected(mode, ReleaseWatchFilter.Unwatched)
        vm.onLatestFavoriteEpisodesSelected(true)
        vm.onFavoriteSeriesSelected(true)
        vm.onCatalogSortSelected(mode, CatalogSort.Rating)
        advanceUntilIdle()
        assertEquals(HomeFeedMode.AllNew, vm.uiState.value.selectedMode)
        assertTrue(repository.favoriteReleaseFilters.isEmpty())
        assertTrue(SeriesStatus.Favorites !in repository.seriesStatuses)

        vm.onModeSelected(mode)
        advanceUntilIdle()
        vm.onFavoriteSeriesSelected(true)
        vm.onCatalogSortSelected(mode, CatalogSort.Rating)
        advanceUntilIdle()
        assertEquals(1, repository.seriesStatuses.count { it == SeriesStatus.Favorites })
        assertEquals(1 to CatalogSort.Rating, repository.seriesRequests.last())
        vm.onFavoriteSeriesSelected(false)
        vm.onLatestFavoriteEpisodesSelected(true)
        vm.onReleaseFilterSelected(mode, ReleaseWatchFilter.Unwatched)
        advanceUntilIdle()
        assertEquals(
            listOf(ReleaseWatchFilter.Unwatched to true),
            repository.favoriteReleaseFilters,
        )
    }

    @Test
    fun lateMovieResponse_cannotReplaceNewSelection() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
        )
        repository.movieResults[1] =
            PageState.Content(1, listOf(homeSummary("/movie")), false, false)
        repository.beforeMovieResult = { sort ->
            if (sort == CatalogSort.Added) withContext(NonCancellable) { gate.await() }
        }
        val vm = createHomeViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher)
        vm.onStart()
        advanceUntilIdle()
        vm.onCatalogSortSelected(HomeFeedMode.Movies, CatalogSort.Rating)
        vm.onModeSelected(HomeFeedMode.Movies)
        advanceUntilIdle()
        val current = vm.uiState.value.movieItems
        assertTrue(current.isNotEmpty())
        repository.movieResults[1] = PageState.Content(1, emptyList(), false, false)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(current, vm.uiState.value.movieItems)
        assertEquals(listOf(CatalogSort.Added, CatalogSort.Rating), repository.movieSorts)
    }

    @Test
    fun backgroundSeriesChanges_applyOnlyFinalValidPairOnOpening() = runTest(dispatcher) {
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
        )
        val vm = createHomeViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher)
        val mode = HomeFeedMode.Series
        vm.onStart()
        vm.onSeriesStatusSelected(SeriesStatus.Completed)
        vm.onCatalogSortSelected(mode, CatalogSort.Alphabetical)
        assertEquals(CatalogSort.CompletionDate, vm.uiState.value.modeData(mode).catalogSort)
        vm.onSeriesStatusSelected(SeriesStatus.All)
        vm.onCatalogSortSelected(mode, CatalogSort.CompletionDate)
        assertEquals(CatalogSort.Newest, vm.uiState.value.modeData(mode).catalogSort)
        vm.onSeriesStatusSelected(SeriesStatus.Completed)
        vm.onCatalogSortSelected(mode, CatalogSort.Rating)
        advanceUntilIdle()
        assertTrue(repository.seriesRequests.isEmpty())
        assertEquals(HomeFeedMode.AllNew, vm.uiState.value.selectedMode)
        vm.onModeSelected(mode)
        advanceUntilIdle()
        vm.onSeriesStatusSelected(SeriesStatus.Completed)
        vm.onCatalogSortSelected(mode, CatalogSort.Rating)
        advanceUntilIdle()
        assertEquals(listOf(1 to CatalogSort.Rating), repository.seriesRequests)
        assertEquals(listOf(SeriesStatus.Completed), repository.seriesStatuses)
    }

    @Test
    fun backgroundSeriesStatus_waitsForOpeningEvenAfterPreloadDelay() = runTest(dispatcher) {
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
        )
        val vm = createHomeViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher)
        vm.onStart()
        vm.onSeriesStatusSelected(SeriesStatus.Completed)
        advanceUntilIdle()

        assertEquals(HomeFeedMode.AllNew, vm.uiState.value.selectedMode)
        assertEquals(
            SeriesStatus.Completed,
            vm.uiState.value.modeData(HomeFeedMode.Series).seriesStatus,
        )
        assertTrue(repository.seriesRequests.isEmpty())

        vm.onModeSelected(HomeFeedMode.Series)
        advanceUntilIdle()
        vm.onSeriesStatusSelected(SeriesStatus.Completed)
        vm.onCatalogSortSelected(CatalogSort.CompletionDate)
        advanceUntilIdle()
        assertEquals(listOf(1 to CatalogSort.CompletionDate), repository.seriesRequests)
        assertEquals(listOf(SeriesStatus.Completed), repository.seriesStatuses)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class HomeViewModelModesFocusTest {
    private val dispatcher = StandardTestDispatcher()

    @Test
    fun initialState_hidesFavoritesInAvailableModes_whenFavoritesRailIsHidden() =
        runTest(dispatcher) {
            val viewModel = createHomeViewModel(
                repository = FakeHomeLostFilmRepository(pageResults = emptyMap()),
                savedStateHandle = SavedStateHandle(),
                initialFavoritesRailVisible = false,
                ioDispatcher = dispatcher,
            )

            assertEquals(
                listOf(
                    HomeFeedMode.AllNew,
                    HomeFeedMode.Movies,
                    HomeFeedMode.Series,
                ),
                viewModel.uiState.value.availableModes,
            )
        }

    @Test
    fun onStart_doesNotLoadFavoritesMode_whenFavoritesRailIsHidden() = runTest(dispatcher) {
        val favoriteItem = homeSummary(
            detailsUrl = "https://www.lostfilm.today/series/favorite/season_4/episode_7/",
            titleRu = "Любимый сериал",
        )
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(
                        homeSummary(
                            detailsUrl =
                            "https://www.lostfilm.today/series/main/season_1/episode_1/",
                        ),
                    ),
                    hasNextPage = false,
                    isStale = false,
                ),
            ),
            favoriteReleaseResults = mutableListOf(
                FavoriteReleasesResult.Success(listOf(favoriteItem)),
            ),
        )
        val viewModel = createHomeViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            initialFavoritesRailVisible = false,
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()

        assertEquals(0, repository.favoriteReleaseCalls)
        assertEquals(emptyList<ReleaseSummary>(), viewModel.uiState.value.favoriteItems)
        assertEquals(HomeModeContentState.Empty, viewModel.uiState.value.favoritesModeState)
        assertEquals(listOf(HOME_RAIL_ALL_NEW), viewModel.uiState.value.rails.map { it.id })
    }

    @Test
    fun onCatalogSortSelected_inSeriesMode_reloadsAndKeepsMovieSortSeparate() =
        runTest(dispatcher) {
            val firstSeries = homeSummary(detailsUrl = "https://www.lostfilm.today/series/First")
            val rankedSeries = homeSummary(detailsUrl = "https://www.lostfilm.today/series/Ranked")
            val secondSeries = homeSummary(detailsUrl = "https://www.lostfilm.today/series/Second")
            val repository = FakeHomeLostFilmRepository(
                pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
                seriesResults = mutableMapOf(
                    1 to PageState.Content(1, listOf(firstSeries), true, false),
                    2 to PageState.Content(2, listOf(secondSeries), false, false),
                ),
            )
            val viewModel = createHomeViewModel(
                repository = repository,
                savedStateHandle = SavedStateHandle(),
                initialSelectedMode = HomeFeedMode.Series,
                ioDispatcher = dispatcher,
            )
            viewModel.onStart()
            advanceUntilIdle()
            repository.seriesResults[1] = PageState.Content(1, listOf(rankedSeries), true, false)

            viewModel.onCatalogSortSelected(CatalogSort.Rating)
            advanceUntilIdle()
            viewModel.onEndReached()
            advanceUntilIdle()

            assertEquals(
                listOf(1 to CatalogSort.Added, 1 to CatalogSort.Rating, 2 to CatalogSort.Rating),
                repository.seriesRequests,
            )
            val state = viewModel.uiState.value
            assertEquals(CatalogSort.Added, state.modeData(HomeFeedMode.Movies).catalogSort)
            assertEquals(CatalogSort.Rating, state.modeData(HomeFeedMode.Series).catalogSort)
            assertEquals(listOf(rankedSeries, secondSeries), state.seriesItems)
        }

    @Test
    fun onFavoritesRailVisibilityChanged_afterStart_loadsFeed_andCanHideRailAgain() =
        runTest(dispatcher) {
            val favoriteItem = homeSummary(
                detailsUrl = "https://www.lostfilm.today/series/favorite/season_4/episode_7/",
                titleRu = "Любимый сериал",
            )
            val repository = FakeHomeLostFilmRepository(
                pageResults = mapOf(
                    1 to PageState.Content(
                        pageNumber = 1,
                        items = listOf(
                            homeSummary(
                                detailsUrl =
                                "https://www.lostfilm.today/series/main/season_1/episode_1/",
                            ),
                        ),
                        hasNextPage = false,
                        isStale = false,
                    ),
                ),
                favoriteReleaseResults = mutableListOf(
                    FavoriteReleasesResult.Success(listOf(favoriteItem)),
                ),
            )
            val viewModel = createHomeViewModel(
                repository = repository,
                savedStateHandle = SavedStateHandle(),
                initialFavoritesRailVisible = false,
                ioDispatcher = dispatcher,
            )

            viewModel.onStart()
            advanceUntilIdle()
            viewModel.onFavoritesRailVisibilityChanged(true)
            advanceUntilIdle()

            assertEquals(1, repository.favoriteReleaseCalls)
            assertEquals(
                listOf(HOME_RAIL_ALL_NEW, HOME_RAIL_FAVORITES),
                viewModel.uiState.value.rails.map {
                    it.id
                },
            )

            viewModel.onFavoritesRailVisibilityChanged(false)

            assertEquals(listOf(HOME_RAIL_ALL_NEW), viewModel.uiState.value.rails.map { it.id })
        }

    @Test
    fun onStart_withPersistedFavoritesMode_keepsFavoritesSelected_andLoadsFavoritesEagerly() =
        runTest(dispatcher) {
            val favoriteItem = homeSummary(
                detailsUrl = "https://www.lostfilm.today/series/favorite/season_4/episode_7/",
                titleRu = "Любимый сериал",
            )
            val repository = FakeHomeLostFilmRepository(
                pageResults = mapOf(
                    1 to PageState.Content(
                        pageNumber = 1,
                        items = listOf(
                            homeSummary(
                                detailsUrl =
                                "https://www.lostfilm.today/series/main/season_1/episode_1/",
                            ),
                        ),
                        hasNextPage = false,
                        isStale = false,
                    ),
                ),
                favoriteReleaseResults = mutableListOf(
                    FavoriteReleasesResult.Success(listOf(favoriteItem)),
                ),
            )
            val viewModel = createHomeViewModel(
                repository = repository,
                savedStateHandle = SavedStateHandle(),
                initialSelectedMode = HomeFeedMode.Favorites,
                initialFavoritesRailVisible = true,
                ioDispatcher = dispatcher,
            )

            viewModel.onStart()
            advanceUntilIdle()

            assertEquals(1, repository.favoriteReleaseCalls)
            assertEquals(HomeFeedMode.Favorites, viewModel.uiState.value.selectedMode)
            assertTrue(viewModel.uiState.value.favoritesModeState is HomeModeContentState.Content)
        }

    @Test
    fun onStart_withPersistedFavoritesMode_andMissingSession_staysInLoginRequiredState() =
        runTest(dispatcher) {
            val repository = FakeHomeLostFilmRepository(
                pageResults = mapOf(
                    1 to PageState.Content(
                        pageNumber = 1,
                        items = listOf(
                            homeSummary(
                                detailsUrl =
                                "https://www.lostfilm.today/series/main/season_1/episode_1/",
                            ),
                        ),
                        hasNextPage = false,
                        isStale = false,
                    ),
                ),
                favoriteReleaseResults = mutableListOf(
                    FavoriteReleasesResult.Unavailable("Sign in", requiresLogin = true),
                ),
            )
            val viewModel = createHomeViewModel(
                repository = repository,
                savedStateHandle = SavedStateHandle(),
                initialSelectedMode = HomeFeedMode.Favorites,
                initialFavoritesRailVisible = true,
                ioDispatcher = dispatcher,
            )

            viewModel.onStart()
            advanceUntilIdle()

            assertEquals(HomeFeedMode.Favorites, viewModel.uiState.value.selectedMode)
            assertEquals(
                HomeModeContentState.LoginRequired("Sign in"),
                viewModel.uiState.value.favoritesModeState,
            )
        }

    @Test
    fun onModeSelected_restoresRememberedCardPerMode() = runTest(dispatcher) {
        val allNewFirst =
            homeSummary(detailsUrl = "https://www.lostfilm.today/series/main/season_1/episode_1/")
        val allNewSecond = homeSummary(
            detailsUrl = "https://www.lostfilm.today/series/main/season_1/episode_2/",
            titleRu = "Второй релиз",
        )
        val favoriteFirst = homeSummary(
            detailsUrl = "https://www.lostfilm.today/series/favorite/season_4/episode_7/",
            titleRu = "Любимый сериал",
        )
        val favoriteSecond = homeSummary(
            detailsUrl = "https://www.lostfilm.today/series/favorite/season_4/episode_8/",
            titleRu = "Любимый сериал 2",
        )
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(allNewFirst, allNewSecond),
                    hasNextPage = false,
                    isStale = false,
                ),
            ),
            favoriteReleaseResults = mutableListOf(
                FavoriteReleasesResult.Success(listOf(favoriteFirst, favoriteSecond)),
            ),
        )
        val viewModel = createHomeViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            initialSelectedMode = HomeFeedMode.AllNew,
            initialFavoritesRailVisible = true,
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onItemFocused(allNewSecond.detailsUrl)
        viewModel.onModeSelected(HomeFeedMode.Favorites)
        viewModel.onItemFocused(favoriteSecond.detailsUrl)
        viewModel.onModeSelected(HomeFeedMode.AllNew)

        assertEquals(HomeFeedMode.AllNew, viewModel.uiState.value.selectedMode)
        assertEquals(allNewSecond.detailsUrl, viewModel.uiState.value.selectedItemKey)
    }

    @Test
    fun onItemFocused_updatesFocusStateWithoutEmittingUiState() = runTest(dispatcher) {
        val savedStateHandle = SavedStateHandle()
        val first =
            homeSummary(detailsUrl = "https://www.lostfilm.today/series/main/season_1/episode_1/")
        val second = homeSummary(
            detailsUrl = "https://www.lostfilm.today/series/main/season_1/episode_2/",
            titleRu = "Второй релиз",
        )
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(first, second),
                    hasNextPage = false,
                    isStale = false,
                ),
            ),
        )
        val viewModel = createHomeViewModel(
            repository = repository,
            savedStateHandle = savedStateHandle,
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()

        var uiStateEmissions = 0
        val uiStateJob = launch {
            viewModel.uiState.drop(1).collect { uiStateEmissions += 1 }
        }

        viewModel.onItemFocused(second.detailsUrl)
        advanceUntilIdle()

        assertEquals(0, uiStateEmissions)
        assertEquals(second.detailsUrl, viewModel.focusState.value.selectedItemKey)
        assertEquals(second.detailsUrl, savedStateHandle.get<String>(FOCUS_KEY))
        val recreated = createHomeViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(mapOf(FOCUS_KEY to second.detailsUrl)),
            ioDispatcher = dispatcher,
        )
        assertEquals(second.detailsUrl, recreated.focusState.value.selectedItemKey)
        recreated.onStart()
        advanceUntilIdle()
        assertEquals(second.detailsUrl, recreated.uiState.value.selectedItemKey)
        uiStateJob.cancel()
    }

    @Test
    fun onFavoritesModeAvailabilityChanged_whenFavoritesSelected_fallsBackToAllNew() =
        runTest(dispatcher) {
            val repository = FakeHomeLostFilmRepository(
                pageResults = mapOf(
                    1 to PageState.Content(
                        pageNumber = 1,
                        items = listOf(
                            homeSummary(
                                detailsUrl =
                                "https://www.lostfilm.today/series/main/season_1/episode_1/",
                            ),
                        ),
                        hasNextPage = false,
                        isStale = false,
                    ),
                ),
                favoriteReleaseResults = mutableListOf(
                    FavoriteReleasesResult.Success(
                        listOf(
                            homeSummary(
                                detailsUrl =
                                "https://www.lostfilm.today/series/favorite/season_4/episode_7/",
                                titleRu = "Любимый сериал",
                            ),
                        ),
                    ),
                ),
            )
            val viewModel = createHomeViewModel(
                repository = repository,
                savedStateHandle = SavedStateHandle(),
                initialSelectedMode = HomeFeedMode.Favorites,
                initialFavoritesRailVisible = true,
                ioDispatcher = dispatcher,
            )

            viewModel.onStart()
            advanceUntilIdle()
            viewModel.onFavoritesRailVisibilityChanged(false)
            awaitStoreValue {
                checkNotNull(lastHomePreferencesStore).readHomeSelectedFeedMode() ==
                    HomeFeedMode.AllNew
            }

            assertEquals(HomeFeedMode.AllNew, viewModel.uiState.value.selectedMode)
            assertEquals(
                HomeFeedMode.AllNew,
                checkNotNull(lastHomePreferencesStore).readHomeSelectedFeedMode(),
            )
        }
}
