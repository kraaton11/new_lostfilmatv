package com.kraat.lostfilmnewtv.ui.home

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class HomeViewModelFavoritesTest {
    private val dispatcher = StandardTestDispatcher()

    @Test
    fun latestUnwatchedReplacesMarkedEpisodeAndRestoresItOnRemoval() = runTest(dispatcher) {
        val latest = homeSummary("/series/a/season_9/episode_13/")
        val older = homeSummary("/series/a/season_9/episode_12/").copy(episodeNumber = 12)
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
            favoriteReleaseResults = listOf(latest, latest, latest, older, latest)
                .map { FavoriteReleasesResult.Success(listOf(it)) }.toMutableList(),
        )
        val viewModel = createHomeViewModel(
            repository,
            SavedStateHandle(),
            initialFavoritesRailVisible = true,
            initialSelectedMode = HomeFeedMode.Favorites,
            ioDispatcher = dispatcher,
        )
        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onToggleFavoriteEpisodes()
        advanceUntilIdle()
        viewModel.onReleaseFilterSelected(ReleaseWatchFilter.Unwatched)
        advanceUntilIdle()
        viewModel.onItemWatchedStateChanged(latest.detailsUrl, true)
        advanceUntilIdle()
        assertEquals(listOf(older), viewModel.uiState.value.favoriteItems)
        viewModel.onItemWatchedStateChanged(latest.detailsUrl, false)
        advanceUntilIdle()
        assertEquals(listOf(latest), viewModel.uiState.value.favoriteItems)
    }

    @Test
    fun partialPagingCompletionAllowsManualRetryWithoutDuplicates() = runTest(dispatcher) {
        val first = homeSummary("/series/a/season_1/episode_1/")
        val second = homeSummary("/series/b/season_1/episode_1/")
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
            favoriteReleaseResults = mutableListOf(
                FavoriteReleasesResult.Success(listOf(first), hasNextPage = true),
                FavoriteReleasesResult.Partial(listOf(second), 2),
                FavoriteReleasesResult.Success(listOf(first, second, second), pageNumber = 2),
            ),
        )
        val viewModel = createHomeViewModel(
            repository,
            SavedStateHandle(),
            initialFavoritesRailVisible = true,
            initialSelectedMode = HomeFeedMode.Favorites,
            ioDispatcher = dispatcher,
        )
        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onEndReached()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.favoritesPagingErrorMessage != null)
        viewModel.onEndReached()
        advanceUntilIdle()
        assertEquals(listOf(1, 2), repository.favoriteReleaseRequests)
        viewModel.onPagingRetry()
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 2), repository.favoriteReleaseRequests)
        assertEquals(listOf(first, second), viewModel.uiState.value.favoriteItems)
    }

    @Test
    fun optimisticChangeUsesFirstUrlAndRemovesEveryEpisode() {
        val first = homeSummary("/series/a/season_1/episode_1/")
        val added = homeSummary("/series/b/season_1/episode_2/")
        val older = homeSummary("/series/b/season_1/episode_1/")
        val last = homeSummary("/series/c/season_1/episode_1/")
        val missing = homeSummary("/series/d/season_1/episode_1/")
        val news = listOf(first, added, last, first, older)
        val current = listOf(first, older, added, last)
        assertEquals(
            listOf(first, added, last),
            applyOptimisticFavoriteChange(current, news, older.detailsUrl, true),
        )
        assertEquals(
            listOf(first, last),
            applyOptimisticFavoriteChange(current, news, added.detailsUrl, false),
        )
        assertEquals(
            current,
            applyOptimisticFavoriteChange(current, news, missing.detailsUrl, true),
        )
        assertEquals(
            listOf(added, missing),
            applyOptimisticFavoriteChange(listOf(missing), news, older.detailsUrl, true),
        )
    }

    @Test
    fun identicalPagesKeepFocusAndResolveOnlyChangedLists() = runTest(dispatcher) {
        val selected = homeSummary("/series/b/season_1/episode_1/")
        val items = listOf(homeSummary("/series/a/season_1/episode_1/"), selected)
        val state = MutableStateFlow(
            HomeUiState(
                selectedMode = HomeFeedMode.Favorites,
                availableModes = listOf(HomeFeedMode.AllNew, HomeFeedMode.Favorites),
                selectedItemKey = selected.detailsUrl,
            ),
        )
        val repository = object : FavoritesRepository by FakeHomeLostFilmRepository() {
            override fun observeFavoriteReleases(
                pageNumber: Int,
                filter: ReleaseWatchFilter,
                latestOnly: Boolean,
            ) = flow {
                emit(FavoriteReleasesResult.Partial(listOf(selected), 2))
                emit(FavoriteReleasesResult.Partial(items, 2))
                emit(FavoriteReleasesResult.Partial(items.toList(), 2))
                emit(FavoriteReleasesResult.Partial(items.map { it.copy(fetchedAt = 42L) }, 2))
                emit(FavoriteReleasesResult.Partial(items.take(1), 2))
                emit(FavoriteReleasesResult.Success(items.toList(), favoriteSeriesCount = 2))
            }
        }
        var resolutions = 0
        val loader = HomeFavoritesLoader(
            AppStrings(ApplicationProvider.getApplicationContext()),
            repository,
            this,
            dispatcher,
            state,
            {
                resolutions++
                it.withResolvedHomeSelection().also { resolved ->
                    assertEquals(selected.detailsUrl, resolved.selectedItemKey)
                }
            },
            HomeFocusTracker(state.value, SavedStateHandle()),
            { _, _, _ -> error("Unexpected catalog") },
            { true },
        )
        loader.loadFavorites()
        advanceUntilIdle()
        assertEquals(2, resolutions)
        assertTrue(items === state.value.favoriteItems)
        assertEquals(2, state.value.favoriteSeriesCount)
    }

    @Test
    fun latestEpisodesToggleRestartsPagingAndKeepsWatchFilter() = runTest(dispatcher) {
        val first = homeSummary("/series/a/season_9/episode_13/")
        val older = homeSummary("/series/a/season_9/episode_12/").copy(episodeNumber = 12)
        val second = homeSummary("/series/b/season_9/episode_13/")
        val all = FavoriteReleasesResult.Success(listOf(first, older, second))
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
            favoriteReleaseResults = mutableListOf(
                all,
                FavoriteReleasesResult.Success(listOf(first)),
                FavoriteReleasesResult.Success(listOf(first), hasNextPage = true),
                FavoriteReleasesResult.Success(listOf(second), pageNumber = 2),
                all,
            ),
        )
        val viewModel = createHomeViewModel(
            repository,
            SavedStateHandle(),
            initialFavoritesRailVisible = true,
            initialSelectedMode = HomeFeedMode.Favorites,
            ioDispatcher = dispatcher,
        )
        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onToggleFavoriteEpisodes()
        advanceUntilIdle()
        viewModel.onReleaseFilterSelected(ReleaseWatchFilter.Unwatched)
        advanceUntilIdle()
        viewModel.onEndReached()
        advanceUntilIdle()
        assertEquals(listOf(first, second), viewModel.uiState.value.favoriteItems)
        viewModel.onToggleFavoriteEpisodes()
        advanceUntilIdle()
        assertEquals(all.items, viewModel.uiState.value.favoriteItems)
        assertEquals(listOf(1, 1, 1, 2, 1), repository.favoriteReleaseRequests)
        assertEquals(
            listOf(
                ReleaseWatchFilter.All to false,
                ReleaseWatchFilter.All to true,
                ReleaseWatchFilter.Unwatched to true,
                ReleaseWatchFilter.Unwatched to true,
                ReleaseWatchFilter.Unwatched to false,
            ),
            repository.favoriteReleaseFilters,
        )
    }

    @Test
    fun favoritesCanSwitchBetweenEpisodesAndPagedSeries() = runTest(dispatcher) {
        val episode =
            homeSummary(detailsUrl = "https://www.lostfilm.today/series/First/season_1/episode_1/")
        val first = homeSummary(detailsUrl = "https://www.lostfilm.today/series/First")
        val second = homeSummary(detailsUrl = "https://www.lostfilm.today/series/Second")
        val repository = FakeHomeLostFilmRepository(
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
        val viewModel = createHomeViewModel(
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
        val recreated = createHomeViewModel(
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
        val first = homeSummary(detailsUrl = "https://www.lostfilm.today/series/First")
        val second = homeSummary(detailsUrl = "https://www.lostfilm.today/series/Second")
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
            seriesResults = mutableMapOf(
                1 to PageState.Content(1, listOf(first), true, false),
                2 to PageState.Content(2, listOf(second), false, false),
            ),
        )
        val viewModel = createHomeViewModel(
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
    fun onFavoriteStateChanged_removesFavoriteSeriesImmediately_beforeBackgroundReloadFinishes() =
        runTest(dispatcher) {
            val favoriteRailItem = homeSummary(
                detailsUrl = "https://www.lostfilm.today/series/favorite/season_4/episode_8/",
                titleRu = "Любимый сериал",
            )
            val repository = FakeHomeLostFilmRepository(
                pageResults = mapOf(
                    1 to PageState.Content(
                        pageNumber = 1,
                        items = listOf(
                            homeSummary(
                                detailsUrl = "https://www.lostfilm.today/" +
                                    "series/main/season_1/episode_1/",
                            ),
                            homeSummary(
                                detailsUrl = "https://www.lostfilm.today/" +
                                    "series/favorite/season_4/episode_8/",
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
                isFavorite = false,
            )

            assertTrue(viewModel.uiState.value.favoriteItems.isEmpty())
            assertEquals(HomeModeContentState.Empty, viewModel.uiState.value.favoritesModeState)

            advanceUntilIdle()

            assertEquals(2, repository.favoriteReleaseCalls)
            assertTrue(viewModel.uiState.value.favoriteItems.isEmpty())
        }
}
