package com.kraat.lostfilmnewtv.ui.home

import androidx.lifecycle.SavedStateHandle
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
