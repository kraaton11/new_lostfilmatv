package com.kraat.lostfilmnewtv.ui.home

import android.content.Context
import android.os.Looper
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.FavoriteMutationResult
import com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.model.WatchHistoryEntry
import com.kraat.lostfilmnewtv.data.model.WatchHistoryFilter
import com.kraat.lostfilmnewtv.data.repository.DetailsResult
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.data.repository.RepositoryFake
import com.kraat.lostfilmnewtv.data.repository.ScheduleResult
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelPreferences
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelProgram
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelProgramSource
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelPublisher
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelPublisherResult
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelSyncManager
import com.kraat.lostfilmnewtv.ui.history.HistoryViewModel
import com.kraat.lostfilmnewtv.ui.schedule.ScheduleViewModel
import com.kraat.lostfilmnewtv.updates.AppUpdateAvailabilityStore
import com.kraat.lostfilmnewtv.updates.AppUpdateCoordinator
import com.kraat.lostfilmnewtv.updates.AppUpdateInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HomeViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Test
    fun recreatedHome_restoresFiltersAndUsesThemForInitialLoads() = runTest(dispatcher) {
        val favorite =
            summary(detailsUrl = "https://www.lostfilm.today/series/favorite/season_1/episode_1/")
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, listOf(favorite), false, false)),
            seriesResults = mutableMapOf(1 to PageState.Content(1, emptyList(), false, false)),
            favoriteSeriesPaths = setOf("/series/favorite"),
        )
        val prefsName = "home-filter-restart-test"
        val viewModel = createViewModel(
            repository,
            SavedStateHandle(),
            initialFavoritesRailVisible = true,
            ioDispatcher = dispatcher,
            clock = { favoritesTestTime },
            prefsName = prefsName,
        )
        viewModel.onReleaseFilterSelected(ReleaseWatchFilter.Favorites)
        viewModel.onModeSelected(HomeFeedMode.Favorites)
        viewModel.onReleaseFilterSelected(ReleaseWatchFilter.Watched)
        viewModel.onModeSelected(HomeFeedMode.Movies)
        viewModel.onCatalogSortSelected(CatalogSort.Rating)
        viewModel.onModeSelected(HomeFeedMode.Series)
        viewModel.onSeriesStatusSelected(SeriesStatus.Completed)
        viewModel.onModeSelected(HomeFeedMode.AllNew)
        advanceUntilIdle()
        // Записи VM идут через реальный IO DataStore; advanceUntilIdle его не ждёт.
        awaitStoreValue {
            val store = checkNotNull(lastHomePreferencesStore)
            store.readReleaseFilter(HomeFeedMode.Favorites) == ReleaseWatchFilter.Watched &&
                store.readReleaseFilter(HomeFeedMode.AllNew) == ReleaseWatchFilter.Favorites &&
                store.readCatalogSort(HomeFeedMode.Movies) == CatalogSort.Rating &&
                store.readSeriesStatus() == SeriesStatus.Completed
        }

        val freshPageGate = CompletableDeferred<Unit>()
        val favoritePathsGate = CompletableDeferred<Unit>()
        val restartedRepository = FakeLostFilmRepository(
            observePageFlows = mapOf(
                1 to flow {
                    emit(PageState.Content(1, listOf(favorite), true, true))
                    freshPageGate.await()
                    emit(PageState.Content(1, listOf(favorite), false, false))
                },
            ),
            pageResults = mapOf(2 to PageState.Content(2, listOf(favorite), false, false)),
            seriesResults = mutableMapOf(1 to PageState.Content(1, emptyList(), false, false)),
            favoriteSeriesPaths = setOf("/series/favorite"),
            favoritePathsGate = favoritePathsGate,
        )
        val restarted = createViewModel(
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
        favoritePathsGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf(1), restartedRepository.observePageCalls)
        freshPageGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(ReleaseWatchFilter.Favorites, restarted.uiState.value.newReleaseFilter)
        assertEquals(listOf(favorite), restarted.uiState.value.visibleNewItems)
        assertEquals(ReleaseWatchFilter.Watched, restarted.uiState.value.favoriteReleaseFilter)
        assertEquals(listOf(CatalogSort.Rating), restartedRepository.movieSorts)
        assertEquals(listOf(1 to CatalogSort.CompletionDate), restartedRepository.seriesRequests)
        assertEquals(listOf(SeriesStatus.Completed), restartedRepository.seriesStatuses)
    }

    @Test
    fun recreatedHistory_usesSavedFilterForInitialLoad() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "history-filter-restart-test"
        val repository = FakeLostFilmRepository()
        val store = PlaybackPreferencesStore(context, prefsName)
        kotlinx.coroutines.runBlocking { store.awaitInitialRead() }
        val viewModel = HistoryViewModel(repository, store, kotlinx.coroutines.Dispatchers.IO)
        viewModel.selectFilter(WatchHistoryFilter.Ongoing)
        awaitRealStoreValue { store.readHistoryFilter() == WatchHistoryFilter.Ongoing }
        shadowOf(Looper.getMainLooper()).idle()

        val restarted = HistoryViewModel(repository, PlaybackPreferencesStore(context, prefsName))
        restarted.setAuthenticated(true)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(WatchHistoryFilter.Ongoing, restarted.selectedFilter.value)
        assertEquals(
            listOf(WatchHistoryFilter.Ongoing, WatchHistoryFilter.Ongoing),
            repository.historyRequests,
        )
    }

    @Test
    fun recreatedSchedule_usesSavedFilterForInitialLoad() = runTest(dispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "schedule-filter-restart-test"
        val repository = FakeLostFilmRepository()
        val scheduleStore = PlaybackPreferencesStore(context, prefsName)
        val viewModel = ScheduleViewModel(repository, scheduleStore, dispatcher)
        viewModel.onModeSelected(true)
        advanceUntilIdle()
        awaitStoreValue { scheduleStore.readScheduleFavoritesOnly() }

        val restarted =
            ScheduleViewModel(repository, PlaybackPreferencesStore(context, prefsName), dispatcher)
        restarted.onStart()
        advanceUntilIdle()

        assertTrue(restarted.uiState.value.favoritesOnly)
        assertEquals(listOf(true, true), repository.scheduleRequests)
    }

    @Test
    fun onResume_refreshesFirstPageAfterInterval() = runTest(dispatcher) {
        var now = 1_000L
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(
                        summary(
                            detailsUrl = "https://www.lostfilm.today/series/resume/season_1/episode_1/",
                        ),
                    ),
                    hasNextPage = true,
                    isStale = false,
                ),
            ),
        )
        val viewModel = createViewModel(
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
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(
                        summary(
                            detailsUrl = "https://www.lostfilm.today/series/return/season_1/episode_1/",
                        ),
                    ),
                    hasNextPage = true,
                    isStale = false,
                ),
            ),
        )
        val viewModel = createViewModel(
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
    fun initialState_hidesFavoritesInAvailableModes_whenFavoritesRailIsHidden() =
        runTest(dispatcher) {
            val viewModel = createViewModel(
                repository = FakeLostFilmRepository(pageResults = emptyMap()),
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
        val favoriteItem = summary(
            detailsUrl = "https://www.lostfilm.today/series/favorite/season_4/episode_7/",
            titleRu = "Любимый сериал",
        )
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(
                        summary(
                            detailsUrl = "https://www.lostfilm.today/series/main/season_1/episode_1/",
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
        val viewModel = createViewModel(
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
    fun onStart_successfulContentLoad_triggersChannelSync() = runTest(dispatcher) {
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(
                        summary(
                            detailsUrl = "https://www.lostfilm.today/series/channel-sync/season_1/episode_1/",
                        ),
                    ),
                    hasNextPage = false,
                    isStale = false,
                ),
            ),
        )
        var syncCalls = 0
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            onChannelContentChanged = { syncCalls += 1 },
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()

        assertEquals(1, syncCalls)
    }

    @Test
    fun onEndReached_loadsNextPageOnce() = runTest(dispatcher) {
        val firstItem =
            summary(detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/")
        val secondItem = summary(
            detailsUrl = "https://www.lostfilm.today/series/Love_Story/season_1/episode_7/",
            titleRu = "История любви",
        )
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(firstItem),
                    hasNextPage = true,
                    isStale = false,
                ),
                2 to PageState.Content(
                    pageNumber = 2,
                    items = listOf(firstItem, secondItem),
                    hasNextPage = true,
                    isStale = false,
                ),
            ),
        )
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onEndReached()
        viewModel.onEndReached()
        advanceUntilIdle()

        assertEquals(listOf(1, 2), repository.pageRequests)
        assertEquals(2, viewModel.uiState.value.items.size)
        assertFalse(viewModel.uiState.value.isPaging)
    }

    @Test
    fun onEndReached_doesNotTriggerChannelSyncForPagination() = runTest(dispatcher) {
        val firstItem =
            summary(detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/")
        val secondItem = summary(
            detailsUrl = "https://www.lostfilm.today/series/Love_Story/season_1/episode_7/",
            titleRu = "История любви",
        )
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(firstItem),
                    hasNextPage = true,
                    isStale = false,
                ),
                2 to PageState.Content(
                    pageNumber = 2,
                    items = listOf(firstItem, secondItem),
                    hasNextPage = true,
                    isStale = false,
                ),
            ),
        )
        var syncCalls = 0
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            onChannelContentChanged = { syncCalls += 1 },
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onEndReached()
        advanceUntilIdle()

        assertEquals(listOf(1, 2), repository.pageRequests)
        assertEquals(1, syncCalls)
    }

    @Test
    fun favoritesFilter_fillsSevenEpisodesAcrossPagesAndRestoresAllReleases() =
        runTest(dispatcher) {
            val other =
                summary(detailsUrl = "https://www.lostfilm.today/series/other/season_1/episode_1/")
            val favorites = (1..7).map { episode ->
                summary(
                    detailsUrl = "https://www.lostfilm.today/series/favorite/season_2/episode_$episode/",
                )
            }
            val repository = FakeLostFilmRepository(
                pageResults = mapOf(
                    1 to PageState.Content(1, listOf(other) + favorites.take(2), true, false),
                    2 to PageState.Content(2, listOf(other) + favorites.take(3), true, false),
                    3 to PageState.Content(3, listOf(other) + favorites, true, false),
                ),
                favoriteSeriesPaths = setOf("/series/favorite"),
            )
            val viewModel = createViewModel(
                repository,
                SavedStateHandle(),
                ioDispatcher = dispatcher,
                clock = {
                    favoritesTestTime
                },
            )
            viewModel.onStart()
            advanceUntilIdle()

            viewModel.onReleaseFilterSelected(ReleaseWatchFilter.Favorites)
            advanceUntilIdle()

            assertEquals(listOf(1, 2, 3), repository.pageRequests)
            assertEquals(favorites, viewModel.uiState.value.visibleNewItems)
            assertEquals(favorites.first().detailsUrl, viewModel.uiState.value.selectedItemKey)

            viewModel.onReleaseFilterSelected(ReleaseWatchFilter.All)
            assertEquals(listOf(other) + favorites, viewModel.uiState.value.visibleNewItems)
        }

    @Test
    fun favoritesFilter_prefetchesBeforeLastCardAndKeepsFocusedEpisode() = runTest(dispatcher) {
        val favorites = (1..8).map { episode ->
            summary(
                detailsUrl = "https://www.lostfilm.today/series/favorite/season_2/episode_$episode/",
            )
        }
        val firstPage = favorites.take(7)
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(1, firstPage, true, false),
                2 to PageState.Content(2, firstPage, true, false),
                3 to PageState.Content(3, favorites, false, false),
            ),
            favoriteSeriesPaths = setOf("/series/favorite"),
        )
        val viewModel = createViewModel(
            repository,
            SavedStateHandle(),
            ioDispatcher = dispatcher,
            clock = {
                favoritesTestTime
            },
        )
        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onReleaseFilterSelected(ReleaseWatchFilter.Favorites)
        advanceUntilIdle()
        assertEquals(listOf(1), repository.pageRequests)

        val focused = favorites[4]
        viewModel.onItemFocused(focused.detailsUrl)
        advanceUntilIdle()

        assertEquals(listOf(1, 2, 3), repository.pageRequests)
        assertEquals(favorites, viewModel.uiState.value.visibleNewItems)
        assertEquals(focused.detailsUrl, viewModel.uiState.value.selectedItemKey)
    }

    @Test
    fun favoritesFilter_excludesOlderEpisodesAndStopsAtAnOlderPage() = runTest(dispatcher) {
        val recent =
            summary(detailsUrl = "https://www.lostfilm.today/series/favorite/season_2/episode_5/")
        val boundary = recent.copy(
            detailsUrl = "https://www.lostfilm.today/series/favorite/season_2/episode_4/",
            releaseDateRu = "13.02.2026",
            pageNumber = 2,
        )
        val old = boundary.copy(
            detailsUrl = "https://www.lostfilm.today/series/favorite/season_2/episode_3/",
            releaseDateRu = "12.02.2026",
        )
        val older = old.copy(
            detailsUrl = "https://www.lostfilm.today/series/favorite/season_2/episode_2/",
            releaseDateRu = "11.02.2026",
            pageNumber = 3,
        )
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(1, listOf(recent), true, false),
                2 to PageState.Content(2, listOf(recent, boundary, old), true, false),
                3 to PageState.Content(3, listOf(recent, boundary, old, older), true, false),
            ),
            favoriteSeriesPaths = setOf("/series/favorite"),
        )
        val viewModel = createViewModel(
            repository,
            SavedStateHandle(),
            ioDispatcher = dispatcher,
            clock = {
                favoritesTestTime
            },
        )
        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onReleaseFilterSelected(ReleaseWatchFilter.Favorites)
        advanceUntilIdle()
        viewModel.onEndReached()
        advanceUntilIdle()

        assertEquals(listOf(1, 2, 3), repository.pageRequests)
        assertEquals(listOf(recent, boundary), viewModel.uiState.value.visibleNewItems)

        viewModel.onReleaseFilterSelected(ReleaseWatchFilter.All)
        assertEquals(listOf(recent, boundary, old, older), viewModel.uiState.value.visibleNewItems)
    }

    @Test
    fun releaseFilter_skipsPagesWithoutMatchesAndRestoresUnfilteredItems() = runTest(dispatcher) {
        val first = summary(detailsUrl = "https://www.lostfilm.today/series/first/")
        val second = summary(detailsUrl = "https://www.lostfilm.today/series/second/")
        val watched = summary(
            detailsUrl = "https://www.lostfilm.today/series/third/",
        ).copy(isWatched = true)
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(1, listOf(first), true, false),
                2 to PageState.Content(2, listOf(first, second), true, false),
                3 to PageState.Content(3, listOf(first, second, watched), false, false),
            ),
        )
        val viewModel = createViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher)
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
    fun onEndReached_inMoviesMode_loadsNextMoviePage() = runTest(dispatcher) {
        val firstMovie = summary(
            detailsUrl = "https://www.lostfilm.today/movies/Dune_Part_Three",
            titleRu = "Дюна: Часть третья",
        )
        val secondMovie = summary(
            detailsUrl = "https://www.lostfilm.today/movies/Frankenstein",
            titleRu = "Франкенштейн",
        )
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = emptyList(),
                    hasNextPage = false,
                    isStale = false,
                ),
            ),
            movieResults = mutableMapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(firstMovie),
                    hasNextPage = true,
                    isStale = false,
                ),
                2 to PageState.Content(
                    pageNumber = 2,
                    items = listOf(secondMovie),
                    hasNextPage = false,
                    isStale = false,
                ),
            ),
        )
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            initialSelectedMode = HomeFeedMode.Movies,
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onEndReached()
        advanceUntilIdle()

        assertEquals(listOf(1, 2), repository.movieRequests)
        assertEquals(listOf(firstMovie, secondMovie), viewModel.uiState.value.movieItems)
        assertFalse(viewModel.uiState.value.moviesHasNextPage)
    }

    @Test
    fun onCatalogSortSelected_restartsCatalogAndUsesNewSortForPaging() = runTest(dispatcher) {
        val firstMovie = summary(detailsUrl = "https://www.lostfilm.today/movies/First")
        val rankedMovie = summary(detailsUrl = "https://www.lostfilm.today/movies/Ranked")
        val secondMovie = summary(detailsUrl = "https://www.lostfilm.today/movies/Second")
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
            movieResults = mutableMapOf(
                1 to PageState.Content(1, listOf(firstMovie), true, false),
                2 to PageState.Content(2, listOf(secondMovie), false, false),
            ),
        )
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            initialSelectedMode = HomeFeedMode.Movies,
            ioDispatcher = dispatcher,
        )
        viewModel.onStart()
        advanceUntilIdle()
        repository.movieResults[1] = PageState.Content(1, listOf(rankedMovie), true, false)

        viewModel.onCatalogSortSelected(CatalogSort.Rating)
        advanceUntilIdle()
        viewModel.onCatalogSortSelected(CatalogSort.Rating)
        viewModel.onEndReached()
        advanceUntilIdle()

        assertEquals(listOf(1, 1, 2), repository.movieRequests)
        assertEquals(
            listOf(CatalogSort.Added, CatalogSort.Rating, CatalogSort.Rating),
            repository.movieSorts,
        )
        assertEquals(
            CatalogSort.Rating,
            viewModel.uiState.value.modeData(HomeFeedMode.Movies).catalogSort,
        )
        assertEquals(listOf(rankedMovie, secondMovie), viewModel.uiState.value.movieItems)
    }

    @Test
    fun onCatalogSortSelected_inSeriesMode_reloadsAndKeepsMovieSortSeparate() =
        runTest(dispatcher) {
            val firstSeries = summary(detailsUrl = "https://www.lostfilm.today/series/First")
            val rankedSeries = summary(detailsUrl = "https://www.lostfilm.today/series/Ranked")
            val secondSeries = summary(detailsUrl = "https://www.lostfilm.today/series/Second")
            val repository = FakeLostFilmRepository(
                pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
                seriesResults = mutableMapOf(
                    1 to PageState.Content(1, listOf(firstSeries), true, false),
                    2 to PageState.Content(2, listOf(secondSeries), false, false),
                ),
            )
            val viewModel = createViewModel(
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
    fun favoritesCanSwitchBetweenEpisodesAndPagedSeries() = runTest(dispatcher) {
        val episode =
            summary(detailsUrl = "https://www.lostfilm.today/series/First/season_1/episode_1/")
        val first = summary(detailsUrl = "https://www.lostfilm.today/series/First")
        val second = summary(detailsUrl = "https://www.lostfilm.today/series/Second")
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
            favoriteReleaseResults = MutableList(2) {
                FavoriteReleasesResult.Success(listOf(episode))
            },
            seriesResults = mutableMapOf(
                1 to PageState.Content(1, listOf(first), true, false),
                2 to PageState.Content(2, listOf(second), false, false),
            ),
        )
        val prefsName = "home-favorites-view-mode"
        val viewModel = createViewModel(
            repository,
            SavedStateHandle(),
            initialFavoritesRailVisible = true,
            initialSelectedMode = HomeFeedMode.Favorites,
            ioDispatcher = dispatcher,
            prefsName = prefsName,
        )
        viewModel.onStart()
        advanceUntilIdle()
        assertEquals(listOf(episode), viewModel.uiState.value.favoriteItems)

        viewModel.onFavoriteSeriesSelected(true)
        advanceUntilIdle()
        assertEquals(listOf(first), viewModel.uiState.value.favoriteItems)
        val recreated = createViewModel(
            repository,
            SavedStateHandle(),
            initialFavoritesRailVisible = true,
            initialSelectedMode = HomeFeedMode.Favorites,
            ioDispatcher = dispatcher,
            prefsName = prefsName,
            reusePreferences = true,
        )
        assertTrue(recreated.uiState.value.showFavoriteSeries)
        viewModel.onEndReached()
        advanceUntilIdle()
        assertEquals(listOf(first, second), viewModel.uiState.value.favoriteItems)
        assertEquals(
            listOf(SeriesStatus.Favorites, SeriesStatus.Favorites),
            repository.seriesStatuses.filter {
                it ==
                    SeriesStatus.Favorites
            },
        )

        val settingsPreferences = checkNotNull(lastHomePreferencesStore)
        settingsPreferences.writeHomeFavoriteSeriesEnabled(false)
        viewModel.onResume()
        advanceUntilIdle()
        assertEquals(listOf(episode), viewModel.uiState.value.favoriteItems)
    }

    @Test
    fun favoriteSeriesSortingReloadsTheFavoriteCatalogAndPersistsTheChoice() = runTest(dispatcher) {
        val first = summary(detailsUrl = "https://www.lostfilm.today/series/First")
        val second = summary(detailsUrl = "https://www.lostfilm.today/series/Second")
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
            seriesResults = mutableMapOf(
                1 to PageState.Content(1, listOf(first), true, false),
                2 to PageState.Content(2, listOf(second), false, false),
            ),
        )
        val viewModel = createViewModel(
            repository,
            SavedStateHandle(),
            initialFavoritesRailVisible = true,
            initialSelectedMode = HomeFeedMode.Favorites,
            ioDispatcher = dispatcher,
        )
        viewModel.onStart()
        viewModel.onFavoriteSeriesSelected(true)
        advanceUntilIdle()
        repository.seriesRequests.clear()
        repository.seriesStatuses.clear()

        val sorts =
            listOf(
                CatalogSort.Newest,
                CatalogSort.Added,
                CatalogSort.Rating,
                CatalogSort.Alphabetical,
            )
        for (sort in sorts) {
            viewModel.onCatalogSortSelected(sort)
            advanceUntilIdle()
        }
        viewModel.onEndReached()
        advanceUntilIdle()
        awaitStoreValue {
            checkNotNull(lastHomePreferencesStore).readCatalogSort(HomeFeedMode.Favorites) ==
                CatalogSort.Alphabetical
        }

        assertEquals(
            sorts.map {
                1 to it
            } + (2 to CatalogSort.Alphabetical),
            repository.seriesRequests,
        )
        assertTrue(repository.seriesStatuses.all { it == SeriesStatus.Favorites })
        assertEquals(listOf(first, second), viewModel.uiState.value.favoriteItems)
        assertEquals(
            CatalogSort.Alphabetical,
            checkNotNull(lastHomePreferencesStore).readCatalogSort(HomeFeedMode.Favorites),
        )
    }

    @Test
    fun onSeriesStatusSelected_favoritesUsesCatalogPagingAndReloadsAfterMutation() =
        runTest(dispatcher) {
            val series = summary(detailsUrl = "https://www.lostfilm.today/series/First")
            val repository = FakeLostFilmRepository(
                pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
                seriesResults = mutableMapOf(
                    1 to PageState.Content(1, listOf(series), true, false),
                    2 to PageState.Content(2, emptyList(), false, false),
                ),
            )
            val viewModel = createViewModel(
                repository = repository,
                savedStateHandle = SavedStateHandle(),
                initialSelectedMode = HomeFeedMode.Series,
                ioDispatcher = dispatcher,
            )
            viewModel.onStart()
            advanceUntilIdle()
            viewModel.onSeriesStatusSelected(SeriesStatus.Favorites)
            advanceUntilIdle()
            viewModel.onEndReached()
            advanceUntilIdle()
            viewModel.onFavoriteStateChanged(series.detailsUrl, isFavorite = false)
            advanceUntilIdle()

            assertEquals(listOf(1, 1, 2, 1), repository.seriesRequests.map { it.first })
            assertEquals(
                listOf(SeriesStatus.All) + List(3) {
                    SeriesStatus.Favorites
                },
                repository.seriesStatuses,
            )
        }

    @Test
    fun onSeriesStatusSelected_usesCompletionDateAndKeepsStatusWhenPaging() = runTest(dispatcher) {
        val series = summary(detailsUrl = "https://www.lostfilm.today/series/First")
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
            seriesResults = mutableMapOf(
                1 to PageState.Content(1, listOf(series), true, false),
                2 to PageState.Content(2, emptyList(), false, false),
            ),
        )
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            initialSelectedMode = HomeFeedMode.Series,
            ioDispatcher = dispatcher,
        )
        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onSeriesStatusSelected(SeriesStatus.Completed)
        advanceUntilIdle()
        viewModel.onEndReached()
        advanceUntilIdle()
        viewModel.onSeriesStatusSelected(SeriesStatus.Ongoing)
        advanceUntilIdle()

        assertEquals(
            listOf(
                1 to CatalogSort.Added,
                1 to CatalogSort.CompletionDate,
                2 to CatalogSort.CompletionDate,
                1 to CatalogSort.Newest,
            ),
            repository.seriesRequests,
        )
        assertEquals(
            listOf(
                SeriesStatus.All,
                SeriesStatus.Completed,
                SeriesStatus.Completed,
                SeriesStatus.Ongoing,
            ),
            repository.seriesStatuses,
        )
    }

    @Test
    fun onEndReached_inFavoritesMode_loadsNextFavoritePage() = runTest(dispatcher) {
        val firstFavorite =
            summary(detailsUrl = "https://www.lostfilm.today/series/favorite/season_1/episode_1/")
        val secondFavorite = summary(
            detailsUrl = "https://www.lostfilm.today/series/favorite/season_1/episode_2/",
            titleRu = "Favorite 2",
        )
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to
                    PageState.Content(
                        pageNumber = 1,
                        items = emptyList(),
                        hasNextPage = false,
                        isStale = false,
                    ),
            ),
            favoriteReleaseResults = mutableListOf(
                FavoriteReleasesResult.Success(
                    items = listOf(firstFavorite),
                    pageNumber = 1,
                    hasNextPage = true,
                ),
                FavoriteReleasesResult.Success(
                    items = listOf(secondFavorite),
                    pageNumber = 2,
                    hasNextPage = false,
                ),
            ),
        )
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            initialSelectedMode = HomeFeedMode.Favorites,
            initialFavoritesRailVisible = true,
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onEndReached()
        advanceUntilIdle()

        assertEquals(listOf(1, 2), repository.favoriteReleaseRequests)
        assertEquals(listOf(firstFavorite, secondFavorite), viewModel.uiState.value.favoriteItems)
        assertFalse(viewModel.uiState.value.isFavoritesPaging)
        assertFalse(viewModel.uiState.value.favoritesHasNextPage)
    }

    @Test
    fun onPagingRetry_inMoviesMode_retriesSoftMoviePagingError() = runTest(dispatcher) {
        val firstMovie = summary(detailsUrl = "https://www.lostfilm.today/movies/Dune_Part_Three")
        val secondMovie = summary(detailsUrl = "https://www.lostfilm.today/movies/Frankenstein")
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to
                    PageState.Content(
                        pageNumber = 1,
                        items = emptyList(),
                        hasNextPage = false,
                        isStale = false,
                    ),
            ),
            movieResults = mutableMapOf(
                1 to
                    PageState.Content(
                        pageNumber = 1,
                        items = listOf(firstMovie),
                        hasNextPage = true,
                        isStale = false,
                    ),
                2 to PageState.Error(pageNumber = 2, message = "Не удалось догрузить фильмы"),
            ),
        )
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            initialSelectedMode = HomeFeedMode.Movies,
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onEndReached()
        advanceUntilIdle()

        assertEquals(
            "Не удалось догрузить фильмы",
            viewModel.uiState.value.moviesPagingErrorMessage,
        )

        repository.movieResults[2] = PageState.Content(
            pageNumber = 2,
            items = listOf(secondMovie),
            hasNextPage = false,
            isStale = false,
        )
        repository.movieRequests.clear()
        viewModel.onPagingRetry()
        advanceUntilIdle()

        assertEquals(listOf(2), repository.movieRequests)
        assertEquals(null, viewModel.uiState.value.moviesPagingErrorMessage)
        assertEquals(listOf(firstMovie, secondMovie), viewModel.uiState.value.movieItems)
    }

    @Test
    fun onPagingRetry_loadsNextPageWhenSoftPagingErrorPresent() = runTest(dispatcher) {
        val firstItem =
            summary(detailsUrl = "https://www.lostfilm.today/series/a/season_1/episode_1/")
        val secondItem = summary(
            detailsUrl = "https://www.lostfilm.today/series/b/season_1/episode_1/",
            titleRu = "Другой сериал",
        )
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(firstItem),
                    hasNextPage = true,
                    isStale = false,
                    pagingErrorMessage = "Не удалось догрузить страницу",
                ),
                2 to PageState.Content(
                    pageNumber = 2,
                    items = listOf(firstItem, secondItem),
                    hasNextPage = false,
                    isStale = false,
                ),
            ),
        )
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()

        assertEquals("Не удалось догрузить страницу", viewModel.uiState.value.pagingErrorMessage)

        repository.pageRequests.clear()
        viewModel.onPagingRetry()
        advanceUntilIdle()

        assertEquals(listOf(2), repository.pageRequests)
        assertEquals(null, viewModel.uiState.value.pagingErrorMessage)
    }

    @Test
    fun onItemWatched_marksExistingItemAndSelectedCardImmediately() = runTest(dispatcher) {
        val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(summary(detailsUrl = detailsUrl)),
                    hasNextPage = true,
                    isStale = false,
                ),
            ),
        )
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onItemFocused(detailsUrl)

        viewModel.onItemWatchedStateChanged(detailsUrl, isWatched = true)

        assertTrue(viewModel.uiState.value.items.single().isWatched)
        assertTrue(viewModel.uiState.value.selectedItem?.isWatched == true)
    }

    @Test
    fun onItemWatchedStateChanged_unmarksExistingItemAndSelectedCardImmediately() =
        runTest(dispatcher) {
            val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
            val repository = FakeLostFilmRepository(
                pageResults = mapOf(
                    1 to PageState.Content(
                        pageNumber = 1,
                        items = listOf(summary(detailsUrl = detailsUrl, isWatched = true)),
                        hasNextPage = true,
                        isStale = false,
                    ),
                ),
            )
            val viewModel = createViewModel(
                repository = repository,
                savedStateHandle = SavedStateHandle(),
                ioDispatcher = dispatcher,
            )

            viewModel.onStart()
            advanceUntilIdle()
            viewModel.onItemFocused(detailsUrl)

            viewModel.onItemWatchedStateChanged(detailsUrl, isWatched = false)

            assertFalse(viewModel.uiState.value.items.single().isWatched)
            assertTrue(viewModel.uiState.value.selectedItem?.isWatched == false)
        }

    @Test
    fun onStart_whenFavoritesRailVisible_loadsFavoritesRailAfterMainRail() = runTest(dispatcher) {
        val allNewItem =
            summary(detailsUrl = "https://www.lostfilm.today/series/main/season_1/episode_1/")
        val favoriteItem = summary(
            detailsUrl = "https://www.lostfilm.today/series/favorite/season_4/episode_7/",
            titleRu = "Любимый сериал",
        )
        val repository = FakeLostFilmRepository(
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
        val viewModel = createViewModel(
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
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(
                        summary(
                            detailsUrl = "https://www.lostfilm.today/series/main/season_1/episode_1/",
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
        val viewModel = createViewModel(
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
    fun onFavoritesRailVisibilityChanged_afterStart_loadsFeed_andCanHideRailAgain() =
        runTest(dispatcher) {
            val favoriteItem = summary(
                detailsUrl = "https://www.lostfilm.today/series/favorite/season_4/episode_7/",
                titleRu = "Любимый сериал",
            )
            val repository = FakeLostFilmRepository(
                pageResults = mapOf(
                    1 to PageState.Content(
                        pageNumber = 1,
                        items = listOf(
                            summary(
                                detailsUrl = "https://www.lostfilm.today/series/main/season_1/episode_1/",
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
            val viewModel = createViewModel(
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
    fun onFavoriteContentInvalidated_reloadsVisibleFavoritesRail() = runTest(dispatcher) {
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(
                        summary(
                            detailsUrl = "https://www.lostfilm.today/series/main/season_1/episode_1/",
                        ),
                    ),
                    hasNextPage = false,
                    isStale = false,
                ),
            ),
            favoriteReleaseResults = mutableListOf(
                FavoriteReleasesResult.Success(
                    listOf(
                        summary(
                            detailsUrl = "https://www.lostfilm.today/series/favorite/season_4/episode_7/",
                            titleRu = "До обновления",
                        ),
                    ),
                ),
                FavoriteReleasesResult.Success(
                    listOf(
                        summary(
                            detailsUrl = "https://www.lostfilm.today/series/favorite/season_4/episode_8/",
                            titleRu = "После обновления",
                        ),
                    ),
                ),
            ),
        )
        val viewModel = createViewModel(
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
    fun onFavoriteStateChanged_removesFavoriteSeriesImmediately_beforeBackgroundReloadFinishes() =
        runTest(dispatcher) {
            val favoriteRailItem = summary(
                detailsUrl = "https://www.lostfilm.today/series/favorite/season_4/episode_8/",
                titleRu = "Любимый сериал",
            )
            val repository = FakeLostFilmRepository(
                pageResults = mapOf(
                    1 to PageState.Content(
                        pageNumber = 1,
                        items = listOf(
                            summary(
                                detailsUrl = "https://www.lostfilm.today/series/main/season_1/episode_1/",
                            ),
                            summary(
                                detailsUrl = "https://www.lostfilm.today/series/favorite/season_4/episode_8/",
                            ),
                        ),
                        hasNextPage = false,
                        isStale = false,
                    ),
                ),
                favoriteReleaseResults = mutableListOf(
                    FavoriteReleasesResult.Success(listOf(favoriteRailItem)),
                    FavoriteReleasesResult.Success(emptyList()),
                ),
            )
            val viewModel = createViewModel(
                repository = repository,
                savedStateHandle = SavedStateHandle(),
                initialFavoritesRailVisible = true,
                ioDispatcher = dispatcher,
            )

            viewModel.onStart()
            advanceUntilIdle()

            viewModel.onFavoriteStateChanged(
                detailsUrl = "https://www.lostfilm.today/series/favorite/season_1/episode_1/",
                isFavorite = false,
            )

            assertTrue(viewModel.uiState.value.favoriteItems.isEmpty())
            assertEquals(HomeModeContentState.Empty, viewModel.uiState.value.favoritesModeState)

            advanceUntilIdle()

            assertEquals(2, repository.favoriteReleaseCalls)
            assertTrue(viewModel.uiState.value.favoriteItems.isEmpty())
        }

    @Test
    fun onFavoriteStateChanged_addsMatchingAllNewSeriesImmediately_beforeBackgroundReloadFinishes() =
        runTest(dispatcher) {
            val addedAllNewItem = summary(
                detailsUrl = "https://www.lostfilm.today/series/favorite/season_4/episode_8/",
                titleRu = "Любимый сериал",
            )
            val repository = FakeLostFilmRepository(
                pageResults = mapOf(
                    1 to PageState.Content(
                        pageNumber = 1,
                        items = listOf(
                            summary(
                                detailsUrl = "https://www.lostfilm.today/series/main/season_1/episode_1/",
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
            val viewModel = createViewModel(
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
    fun onStart_withPersistedFavoritesMode_keepsFavoritesSelected_andLoadsFavoritesEagerly() =
        runTest(dispatcher) {
            val favoriteItem = summary(
                detailsUrl = "https://www.lostfilm.today/series/favorite/season_4/episode_7/",
                titleRu = "Любимый сериал",
            )
            val repository = FakeLostFilmRepository(
                pageResults = mapOf(
                    1 to PageState.Content(
                        pageNumber = 1,
                        items = listOf(
                            summary(
                                detailsUrl = "https://www.lostfilm.today/series/main/season_1/episode_1/",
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
            val viewModel = createViewModel(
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
    fun onStart_withPersistedFavoritesMode_andMissingSession_keepsFavoritesSelectedInLoginRequiredState() =
        runTest(dispatcher) {
            val repository = FakeLostFilmRepository(
                pageResults = mapOf(
                    1 to PageState.Content(
                        pageNumber = 1,
                        items = listOf(
                            summary(
                                detailsUrl = "https://www.lostfilm.today/series/main/season_1/episode_1/",
                            ),
                        ),
                        hasNextPage = false,
                        isStale = false,
                    ),
                ),
                favoriteReleaseResults = mutableListOf(
                    FavoriteReleasesResult.Unavailable("Войдите в LostFilm"),
                ),
            )
            val viewModel = createViewModel(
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
                HomeModeContentState.LoginRequired("Войдите в LostFilm"),
                viewModel.uiState.value.favoritesModeState,
            )
        }

    @Test
    fun onModeSelected_restoresRememberedCardPerMode() = runTest(dispatcher) {
        val allNewFirst =
            summary(detailsUrl = "https://www.lostfilm.today/series/main/season_1/episode_1/")
        val allNewSecond = summary(
            detailsUrl = "https://www.lostfilm.today/series/main/season_1/episode_2/",
            titleRu = "Второй релиз",
        )
        val favoriteFirst = summary(
            detailsUrl = "https://www.lostfilm.today/series/favorite/season_4/episode_7/",
            titleRu = "Любимый сериал",
        )
        val favoriteSecond = summary(
            detailsUrl = "https://www.lostfilm.today/series/favorite/season_4/episode_8/",
            titleRu = "Любимый сериал 2",
        )
        val repository = FakeLostFilmRepository(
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
        val viewModel = createViewModel(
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
        val first =
            summary(detailsUrl = "https://www.lostfilm.today/series/main/season_1/episode_1/")
        val second = summary(
            detailsUrl = "https://www.lostfilm.today/series/main/season_1/episode_2/",
            titleRu = "Второй релиз",
        )
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(first, second),
                    hasNextPage = false,
                    isStale = false,
                ),
            ),
        )
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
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
        uiStateJob.cancel()
    }

    @Test
    fun onFavoritesModeAvailabilityChanged_whenFavoritesSelected_fallsBackToAllNew_andPersistsFallback() =
        runTest(dispatcher) {
            val repository = FakeLostFilmRepository(
                pageResults = mapOf(
                    1 to PageState.Content(
                        pageNumber = 1,
                        items = listOf(
                            summary(
                                detailsUrl = "https://www.lostfilm.today/series/main/season_1/episode_1/",
                            ),
                        ),
                        hasNextPage = false,
                        isStale = false,
                    ),
                ),
                favoriteReleaseResults = mutableListOf(
                    FavoriteReleasesResult.Success(
                        listOf(
                            summary(
                                detailsUrl = "https://www.lostfilm.today/series/favorite/season_4/episode_7/",
                                titleRu = "Любимый сериал",
                            ),
                        ),
                    ),
                ),
            )
            val viewModel = createViewModel(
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

    @Test
    fun onStart_withCache_emitsStaleFirstThenFresh() = runTest(dispatcher) {
        // SharedFlow даёт тесту контроль над таймингом эмиссий:
        // сначала отправляем cache, проверяем промежуточное состояние,
        // затем отправляем fresh и проверяем финальное.
        val sharedFlow = MutableSharedFlow<PageState>(replay = 0, extraBufferCapacity = 4)
        val cachedItem =
            summary(detailsUrl = "https://www.lostfilm.today/series/cached/season_1/episode_1/")
        val freshItem =
            summary(detailsUrl = "https://www.lostfilm.today/series/fresh/season_1/episode_1/")
        val repository = FakeLostFilmRepository(
            pageResults = emptyMap(),
            observePageFlows = mapOf(1 to sharedFlow),
        )
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()

        // 1. Cache-эмиссия: показываем stale-контент, скелетон НЕ показывается.
        sharedFlow.tryEmit(
            PageState.Content(
                pageNumber = 1,
                items = listOf(cachedItem),
                hasNextPage = true,
                isStale = true,
            ),
        )
        advanceUntilIdle()

        val afterCache = viewModel.uiState.value
        assertEquals(listOf(cachedItem), afterCache.items)
        assertFalse(afterCache.isInitialLoading)
        assertNull(afterCache.fullScreenErrorMessage)
        assertTrue(afterCache.allNewModeState is HomeModeContentState.Content)
        assertEquals(
            HomeModeContentState.Content(listOf(cachedItem)),
            afterCache.allNewModeState,
        )
        assertEquals(listOf(1), repository.observePageCalls)

        // 2. Fresh-эмиссия: заменяет items, lastAllNewRefreshAt обновляется.
        sharedFlow.tryEmit(
            PageState.Content(
                pageNumber = 1,
                items = listOf(freshItem),
                hasNextPage = true,
                isStale = false,
            ),
        )
        advanceUntilIdle()

        val afterFresh = viewModel.uiState.value
        assertEquals(listOf(freshItem), afterFresh.items)
        assertFalse(afterFresh.isInitialLoading)
        assertNull(afterFresh.fullScreenErrorMessage)
        assertEquals(listOf(1), repository.observePageCalls)
    }

    @Test
    fun onStart_withEmptyCache_emitsOnlyFresh() = runTest(dispatcher) {
        val freshItem =
            summary(detailsUrl = "https://www.lostfilm.today/series/fresh/season_1/episode_1/")
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(freshItem),
                    hasNextPage = true,
                    isStale = false,
                ),
            ),
        )
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()

        // Без кастомного flow observePage fallback'ит на однократный loadPage —
        // ведёт себя как до изменений: спиннер, потом данные.
        assertEquals(listOf(freshItem), viewModel.uiState.value.items)
        assertFalse(viewModel.uiState.value.isInitialLoading)
        assertNull(viewModel.uiState.value.fullScreenErrorMessage)
        assertEquals(listOf(1), repository.pageRequests)
        assertEquals(listOf(1), repository.observePageCalls)
    }

    @Test
    fun onStart_whenNetworkFailsAfterCache_keepsCachedItems() = runTest(dispatcher) {
        val cachedItem =
            summary(detailsUrl = "https://www.lostfilm.today/series/cached/season_1/episode_1/")
        val repository = FakeLostFilmRepository(
            pageResults = emptyMap(),
            observePageEmissions = mapOf(
                1 to listOf(
                    PageState.Content(
                        pageNumber = 1,
                        items = listOf(cachedItem),
                        hasNextPage = true,
                        isStale = true,
                    ),
                    PageState.Error(pageNumber = 1, message = "Сеть недоступна"),
                ),
            ),
        )
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        // Кэш остаётся на экране, fullScreenErrorMessage не выставляется
        // (иначе UI решит, что данных нет), только pagingErrorMessage для индикации.
        assertEquals(listOf(cachedItem), state.items)
        assertFalse(state.isInitialLoading)
        assertNull(state.fullScreenErrorMessage)
        assertEquals("Сеть недоступна", state.pagingErrorMessage)
        assertTrue(state.allNewModeState is HomeModeContentState.Content)
    }

    @Test
    fun loadPage_paginationUsesObservePage() = runTest(dispatcher) {
        val firstPageItem =
            summary(detailsUrl = "https://www.lostfilm.today/series/page1/season_1/episode_1/")
        val secondPageItem =
            summary(detailsUrl = "https://www.lostfilm.today/series/page2/season_1/episode_1/")
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(firstPageItem),
                    hasNextPage = true,
                    isStale = false,
                ),
                2 to PageState.Content(
                    pageNumber = 2,
                    items = listOf(firstPageItem, secondPageItem),
                    hasNextPage = true,
                    isStale = false,
                ),
            ),
        )
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()
        // observePage был вызван для page=1 (onStart).
        assertEquals(listOf(1), repository.observePageCalls)
        assertEquals(listOf(1), repository.pageRequests)

        // Пагинация тоже идёт через observePage.
        viewModel.onEndReached()
        advanceUntilIdle()

        assertEquals(listOf(1, 2), repository.observePageCalls)
        assertEquals(listOf(1, 2), repository.pageRequests)
        assertEquals(listOf(firstPageItem, secondPageItem), viewModel.uiState.value.items)
    }

    @Test
    fun paging_staleCacheEmission_keepsSpinnerAndItemsUntilFreshPage() = runTest(dispatcher) {
        // SharedFlow даёт контроль над таймингом: stale-кэш и свежая страница
        // приходят в разные моменты, между ними состояние можно проверить.
        val pageTwoFlow = MutableSharedFlow<PageState>(replay = 0, extraBufferCapacity = 4)
        val firstPageItem = summary("https://www.lostfilm.today/series/q1/season_1/episode_1/")
        val secondPageItem = summary("https://www.lostfilm.today/series/q2/season_1/episode_1/")
        val staleCachedItem = summary("https://www.lostfilm.today/series/q1/season_1/episode_9/")
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(firstPageItem),
                    hasNextPage = true,
                    isStale = false,
                ),
            ),
            observePageFlows = mapOf(2 to pageTwoFlow),
        )
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onEndReached()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isPaging)

        // Stale-кэш без pagingErrorMessage — не новые данные: список и спиннер
        // не должны меняться. Состав отличается от текущего, поэтому при
        // применении эмиссии ассерты поймали бы регресс.
        pageTwoFlow.tryEmit(
            PageState.Content(
                pageNumber = 2,
                items = listOf(firstPageItem, staleCachedItem),
                hasNextPage = true,
                isStale = true,
            ),
        )
        advanceUntilIdle()

        assertTrue(
            "Спиннер пагинации должен остаться до свежей страницы",
            viewModel.uiState.value.isPaging,
        )
        assertEquals(listOf(firstPageItem), viewModel.uiState.value.items)

        pageTwoFlow.tryEmit(
            PageState.Content(
                pageNumber = 2,
                items = listOf(firstPageItem, secondPageItem),
                hasNextPage = false,
                isStale = false,
            ),
        )
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isPaging)
        assertEquals(listOf(firstPageItem, secondPageItem), viewModel.uiState.value.items)
    }

    @Test
    fun paging_staleCacheOnlyEmission_clearsSpinnerWhenFlowCompletes() = runTest(dispatcher) {
        val firstPageItem = summary("https://www.lostfilm.today/series/w1/season_1/episode_1/")
        val staleCachedItem = summary("https://www.lostfilm.today/series/w1/season_1/episode_9/")
        // Поток второй страницы отдаёт только stale-кэш и сразу завершается:
        // свежей эмиссии не будет, значит спиннер обязан погасить finally.
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(firstPageItem),
                    hasNextPage = true,
                    isStale = false,
                ),
            ),
            observePageEmissions = mapOf(
                2 to listOf(
                    PageState.Content(
                        pageNumber = 2,
                        items = listOf(firstPageItem, staleCachedItem),
                        hasNextPage = true,
                        isStale = true,
                    ),
                ),
            ),
        )
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onEndReached()
        advanceUntilIdle()

        assertFalse(
            "Спиннер не должен крутиться вечно после завершения потока",
            viewModel.uiState.value.isPaging,
        )
        assertEquals(listOf(firstPageItem), viewModel.uiState.value.items)
        assertNull(viewModel.uiState.value.pagingErrorMessage)
    }

    @Test
    fun paging_staleCacheWithErrorMessage_isAppliedSoUserCanRetry() = runTest(dispatcher) {
        // Оффлайн-пагинация: fallbackPageState отдаёт stale-кэш вместе с
        // pagingErrorMessage. Такую эмиссию пропускать нельзя — иначе пользователь
        // не видит ошибку, а onPagingRetry выходит по null-сообщению.
        val pageTwoFlow = MutableSharedFlow<PageState>(replay = 0, extraBufferCapacity = 4)
        val firstPageItem = summary("https://www.lostfilm.today/series/e1/season_1/episode_1/")
        val cachedSecondPageItem =
            summary("https://www.lostfilm.today/series/e2/season_1/episode_1/")
        val retriedPageItem = summary("https://www.lostfilm.today/series/e3/season_1/episode_1/")
        val repository = FakeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(firstPageItem),
                    hasNextPage = true,
                    isStale = false,
                ),
                // Номер повтора НЕ проверяем: из-за известной проблемы
                // «retry re-requests the wrong page» (nextPage = pageNumber + 1
                // после неудачной страницы) он равен 3, а не 2. Здесь нужен лишь
                // результат, чтобы повторный collect не упал в fake.
                3 to PageState.Content(
                    pageNumber = 3,
                    items = listOf(firstPageItem, cachedSecondPageItem, retriedPageItem),
                    hasNextPage = false,
                    isStale = false,
                ),
            ),
            observePageFlows = mapOf(2 to pageTwoFlow),
        )
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onEndReached()
        advanceUntilIdle()

        pageTwoFlow.tryEmit(
            PageState.Content(
                pageNumber = 2,
                items = listOf(firstPageItem, cachedSecondPageItem),
                hasNextPage = true,
                isStale = true,
                pagingErrorMessage = "Unable to load page 2",
            ),
        )
        advanceUntilIdle()

        // Эмиссия применена: мягкая ошибка видна, список заменён кэшем, спиннер погашен.
        assertEquals("Unable to load page 2", viewModel.uiState.value.pagingErrorMessage)
        assertEquals(listOf(firstPageItem, cachedSecondPageItem), viewModel.uiState.value.items)
        assertFalse(viewModel.uiState.value.isPaging)

        val callsBeforeRetry = repository.observePageCalls.size
        viewModel.onPagingRetry()
        advanceUntilIdle()

        // Главная проверка: повтор действительно собрал поток заново. Если бы
        // onPagingRetry вышел по null-сообщению, observePageCalls не вырос бы.
        assertEquals(callsBeforeRetry + 1, repository.observePageCalls.size)
        // Повтор дошёл до данных и снял ошибку.
        assertEquals(
            listOf(firstPageItem, cachedSecondPageItem, retriedPageItem),
            viewModel.uiState.value.items,
        )
        assertNull(viewModel.uiState.value.pagingErrorMessage)
    }

    @Test
    fun paging_cancelsFirstPageStream_soLatePosterEmissionCannotRevertItems() =
        runTest(dispatcher) {
            // Первая страница долго стримит постеры. Пользователь докручивает ленту
            // до конца и включает пагинацию, после чего приходит ещё один постер
            // первой страницы. Он не должен откатывать список к первой странице.
            val pageOneFlow = MutableSharedFlow<PageState>(replay = 0, extraBufferCapacity = 8)
            val firstPagePlaceholder = summary(
                "https://www.lostfilm.today/series/c1/season_1/episode_1/",
            ).copy(posterUrl = "")
            val firstPageWithPoster = firstPagePlaceholder.copy(
                posterUrl = "https://image.tmdb.org/t/p/w780/c1.jpg",
            )
            val firstPageSecondPoster = firstPagePlaceholder.copy(
                posterUrl = "https://image.tmdb.org/t/p/w780/c1b.jpg",
            )
            val secondPageItem = summary("https://www.lostfilm.today/series/c2/season_1/episode_1/")
            val repository = FakeLostFilmRepository(
                observePageFlows = mapOf(1 to pageOneFlow),
                observePageEmissions = mapOf(
                    2 to listOf(
                        PageState.Content(
                            pageNumber = 2,
                            items = listOf(firstPageWithPoster, secondPageItem),
                            hasNextPage = false,
                            isStale = false,
                        ),
                    ),
                ),
            )
            val viewModel = createViewModel(
                repository = repository,
                savedStateHandle = SavedStateHandle(),
                ioDispatcher = dispatcher,
            )

            viewModel.onStart()
            advanceUntilIdle()

            // Свежая первая страница без постеров, затем первый постер приехал.
            pageOneFlow.tryEmit(
                PageState.Content(
                    pageNumber = 1,
                    items = listOf(firstPagePlaceholder),
                    hasNextPage = true,
                    isStale = false,
                ),
            )
            advanceUntilIdle()
            pageOneFlow.tryEmit(
                PageState.Content(
                    pageNumber = 1,
                    items = listOf(firstPageWithPoster),
                    hasNextPage = true,
                    isStale = false,
                ),
            )
            advanceUntilIdle()

            assertEquals(listOf(firstPageWithPoster), viewModel.uiState.value.items)
            assertEquals(2, viewModel.uiState.value.nextPage)

            // Пагинация: страница 2 применяется поверх первой.
            viewModel.onEndReached()
            advanceUntilIdle()

            assertEquals(listOf(firstPageWithPoster, secondPageItem), viewModel.uiState.value.items)
            assertEquals(3, viewModel.uiState.value.nextPage)

            // Поздняя эмиссия первой страницы уже не должна ничего трогать: её сборщик
            // отменён при старте пагинации.
            pageOneFlow.tryEmit(
                PageState.Content(
                    pageNumber = 1,
                    items = listOf(firstPageWithPoster, firstPageSecondPoster),
                    hasNextPage = true,
                    isStale = false,
                ),
            )
            advanceUntilIdle()

            assertEquals(
                "Поздняя эмиссия первой страницы не должна откатывать загруженную вторую",
                listOf(firstPageWithPoster, secondPageItem),
                viewModel.uiState.value.items,
            )
            assertEquals(3, viewModel.uiState.value.nextPage)
            assertFalse(viewModel.uiState.value.isPaging)
        }

    @Test
    fun homeChannelSync_doesNotBlockFeedWhileItRuns() = runTest(dispatcher) {
        // syncNow() в проде ждёт сеть на резолверах TMDB. Если он вызывается из
        // коллектора, emit не возвращается и поток ленты стоит на первой странице
        // без постеров. Здесь синхронизация заперта на гейте, а эмиссии страницы
        // идут через Channel: его можно закрыть, чтобы поток завершился.
        val pageOneChannel = Channel<PageState>(Channel.UNLIMITED)
        val syncGate = CompletableDeferred<Unit>()
        val syncStarted = CompletableDeferred<Unit>()
        val firstPageItem = summary(
            "https://www.lostfilm.today/series/s1/season_1/episode_1/",
        ).copy(posterUrl = "")
        val firstPageWithPoster = firstPageItem.copy(
            posterUrl = "https://image.tmdb.org/t/p/w780/s1.jpg",
        )
        val repository = FakeLostFilmRepository(
            observePageFlows = mapOf(1 to pageOneChannel.receiveAsFlow()),
        )
        var syncsCompleted = 0
        val viewModel = createViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            onChannelContentChanged = { syncsCompleted += 1 },
            onChannelSyncStarted = { syncStarted.complete(Unit) },
            channelSyncGate = syncGate,
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()

        // Свежая страница без постеров приехала, лента перерисовалась.
        pageOneChannel.send(
            PageState.Content(
                pageNumber = 1,
                items = listOf(firstPageItem),
                hasNextPage = false,
                isStale = false,
            ),
        )
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isInitialLoading)
        assertEquals(listOf(firstPageItem), viewModel.uiState.value.items)

        // Обогащение ещё идёт: постер приходит, пока синхронизация НЕ началась.
        pageOneChannel.send(
            PageState.Content(
                pageNumber = 1,
                items = listOf(firstPageWithPoster),
                hasNextPage = false,
                isStale = false,
            ),
        )
        advanceUntilIdle()

        assertFalse(
            "Синхронизация канала не должна была начаться до конца потока",
            syncStarted.isCompleted,
        )
        assertEquals(
            "Постер обязан применяться, даже если синхронизация канала ещё не стартовала",
            listOf(firstPageWithPoster),
            viewModel.uiState.value.items,
        )

        // Поток завершился — синхронизация стартовала, но заперта на гейте.
        pageOneChannel.close()
        advanceUntilIdle()

        assertTrue(
            "Синхронизация должна запускаться после завершения потока",
            syncStarted.isCompleted,
        )
        assertEquals("Пока гейт закрыт, синхронизация не завершена", 0, syncsCompleted)

        // Гейт открыт: синхронизация доходит до конца ровно один раз.
        syncGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, syncsCompleted)
    }

    @Test
    fun channelSync_isSkipped_whenFirstPageCollectionIsCancelledByPagination() =
        runTest(dispatcher) {
            // SharedFlow первой страницы сам не завершается, поэтому закрывает сбор
            // только отмена — пагинация отменяет allNewLoadJob. Именно этот путь
            // (onCompletion с cause != null) синхронизировать канал не должен: лента
            // недогружена. Поток, завершившийся нормально, эту ветку не задевает —
            // его закрывает onEndReached_doesNotTriggerChannelSyncForPagination.
            val pageOneFlow = MutableSharedFlow<PageState>(replay = 0, extraBufferCapacity = 4)
            val firstPageItem = summary("https://www.lostfilm.today/series/x1/season_1/episode_1/")
            val secondPageItem = summary("https://www.lostfilm.today/series/x2/season_1/episode_1/")
            val repository = FakeLostFilmRepository(
                observePageFlows = mapOf(1 to pageOneFlow),
                observePageEmissions = mapOf(
                    2 to listOf(
                        PageState.Content(
                            pageNumber = 2,
                            items = listOf(firstPageItem, secondPageItem),
                            hasNextPage = false,
                            isStale = false,
                        ),
                    ),
                ),
            )
            var channelSyncs = 0
            val viewModel = createViewModel(
                repository = repository,
                savedStateHandle = SavedStateHandle(),
                onChannelContentChanged = { channelSyncs += 1 },
                ioDispatcher = dispatcher,
            )

            viewModel.onStart()
            advanceUntilIdle()

            // Свежая страница 1 пришла: свежесть зафиксирована, но сбор ещё жив.
            pageOneFlow.tryEmit(
                PageState.Content(
                    pageNumber = 1,
                    items = listOf(firstPageItem),
                    hasNextPage = true,
                    isStale = false,
                ),
            )
            advanceUntilIdle()

            assertEquals(listOf(firstPageItem), viewModel.uiState.value.items)
            assertEquals(0, channelSyncs)

            // Пагинация отменяет сбор первой страницы — тот самый случай.
            viewModel.onEndReached()
            advanceUntilIdle()

            assertEquals(listOf(firstPageItem, secondPageItem), viewModel.uiState.value.items)
            assertEquals(
                "Отменённая загрузка первой страницы не должна синхронизировать канал",
                0,
                channelSyncs,
            )
        }
}

private fun awaitRealStoreValue(timeoutMs: Long = 5_000, read: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (!read()) {
        if (System.currentTimeMillis() > deadline) return
        Thread.sleep(10)
    }
}

private fun TestScope.awaitStoreValue(timeoutMs: Long = 5_000, read: () -> Boolean) {
    // Записи идут через реальный IO DataStore: advanceUntilIdle дренирует только
    // виртуальное время, а завершения IO возвращаются в очередь тест-диспетчера.
    // Поэтому крутим оба: дренируем scheduler и даём реальному IO время.
    val deadline = System.currentTimeMillis() + timeoutMs
    while (true) {
        advanceUntilIdle()
        if (read()) return
        // Если все виртуальные задачи выполнены, но реальный IO ещё не завершил
        // запись, scheduler снова пуст при следующем advanceUntilIdle — просто ждём.
        if (System.currentTimeMillis() > deadline) return
        Thread.sleep(10)
    }
}

private class FakeLostFilmRepository(
    private val pageResults: Map<Int, PageState> = emptyMap(),
    val movieResults: MutableMap<Int, PageState> = mutableMapOf(
        1 to
            PageState.Content(
                pageNumber = 1,
                items = emptyList(),
                hasNextPage = false,
                isStale = false,
            ),
    ),
    private val favoriteReleaseResults: MutableList<FavoriteReleasesResult> = mutableListOf(
        FavoriteReleasesResult.Unavailable(),
    ),
    /**
     * Кастомные flow для [observePage] (для тестов stale-while-revalidate).
     * Если для pageNumber нет записи, [observePage] возвращает однократный
     * вызов [loadPage] (как default-метод интерфейса).
     */
    val observePageFlows: Map<Int, Flow<PageState>> = emptyMap(),
    /**
     * Список эмиссий для [observePage] (для простых тестов с фиксированной
     * последовательностью cache → fresh). Удобнее [observePageFlows] когда не нужен
     * контроль тайминга между эмиссиями.
     */
    val observePageEmissions: Map<Int, List<PageState>> = emptyMap(),
    val seriesResults: MutableMap<Int, PageState> = mutableMapOf(),
    private val favoriteSeriesPaths: Set<String>? = null,
    private val favoritePathsGate: CompletableDeferred<Unit>? = null,
) : RepositoryFake() {
    override suspend fun loadFavoriteSeriesPaths(): Set<String>? {
        favoritePathsGate?.await()
        return favoriteSeriesPaths
    }

    val historyRequests = mutableListOf<WatchHistoryFilter>()
    val scheduleRequests = mutableListOf<Boolean>()

    override suspend fun loadWatchHistory(filter: WatchHistoryFilter): List<WatchHistoryEntry> {
        historyRequests += filter
        return emptyList()
    }

    override suspend fun loadSchedule(favoritesOnly: Boolean): ScheduleResult {
        scheduleRequests += favoritesOnly
        return ScheduleResult.Error("not needed")
    }

    val pageRequests = mutableListOf<Int>()
    val movieRequests = mutableListOf<Int>()
    val movieSorts = mutableListOf<CatalogSort>()
    val seriesRequests = mutableListOf<Pair<Int, CatalogSort>>()
    val seriesStatuses = mutableListOf<SeriesStatus>()
    val favoriteReleaseRequests = mutableListOf<Int>()
    var favoriteReleaseCalls = 0
    val observePageCalls = mutableListOf<Int>()

    override suspend fun loadPage(pageNumber: Int): PageState {
        pageRequests += pageNumber
        return checkNotNull(pageResults[pageNumber]) {
            "Missing fake result for page $pageNumber"
        }
    }

    override fun observePage(pageNumber: Int): Flow<PageState> {
        observePageCalls += pageNumber
        observePageFlows[pageNumber]?.let { return it }
        observePageEmissions[pageNumber]?.let { return it.asFlow() }
        // Fallback: однократный вызов loadPage, имитируя default-метод интерфейса.
        return flow { emit(loadPage(pageNumber)) }
    }

    override suspend fun loadMovies(pageNumber: Int, sort: CatalogSort): PageState {
        movieRequests += pageNumber
        movieSorts += sort
        return checkNotNull(movieResults[pageNumber]) {
            "Missing fake movie result for page $pageNumber"
        }
    }

    override suspend fun loadSeriesCatalog(
        pageNumber: Int,
        sort: CatalogSort,
        status: SeriesStatus,
    ): PageState {
        seriesRequests += pageNumber to sort
        seriesStatuses += status
        return seriesResults[pageNumber]
            ?: PageState.Error(pageNumber, "Каталог сериалов недоступен")
    }

    override suspend fun loadDetails(detailsUrl: String): DetailsResult = DetailsResult.Success(
        details = ReleaseDetails(
            detailsUrl = detailsUrl,
            kind = ReleaseKind.MOVIE,
            titleRu = "stub",
            seasonNumber = null,
            episodeNumber = null,
            releaseDateRu = "14 марта 2026",
            posterUrl = "",
            fetchedAt = 0L,
        ),
        isStale = false,
    )

    override suspend fun loadSeriesGuide(
        detailsUrl: String,
    ): com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult =
        com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult.Error("not needed")

    override suspend fun loadWatchedState(detailsUrl: String): Boolean? = null

    override suspend fun setEpisodeWatched(
        detailsUrl: String,
        playEpisodeId: String,
        targetWatched: Boolean,
    ): Boolean? = targetWatched

    override suspend fun setFavorite(
        detailsUrl: String,
        targetFavorite: Boolean,
    ): FavoriteMutationResult = FavoriteMutationResult.RequiresLogin()

    override fun observeFavoriteReleases(
        pageNumber: Int,
        filter: ReleaseWatchFilter,
    ): Flow<FavoriteReleasesResult> {
        favoriteReleaseCalls += 1
        favoriteReleaseRequests += pageNumber
        return flow {
            emit(
                favoriteReleaseResults.removeFirstOrNull() ?: FavoriteReleasesResult.Unavailable(),
            )
        }
    }

    override suspend fun invalidateCache() {}
}

private fun summary(
    detailsUrl: String,
    titleRu: String = "9-1-1",
    isWatched: Boolean = false,
): ReleaseSummary = ReleaseSummary(
    id = detailsUrl,
    kind = ReleaseKind.SERIES,
    titleRu = titleRu,
    episodeTitleRu = "Маменькин сынок",
    seasonNumber = 9,
    episodeNumber = 13,
    releaseDateRu = "14.03.2026",
    posterUrl = "https://www.lostfilm.today/Static/Images/362/Posters/image_s9.jpg",
    detailsUrl = detailsUrl,
    pageNumber = 1,
    positionInPage = 0,
    fetchedAt = 0L,
    isWatched = isWatched,
)

private val favoritesTestTime = java.time.Instant.parse("2026-03-14T12:00:00Z").toEpochMilli()

private var homePrefsCounter = 0
private var updatePrefsCounter = 0
private var lastHomePreferencesStore: PlaybackPreferencesStore? = null

private suspend fun createViewModel(
    repository: LostFilmRepository,
    savedStateHandle: SavedStateHandle,
    initialSelectedMode: HomeFeedMode = HomeFeedMode.AllNew,
    initialFavoritesRailVisible: Boolean = false,
    onChannelContentChanged: () -> Unit = {},
    onChannelSyncStarted: () -> Unit = {},
    channelSyncGate: CompletableDeferred<Unit>? = null,
    ioDispatcher: CoroutineDispatcher,
    clock: () -> Long = { System.currentTimeMillis() },
    prefsName: String = "home-view-model-test-${homePrefsCounter++}",
    reusePreferences: Boolean = false,
): HomeViewModel {
    val context = ApplicationProvider.getApplicationContext<Context>()
    if (!reusePreferences) context.deleteSharedPreferences(prefsName)
    val preferencesStore = PlaybackPreferencesStore(context, prefsName = prefsName)
    preferencesStore.awaitInitialRead()
    if (!reusePreferences) {
        preferencesStore.writeHomeSelectedFeedMode(initialSelectedMode)
        preferencesStore.writeHomeFavoritesRailEnabled(initialFavoritesRailVisible)
    }
    lastHomePreferencesStore = preferencesStore

    val updatePrefsName = "home-view-model-updates-${updatePrefsCounter++}"
    context.deleteSharedPreferences(updatePrefsName)
    val appUpdateCoordinator = AppUpdateCoordinator(
        installedVersion = "0.1.0",
        store = AppUpdateAvailabilityStore(context, prefsName = updatePrefsName),
        checkForUpdates = { AppUpdateInfo.UpToDate(installedVersion = "0.1.0") },
    )

    val homeChannelSyncManager = HomeChannelSyncManager(
        programSource = object : HomeChannelProgramSource {
            override suspend fun loadPrograms(
                mode: AndroidTvChannelMode,
                limit: Int,
            ): List<HomeChannelProgram> = emptyList()
        },
        preferences = object : HomeChannelPreferences {
            private var channelId: Long? = null

            override suspend fun readMode(): AndroidTvChannelMode = AndroidTvChannelMode.ALL_NEW

            override suspend fun readChannelId(): Long? = channelId

            override suspend fun writeChannelId(channelId: Long) {
                this.channelId = channelId
            }

            override suspend fun clearChannelId() {
                channelId = null
            }
        },
        publisher = object : HomeChannelPublisher {
            override suspend fun reconcile(
                mode: AndroidTvChannelMode,
                existingChannelId: Long?,
                programs: List<HomeChannelProgram>,
            ): HomeChannelPublisherResult {
                // channelSyncGate имитирует дорогую синхронизацию: в проде syncNow()
                // ждёт сеть на резолверах TMDB. Без гейта вызов мгновенный и
                // блокировку сбора проверить нечем.
                onChannelSyncStarted()
                channelSyncGate?.await()
                onChannelContentChanged()
                return HomeChannelPublisherResult(channelId = existingChannelId ?: 1L)
            }

            override suspend fun deleteChannel(channelId: Long) {
                onChannelContentChanged()
            }
        },
    )

    return HomeViewModel(
        repository = repository,
        favoritesRepository = repository as FavoritesRepository,
        savedStateHandle = savedStateHandle,
        preferencesStore = preferencesStore,
        homeChannelSyncManager = homeChannelSyncManager,
        appUpdateCoordinator = appUpdateCoordinator,
        ioDispatcher = ioDispatcher,
    ).apply {
        this.clock = clock
    }
}
