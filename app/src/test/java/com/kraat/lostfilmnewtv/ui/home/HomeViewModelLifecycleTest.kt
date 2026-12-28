package com.kraat.lostfilmnewtv.ui.home

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class HomeViewModelLifecycleTest {
    @Test
    fun resumeRechecksFuturePageOnceAfterClockRollback() = runTest(dispatcher) {
        var now = 5_000_000L
        val repository = FakeHomeLostFilmRepository(
            observePageFlows = mapOf(
                1 to flow {
                    emit(
                        PageState.Content(
                            1,
                            listOf(homeSummary("/A")),
                            false,
                            false,
                            fetchedAt = now,
                        ),
                    )
                },
            ),
        )
        val home =
            createHomeViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher, clock = {
                now
            })
        home.onStart()
        advanceUntilIdle()
        now -= 60_000
        repeat(3) {
            home.onResume()
            advanceUntilIdle()
        }
        assertEquals(listOf(1, 1), repository.observePageCalls)
        home.viewModelScope.cancel()
    }

    @Test
    fun refreshKeepsFocusedReleaseAcrossPageBoundary() = runTest(dispatcher) {
        var now = 1000L
        val a = homeSummary("/A")
        val b = homeSummary("/B", isWatched = true)
        val x = homeSummary("/X")
        val c = homeSummary("/C")
        val repository = FakeHomeLostFilmRepository(
            observePageFlows = mapOf(
                1 to flow {
                    val items = if (now == 1000L) listOf(a, b) else listOf(x, a)
                    emit(PageState.Content(1, items, true, false))
                },
                2 to flow {
                    emit(PageState.Content(2, listOf(x, a, b, c), false, false))
                },
            ),
        )
        val home = createHomeViewModel(
            repository,
            SavedStateHandle(),
            ioDispatcher = dispatcher,
            clock = { now },
        )
        home.onStart()
        runCurrent()
        home.onCardFocused(b.detailsUrl, 1)
        now += 30 * 60_000L
        home.onResume()
        runCurrent()
        assertEquals(b.detailsUrl, home.uiState.value.selectedItemKey)
        assertEquals(listOf(1, 1, 2), repository.observePageCalls)
        home.onReleaseFilterSelected(ReleaseWatchFilter.Watched)
        runCurrent()
        assertEquals(listOf(b), home.uiState.value.visibleNewItems)
        home.onReleaseFilterSelected(ReleaseWatchFilter.Unwatched)
        runCurrent()
        assertEquals(listOf(x, a, c), home.uiState.value.visibleNewItems)
        home.viewModelScope.cancel()
    }

    private val dispatcher = StandardTestDispatcher()

    @Test
    fun favoriteViewSurvivesResumeBeforeWriteStarts() = runTest(dispatcher) {
        val home = createHomeViewModel(
            FakeHomeLostFilmRepository(
                pageResults = mapOf(
                    1 to PageState.Content(1, emptyList(), false, false),
                ),
            ),
            SavedStateHandle(),
            initialFavoritesRailVisible = true,
            ioDispatcher = dispatcher,
        )
        home.onStart()
        runCurrent()
        home.onFavoriteSeriesSelected(true)
        home.onResume()
        assertEquals(true, home.uiState.value.showFavoriteSeries)
        advanceUntilIdle()
        assertEquals(true, home.uiState.value.showFavoriteSeries)
    }

    @Test
    fun favoriteWritesKeepLastChoiceWhenIoStartsInReverseOrder() = runTest(dispatcher) {
        val pending = mutableListOf<Runnable>()
        var paused = true
        val io = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                if (paused) pending.add(block) else dispatcher.dispatch(context, block)
            }
        }
        val home = createHomeViewModel(
            FakeHomeLostFilmRepository(),
            SavedStateHandle(),
            initialFavoritesRailVisible = true,
            ioDispatcher = io,
        )
        home.onFavoriteSeriesSelected(true)
        home.onCatalogSortSelected(HomeFeedMode.Favorites, CatalogSort.Newest)
        home.onCatalogSortSelected(HomeFeedMode.Favorites, CatalogSort.Rating)
        home.onFavoriteSeriesSelected(false)
        paused = false
        pending.asReversed().forEach { it.run() }
        checkNotNull(home.viewModelScope.coroutineContext[Job]).children.toList().joinAll()
        val store = checkNotNull(lastHomePreferencesStore)
        assertEquals(
            false to CatalogSort.Rating,
            store.readHomeFavoriteSeriesEnabled() to store.readCatalogSort(HomeFeedMode.Favorites),
        )
    }

    @Test
    fun invalidationBeforePreloadConsumesPendingFavorites() = runTest(dispatcher) {
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
        )
        val home = createHomeViewModel(
            repository,
            SavedStateHandle(),
            initialFavoritesRailVisible = true,
            ioDispatcher = dispatcher,
        )
        home.onStart()
        runCurrent()
        home.onFavoriteContentInvalidated()
        runCurrent()
        assertEquals(1, repository.favoriteReleaseCalls)
        home.onModeSelected(HomeFeedMode.Favorites)
        advanceUntilIdle()
        assertEquals(1, repository.favoriteReleaseCalls)
    }

    @Test
    fun menuAutoHideRefreshesOnReturnAndSurvivesRecreation() = runTest(dispatcher) {
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
        )
        val prefsName = "home-menu-auto-hide-test"
        val home = createHomeViewModel(
            repository,
            SavedStateHandle(),
            ioDispatcher = dispatcher,
            prefsName = prefsName,
        )
        home.onStart()
        assertEquals(false, home.uiState.value.isHomeMenuAutoHideEnabled)
        val store = checkNotNull(lastHomePreferencesStore)
        store.withSettingsLock {
            home.onResume()
            store.writeHomeMenuAutoHideEnabled(true).getOrThrow()
            store.writeHomeScheduleEnabled(false).getOrThrow()
            store.writeHomeMoviesEnabled(false).getOrThrow()
            store.writeHomeHistoryEnabled(false).getOrThrow()
            store.writeHomeFiltersEnabled(false).getOrThrow()
        }
        runCurrent()
        assertEquals(true, home.uiState.value.isHomeMenuAutoHideEnabled)
        assertEquals(false, home.uiState.value.isHomeScheduleEnabled)
        assertEquals(false, home.uiState.value.isMoviesModeVisible)
        assertEquals(false, home.uiState.value.isHomeHistoryEnabled)
        assertEquals(false, home.uiState.value.isHomeFiltersEnabled)
        val recreated = createHomeViewModel(
            repository,
            SavedStateHandle(),
            ioDispatcher = dispatcher,
            prefsName = prefsName,
            reusePreferences = true,
        )
        assertEquals(true, recreated.uiState.value.isHomeMenuAutoHideEnabled)
        assertEquals(false, recreated.uiState.value.isHomeScheduleEnabled)
        assertEquals(false, recreated.uiState.value.isMoviesModeVisible)
        assertEquals(false, recreated.uiState.value.isHomeHistoryEnabled)
        assertEquals(false, recreated.uiState.value.isHomeFiltersEnabled)
        assertEquals(true, recreated.uiState.value.isHomeMenuLabelsEnabled)
    }

    @Test
    fun startupPrioritizesVisibleFeedAndSwitchingSkipsPreloadDelay() = runTest(dispatcher) {
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
        )
        val viewModel = createHomeViewModel(
            repository,
            SavedStateHandle(),
            initialFavoritesRailVisible = true,
            ioDispatcher = dispatcher,
        )
        viewModel.onStart()
        runCurrent()
        assertEquals(listOf(1), repository.observePageCalls)
        assertEquals(0, repository.favoriteReleaseCalls)
        assertEquals(0, repository.movieRequests.size)
        assertEquals(0, repository.seriesRequests.size)

        viewModel.onModeSelected(HomeFeedMode.Favorites)
        runCurrent()
        assertEquals(1, repository.favoriteReleaseCalls)
        advanceUntilIdle()
        assertEquals(1, repository.favoriteReleaseCalls)
    }

    @Test
    fun recreatedHome_restoresFiltersAndUsesThemForInitialLoads() = runTest(dispatcher) {
        val favorite =
            homeSummary(
                detailsUrl = "https://www.lostfilm.today/series/favorite/season_1/episode_1/",
            )
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, listOf(favorite), false, false)),
            seriesResults = mutableMapOf(1 to PageState.Content(1, emptyList(), false, false)),
        )
        val prefsName = "home-filter-restart-test"
        val viewModel = createHomeViewModel(
            repository,
            SavedStateHandle(),
            initialFavoritesRailVisible = true,
            ioDispatcher = dispatcher,
            clock = { favoritesTestTime },
            prefsName = prefsName,
        )
        viewModel.onReleaseFilterSelected(ReleaseWatchFilter.Unwatched)
        viewModel.onModeSelected(HomeFeedMode.Favorites)
        viewModel.onReleaseFilterSelected(ReleaseWatchFilter.Watched)
        assertEquals(false, viewModel.uiState.value.latestFavoriteEpisodesOnly)
        assertEquals(ContinueFilter.All, viewModel.readContinueFilter())
        assertEquals(false, viewModel.readContinueAllEpisodes())
        viewModel.onLatestFavoriteEpisodesSelected(true)
        viewModel.onContinueOptionsSelected(ContinueFilter.Series, true)
        viewModel.onModeSelected(HomeFeedMode.Movies)
        viewModel.onCatalogSortSelected(CatalogSort.Rating)
        viewModel.onModeSelected(HomeFeedMode.Series)
        viewModel.onSeriesStatusSelected(SeriesStatus.Completed)
        viewModel.onModeSelected(HomeFeedMode.AllNew)
        advanceUntilIdle()
        // Записи VM идут через реальный IO DataStore; advanceUntilIdle его не ждёт.
        awaitStoreValue {
            val store = checkNotNull(lastHomePreferencesStore)
            store.readLatestFavoriteEpisodesOnly() &&
                store.readContinueFilter() == ContinueFilter.Series &&
                store.readContinueAllEpisodes() &&
                store.readReleaseFilter(HomeFeedMode.Favorites) == ReleaseWatchFilter.Watched &&
                store.readReleaseFilter(HomeFeedMode.AllNew) == ReleaseWatchFilter.Unwatched &&
                store.readCatalogSort(HomeFeedMode.Movies) == CatalogSort.Rating &&
                store.readSeriesStatus() == SeriesStatus.Completed
        }

        val freshPageGate = CompletableDeferred<Unit>()
        val restartedRepository = FakeHomeLostFilmRepository(
            observePageFlows = mapOf(
                1 to flow {
                    emit(PageState.Content(1, listOf(favorite), true, true))
                    freshPageGate.await()
                    emit(PageState.Content(1, listOf(favorite), false, false))
                },
            ),
            pageResults = mapOf(2 to PageState.Content(2, listOf(favorite), false, false)),
            seriesResults = mutableMapOf(1 to PageState.Content(1, emptyList(), false, false)),
        )
        val restarted = createHomeViewModel(
            restartedRepository,
            SavedStateHandle(),
            initialFavoritesRailVisible = true,
            ioDispatcher = dispatcher,
            clock = { favoritesTestTime },
            prefsName = prefsName,
            reusePreferences = true,
        )
        restarted.onStart()
        advanceUntilIdle()
        advanceUntilIdle()

        assertEquals(listOf(1), restartedRepository.observePageCalls)
        freshPageGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(ReleaseWatchFilter.Unwatched, restarted.uiState.value.newReleaseFilter)
        assertEquals(listOf(favorite), restarted.uiState.value.visibleNewItems)
        assertEquals(ReleaseWatchFilter.Watched, restarted.uiState.value.favoriteReleaseFilter)
        assertEquals(true, restarted.uiState.value.latestFavoriteEpisodesOnly)
        assertEquals(ContinueFilter.Series, restarted.readContinueFilter())
        assertEquals(true, restarted.readContinueAllEpisodes())
        assertEquals(listOf(CatalogSort.Rating), restartedRepository.movieSorts)
        assertEquals(listOf(1 to CatalogSort.CompletionDate), restartedRepository.seriesRequests)
        assertEquals(listOf(SeriesStatus.Completed), restartedRepository.seriesStatuses)
    }

    @Test
    fun recreatedHome_keepsBothFavoriteViewsAndLastContinueOptions() = runTest(dispatcher) {
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
        )
        suspend fun create(reuse: Boolean) = createHomeViewModel(
            repository,
            SavedStateHandle(),
            initialFavoritesRailVisible = true,
            ioDispatcher = dispatcher,
            prefsName = "home-both-favorite-views",
            reusePreferences = reuse,
        )
        val home = create(false)
        home.onLatestFavoriteEpisodesSelected(true)
        home.onLatestFavoriteEpisodesSelected(false)
        home.onLatestFavoriteEpisodesSelected(true)
        home.onFavoriteSeriesSelected(true)
        home.onCatalogSortSelected(HomeFeedMode.Favorites, CatalogSort.Rating)
        home.onContinueOptionsSelected(ContinueFilter.Series, false)
        home.onContinueOptionsSelected(ContinueFilter.Movies, true)
        awaitStoreValue {
            val store = checkNotNull(lastHomePreferencesStore)
            store.readContinueFilter() == ContinueFilter.Movies &&
                store.readContinueAllEpisodes() &&
                store.readLatestFavoriteEpisodesOnly() &&
                store.readHomeFavoriteSeriesEnabled() &&
                store.readCatalogSort(HomeFeedMode.Favorites) == CatalogSort.Rating
        }
        val restarted = create(true)
        val state = restarted.uiState.value
        assertEquals(true, state.latestFavoriteEpisodesOnly)
        assertEquals(true, state.showFavoriteSeries)
        assertEquals(CatalogSort.Rating, state.modeData(HomeFeedMode.Favorites).catalogSort)
        assertEquals(ContinueFilter.Movies, restarted.readContinueFilter())
        assertEquals(true, restarted.readContinueAllEpisodes())
        assertEquals(emptyList<Int>(), repository.favoriteReleaseRequests)
        assertEquals(emptyList<Pair<Int, CatalogSort>>(), repository.seriesRequests)
    }

    @Test
    fun recreatedHome_ignoresPreviouslySavedNewFavoritesFilter() = runTest(dispatcher) {
        val prefsName = "home-removed-new-favorites-filter"
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
        )
        createHomeViewModel(
            repository,
            SavedStateHandle(),
            ioDispatcher = dispatcher,
            prefsName = prefsName,
        )
        val store = checkNotNull(lastHomePreferencesStore)
        store.writeReleaseFilter(HomeFeedMode.AllNew, ReleaseWatchFilter.Favorites)
        awaitStoreValue {
            store.readReleaseFilter(HomeFeedMode.AllNew) ==
                ReleaseWatchFilter.Favorites
        }

        val recreated = createHomeViewModel(
            repository,
            SavedStateHandle(),
            ioDispatcher = dispatcher,
            prefsName = prefsName,
            reusePreferences = true,
        )

        assertEquals(ReleaseWatchFilter.All, recreated.uiState.value.newReleaseFilter)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class HomeViewModelRefreshTest {
    private val dispatcher = StandardTestDispatcher()

    @Test
    fun onResume_refreshesFirstPageAfterInterval() = runTest(dispatcher) {
        var now = 1_000L
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(
                        homeSummary(
                            detailsUrl =
                            "https://www.lostfilm.today/series/resume/season_1/episode_1/",
                        ),
                    ),
                    hasNextPage = true,
                    isStale = false,
                ),
            ),
        )
        val viewModel = createHomeViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            ioDispatcher = dispatcher,
            clock = { now },
        )

        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onResume()
        advanceUntilIdle()

        assertEquals(listOf(1), repository.pageRequests)

        now += 30 * 60 * 1000L + 1
        viewModel.onResume()
        advanceUntilIdle()

        assertEquals(listOf(1, 1), repository.pageRequests)
    }

    @Test
    fun onStart_whenAlreadyStarted_refreshesFirstPageAfterInterval() = runTest(dispatcher) {
        var now = 1_000L
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(
                        homeSummary(
                            detailsUrl =
                            "https://www.lostfilm.today/series/return/season_1/episode_1/",
                        ),
                    ),
                    hasNextPage = true,
                    isStale = false,
                ),
            ),
        )
        val viewModel = createHomeViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            ioDispatcher = dispatcher,
            clock = { now },
        )

        viewModel.onStart()
        advanceUntilIdle()
        now += 30 * 60 * 1000L + 1
        viewModel.onStart()
        advanceUntilIdle()

        assertEquals(listOf(1, 1), repository.pageRequests)
    }

    @Test
    fun releaseFilter_skipsPagesWithoutMatchesAndRestoresUnfilteredItems() = runTest(dispatcher) {
        val first = homeSummary(detailsUrl = "https://www.lostfilm.today/series/first/")
        val second = homeSummary(detailsUrl = "https://www.lostfilm.today/series/second/")
        val watched = homeSummary(
            detailsUrl = "https://www.lostfilm.today/series/third/",
        ).copy(isWatched = true)
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(1, listOf(first), true, false),
                2 to PageState.Content(2, listOf(first, second), true, false),
                3 to PageState.Content(3, listOf(first, second, watched), false, false),
            ),
        )
        val viewModel =
            createHomeViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher)
        viewModel.onStart()
        advanceUntilIdle()

        viewModel.onReleaseFilterSelected(ReleaseWatchFilter.Watched)
        advanceUntilIdle()

        assertEquals(listOf(1, 2, 3), repository.pageRequests)
        assertEquals(listOf(watched), viewModel.uiState.value.visibleNewItems)
        assertEquals(watched.detailsUrl, viewModel.uiState.value.selectedItemKey)

        viewModel.onReleaseFilterSelected(ReleaseWatchFilter.All)
        assertEquals(listOf(first, second, watched), viewModel.uiState.value.visibleNewItems)
        assertEquals(ReleaseWatchFilter.All, viewModel.uiState.value.favoriteReleaseFilter)
    }

    @Test
    fun onStart_whenFavoritesRailVisible_loadsFavoritesRailAfterMainRail() = runTest(dispatcher) {
        val allNewItem =
            homeSummary(detailsUrl = "https://www.lostfilm.today/series/main/season_1/episode_1/")
        val favoriteItem = homeSummary(
            detailsUrl = "https://www.lostfilm.today/series/favorite/season_4/episode_7/",
            titleRu = "Любимый сериал",
        )
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(allNewItem),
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
            initialFavoritesRailVisible = true,
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()

        assertEquals(1, repository.favoriteReleaseCalls)
        assertEquals(
            listOf(HOME_RAIL_ALL_NEW, HOME_RAIL_FAVORITES),
            viewModel.uiState.value.rails.map { it.id },
        )
        assertEquals(
            listOf(favoriteItem),
            viewModel.uiState.value.rails.last().items,
        )
    }

    @Test
    fun onStart_keepsFavoritesRailHidden_whenFeedIsUnavailableOrEmpty() = runTest(dispatcher) {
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
                FavoriteReleasesResult.Success(emptyList()),
            ),
        )
        val viewModel = createHomeViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            initialFavoritesRailVisible = true,
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()

        assertEquals(1, repository.favoriteReleaseCalls)
        assertEquals(listOf(HOME_RAIL_ALL_NEW), viewModel.uiState.value.rails.map { it.id })
    }

    @Test
    fun onFavoriteContentInvalidated_reloadsVisibleFavoritesRail() = runTest(dispatcher) {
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
                            titleRu = "До обновления",
                        ),
                    ),
                ),
                FavoriteReleasesResult.Success(
                    listOf(
                        homeSummary(
                            detailsUrl =
                            "https://www.lostfilm.today/series/favorite/season_4/episode_8/",
                            titleRu = "После обновления",
                        ),
                    ),
                ),
            ),
        )
        val viewModel = createHomeViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            initialFavoritesRailVisible = true,
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onFavoriteContentInvalidated()
        advanceUntilIdle()

        assertEquals(2, repository.favoriteReleaseCalls)
        assertEquals(
            "После обновления",
            viewModel.uiState.value.rails.last().items.single().titleRu,
        )
    }

    @Test
    fun onFavoriteStateChanged_addsMatchingAllNewSeries_beforeBackgroundReloadFinishes() =
        runTest(dispatcher) {
            val addedAllNewItem = homeSummary(
                detailsUrl = "https://www.lostfilm.today/series/favorite/season_4/episode_8/",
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
                            addedAllNewItem,
                        ),
                        hasNextPage = false,
                        isStale = false,
                    ),
                ),
                favoriteReleaseResults = mutableListOf(
                    FavoriteReleasesResult.Success(emptyList()),
                    FavoriteReleasesResult.Success(listOf(addedAllNewItem)),
                ),
            )
            val viewModel = createHomeViewModel(
                repository = repository,
                savedStateHandle = SavedStateHandle(),
                initialFavoritesRailVisible = true,
                ioDispatcher = dispatcher,
            )

            viewModel.onStart()
            advanceUntilIdle()

            viewModel.onFavoriteStateChanged(
                detailsUrl = "https://www.lostfilm.today/series/favorite/season_1/episode_1/",
                isFavorite = true,
            )

            assertEquals(listOf(addedAllNewItem), viewModel.uiState.value.favoriteItems)
            assertEquals(
                HomeModeContentState.Content(listOf(addedAllNewItem)),
                viewModel.uiState.value.favoritesModeState,
            )

            advanceUntilIdle()

            assertEquals(2, repository.favoriteReleaseCalls)
            assertEquals(listOf(addedAllNewItem), viewModel.uiState.value.favoriteItems)
        }

    @Test
    fun repeatedStartsKeepOneWatchSubscriptionUntilViewModelScopeEnds() = runTest(dispatcher) {
        val item = homeSummary("https://www.lostfilm.today/series/alpha/season_1/episode_1/")
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, listOf(item), false, false)),
        )
        val viewModel =
            createHomeViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher)
        viewModel.onStart()
        advanceUntilIdle()
        repository.watchedChanges.emit(
            com.kraat.lostfilmnewtv.data.repository.EpisodeWatchedChange(
                item.detailsUrl,
                isWatched = true,
            ),
        )
        advanceUntilIdle()
        assertEquals(true, viewModel.uiState.value.items.single().isWatched)

        viewModel.onItemWatchedStateChanged(item.detailsUrl, isWatched = false)
        repeat(3) { viewModel.onStart() }
        advanceUntilIdle()
        assertEquals(false, viewModel.uiState.value.items.single().isWatched)
        assertEquals(1, repository.watchedChanges.subscriptionCount.value)
        viewModel.viewModelScope.cancel()
        advanceUntilIdle()
        assertEquals(0, repository.watchedChanges.subscriptionCount.value)
    }

    @Test
    fun keepsSelectionAndBlocksPagingAfterInterval() = runTest(dispatcher) {
        var now = 1_000L
        val first = homeSummary("/first")
        val selected = homeSummary("/selected")
        val items = listOf(first, selected)
        val cache = CompletableDeferred<Unit>()
        val fresh = CompletableDeferred<Unit>()
        var calls = 0
        val repository = FakeHomeLostFilmRepository(
            observePageFlows = mapOf(
                1 to flow {
                    if (++calls == 1) {
                        emit(PageState.Content(1, items, true, false))
                    } else {
                        cache.await()
                        emit(PageState.Content(1, listOf(first), true, true))
                        fresh.await()
                        emit(PageState.Content(1, listOf(first), true, false))
                    }
                },
            ),
        )
        val home = createHomeViewModel(
            repository,
            SavedStateHandle(),
            ioDispatcher = dispatcher,
            clock = { now },
        )
        home.onStart()
        runCurrent()
        home.onCardFocused(selected.detailsUrl, 1)
        now += 30 * 60 * 1000L - 1
        home.onResume()
        runCurrent()
        assertEquals(listOf(1), repository.observePageCalls)
        now++
        home.onResume()
        runCurrent()
        fun checkRefresh() {
            assertEquals(HomeModeContentState.Content(items), home.uiState.value.allNewModeState)
            assertEquals(false, home.uiState.value.isInitialLoading)
            assertEquals(selected.detailsUrl, home.focusState.value.selectedItemKey)
            home.onEndReached()
            home.onResume()
            runCurrent()
            assertEquals(listOf(1, 1), repository.observePageCalls)
        }
        checkRefresh()
        cache.complete(Unit)
        runCurrent()
        checkRefresh()
        fresh.complete(Unit)
        runCurrent()
        assertEquals(first.detailsUrl, home.uiState.value.selectedItemKey)
        home.viewModelScope.cancel()
    }

    @Test
    fun lastCardReachedDuringRefreshLoadsNextPageAfterInterval() = runTest(dispatcher) {
        var now = 1000L
        val items = List(8) { homeSummary("/item-$it") }
        val more = items + homeSummary("/more")
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(1, items, true, false),
                2 to PageState.Content(2, more, false, false),
            ),
        )
        val home =
            createHomeViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher, clock = {
                now
            })
        home.onStart()
        runCurrent()
        now += 30 * 60 * 1000L
        home.onResume()
        for (index in items.lastIndex - 4..items.lastIndex) {
            home.onCardFocused(items[index].detailsUrl, index)
            home.onEndReached()
        }
        assertEquals(false, home.uiState.value.isPaging)
        runCurrent()
        assertEquals(listOf(1, 1, 2), repository.observePageCalls)
        assertEquals(more, home.uiState.value.items)
        assertEquals(items.last().detailsUrl, home.focusState.value.selectedItemKey)
        home.viewModelScope.cancel()
    }

    @Test
    fun retryKeepsCardsAfterInterval() = runTest(dispatcher) {
        var now = 1_000L
        val items = listOf(homeSummary("/first"))
        var calls = 0
        val repository = FakeHomeLostFilmRepository(
            observePageFlows = mapOf(
                1 to flow {
                    if (++calls == 2) {
                        emit(PageState.Error(1, "offline"))
                    } else {
                        emit(PageState.Content(1, items, true, false))
                    }
                },
            ),
        )
        val home = createHomeViewModel(
            repository,
            SavedStateHandle(),
            ioDispatcher = dispatcher,
            clock = { now },
        )
        home.onStart()
        runCurrent()
        now += 30 * 60 * 1000L
        home.onResume()
        runCurrent()
        assertEquals("offline", home.uiState.value.fullScreenErrorMessage)
        assertEquals(HomeModeContentState.Content(items), home.uiState.value.allNewModeState)
        home.onRetry()
        assertEquals(HomeModeContentState.Content(items), home.uiState.value.allNewModeState)
        runCurrent()
        assertEquals(null, home.uiState.value.fullScreenErrorMessage)
        assertEquals(listOf(1, 1, 1), repository.observePageCalls)
        home.viewModelScope.cancel()
    }

    @Test
    fun refreshRespectsCurrentModeAndFilterAfterInterval() = runTest(dispatcher) {
        var now = 1_000L
        val first = homeSummary("/one")
        val watched = homeSummary("/watched", isWatched = true)
        val movie = homeSummary("/movie")
        val fresh = CompletableDeferred<Unit>()
        var calls = 0
        val repository = FakeHomeLostFilmRepository(
            movieResults = mutableMapOf(1 to PageState.Content(1, listOf(movie), false, false)),
            observePageFlows = mapOf(
                1 to flow {
                    if (++calls == 1) {
                        emit(PageState.Content(1, listOf(first), true, false))
                    } else {
                        fresh.await()
                        emit(PageState.Content(1, listOf(first, watched), true, false))
                    }
                },
            ),
        )
        val home = createHomeViewModel(
            repository,
            SavedStateHandle(),
            ioDispatcher = dispatcher,
            clock = { now },
        )
        home.onStart()
        runCurrent()
        now += 30 * 60 * 1000L
        home.onResume()
        home.onReleaseFilterSelected(ReleaseWatchFilter.Watched)
        runCurrent()
        assertEquals(0, home.uiState.value.visibleNewItems.size)
        home.onModeSelected(HomeFeedMode.Movies)
        runCurrent()
        fresh.complete(Unit)
        runCurrent()
        assertEquals(movie.detailsUrl, home.uiState.value.selectedItemKey)
        home.onModeSelected(HomeFeedMode.AllNew)
        runCurrent()
        assertEquals(listOf(watched), home.uiState.value.visibleNewItems)
        assertEquals(watched.detailsUrl, home.uiState.value.selectedItemKey)
        assertEquals(listOf(1, 1), repository.observePageCalls)
        home.viewModelScope.cancel()
    }
}
