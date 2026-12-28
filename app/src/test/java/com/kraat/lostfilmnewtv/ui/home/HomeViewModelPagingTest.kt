package com.kraat.lostfilmnewtv.ui.home

import androidx.lifecycle.SavedStateHandle
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class HomeViewModelPagingTest {
    private val dispatcher = StandardTestDispatcher()

    @Test
    fun onStart_successfulContentLoad_triggersChannelSync() = runTest(dispatcher) {
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(
                        homeSummary(
                            detailsUrl = "https://www.lostfilm.today/" +
                                "series/channel-sync/season_1/episode_1/",
                        ),
                    ),
                    hasNextPage = false,
                    isStale = false,
                ),
            ),
        )
        var syncCalls = 0
        val viewModel = createHomeViewModel(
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
            homeSummary(detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/")
        val secondItem = homeSummary(
            detailsUrl = "https://www.lostfilm.today/series/Love_Story/season_1/episode_7/",
            titleRu = "История любви",
        )
        val repository = FakeHomeLostFilmRepository(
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
        val viewModel = createHomeViewModel(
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
            homeSummary(detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/")
        val secondItem = homeSummary(
            detailsUrl = "https://www.lostfilm.today/series/Love_Story/season_1/episode_7/",
            titleRu = "История любви",
        )
        val repository = FakeHomeLostFilmRepository(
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
        val viewModel = createHomeViewModel(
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
    fun onEndReached_inMoviesMode_loadsNextMoviePage() = runTest(dispatcher) {
        val firstMovie = homeSummary(
            detailsUrl = "https://www.lostfilm.today/movies/Dune_Part_Three",
            titleRu = "Дюна: Часть третья",
        )
        val secondMovie = homeSummary(
            detailsUrl = "https://www.lostfilm.today/movies/Frankenstein",
            titleRu = "Франкенштейн",
        )
        val repository = FakeHomeLostFilmRepository(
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
        val viewModel = createHomeViewModel(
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
        val firstMovie = homeSummary(detailsUrl = "https://www.lostfilm.today/movies/First")
        val rankedMovie = homeSummary(detailsUrl = "https://www.lostfilm.today/movies/Ranked")
        val secondMovie = homeSummary(detailsUrl = "https://www.lostfilm.today/movies/Second")
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
            movieResults = mutableMapOf(
                1 to PageState.Content(1, listOf(firstMovie), true, false),
                2 to PageState.Content(2, listOf(secondMovie), false, false),
            ),
        )
        val viewModel = createHomeViewModel(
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
    fun onSeriesStatusSelected_favoritesUsesCatalogPagingAndReloadsAfterMutation() =
        runTest(dispatcher) {
            val series = homeSummary(detailsUrl = "https://www.lostfilm.today/series/First")
            val repository = FakeHomeLostFilmRepository(
                pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
                seriesResults = mutableMapOf(
                    1 to PageState.Content(1, listOf(series), true, false),
                    2 to PageState.Content(2, emptyList(), false, false),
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
        val series = homeSummary(detailsUrl = "https://www.lostfilm.today/series/First")
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, emptyList(), false, false)),
            seriesResults = mutableMapOf(
                1 to PageState.Content(1, listOf(series), true, false),
                2 to PageState.Content(2, emptyList(), false, false),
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
            homeSummary(
                detailsUrl = "https://www.lostfilm.today/series/favorite/season_1/episode_1/",
            )
        val secondFavorite = homeSummary(
            detailsUrl = "https://www.lostfilm.today/series/favorite/season_1/episode_2/",
            titleRu = "Favorite 2",
        )
        val repository = FakeHomeLostFilmRepository(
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
        val viewModel = createHomeViewModel(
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
        val firstMovie =
            homeSummary(detailsUrl = "https://www.lostfilm.today/movies/Dune_Part_Three")
        val secondMovie = homeSummary(detailsUrl = "https://www.lostfilm.today/movies/Frankenstein")
        val repository = FakeHomeLostFilmRepository(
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
        val viewModel = createHomeViewModel(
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

        repository.movieRequests.clear()
        viewModel.onEndReached()
        advanceUntilIdle()
        assertTrue(repository.movieRequests.isEmpty())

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
            homeSummary(detailsUrl = "https://www.lostfilm.today/series/a/season_1/episode_1/")
        val secondItem = homeSummary(
            detailsUrl = "https://www.lostfilm.today/series/b/season_1/episode_1/",
            titleRu = "Другой сериал",
        )
        val repository = FakeHomeLostFilmRepository(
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
        val viewModel = createHomeViewModel(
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
    fun onStart_withCache_emitsStaleFirstThenFresh() = runTest(dispatcher) {
        // SharedFlow даёт тесту контроль над таймингом эмиссий:
        // сначала отправляем cache, проверяем промежуточное состояние,
        // затем отправляем fresh и проверяем финальное.
        val sharedFlow = MutableSharedFlow<PageState>(replay = 0, extraBufferCapacity = 4)
        val cachedItem =
            homeSummary(detailsUrl = "https://www.lostfilm.today/series/cached/season_1/episode_1/")
        val freshItem =
            homeSummary(detailsUrl = "https://www.lostfilm.today/series/fresh/season_1/episode_1/")
        val repository = FakeHomeLostFilmRepository(
            pageResults = emptyMap(),
            observePageFlows = mapOf(1 to sharedFlow),
        )
        val viewModel = createHomeViewModel(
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
            homeSummary(detailsUrl = "https://www.lostfilm.today/series/fresh/season_1/episode_1/")
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(freshItem),
                    hasNextPage = true,
                    isStale = false,
                ),
            ),
        )
        val viewModel = createHomeViewModel(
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
    fun firstPageFailureWithoutCardsRetriesFromLoading() = runTest(dispatcher) {
        val item = homeSummary("/one")
        var calls = 0
        val repository = FakeHomeLostFilmRepository(
            observePageFlows = mapOf(
                1 to flow {
                    if (++calls == 1) {
                        emit(PageState.Error(1, "offline"))
                    } else {
                        emit(PageState.Content(1, listOf(item), false, false))
                    }
                },
            ),
        )
        val home = createHomeViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher)
        home.onStart()
        assertTrue(home.uiState.value.isInitialLoading)
        advanceUntilIdle()
        assertEquals(HomeModeContentState.Error("offline"), home.uiState.value.allNewModeState)
        home.onRetry()
        assertTrue(home.uiState.value.isInitialLoading)
        advanceUntilIdle()
        assertEquals(listOf(item), home.uiState.value.items)
        assertNull(home.uiState.value.fullScreenErrorMessage)
    }

    @Test
    fun emptyCachedFirstPageWithRefreshErrorOffersFullScreenRetry() = runTest(dispatcher) {
        val fallback = PageState.Content(
            1,
            emptyList(),
            false,
            true,
            refreshErrorMessage = "offline",
        )
        val repository = FakeHomeLostFilmRepository(
            observePageEmissions = mapOf(
                1 to listOf(fallback),
            ),
        )
        val home = createHomeViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher)
        home.onStart()
        advanceUntilIdle()
        assertEquals(HomeModeContentState.Error("offline"), home.uiState.value.allNewModeState)
        home.onRetry()
        assertTrue(home.uiState.value.isInitialLoading)
        advanceUntilIdle()
        assertEquals(listOf(1, 1), repository.observePageCalls)
    }

    @Test
    fun staleFallbackRetriesFirstPageWithoutPaging() = runTest(dispatcher) {
        val cached = PageState.Content(1, listOf(homeSummary("/one")), true, true)
        val repository = FakeHomeLostFilmRepository(
            observePageEmissions = mapOf(
                1 to listOf(cached, cached.copy(refreshErrorMessage = "offline")),
            ),
        )
        val home = createHomeViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher)
        home.onStart()
        advanceUntilIdle()
        assertEquals("offline", home.uiState.value.fullScreenErrorMessage)
        assertEquals(cached.items, home.uiState.value.items)
        home.onEndReached()
        home.onRetry()
        advanceUntilIdle()
        assertEquals(listOf(1, 1), repository.observePageCalls)
    }

    @Test
    fun onStart_whenNetworkFailsAfterCache_keepsCachedItems() = runTest(dispatcher) {
        val cachedItem =
            homeSummary(detailsUrl = "https://www.lostfilm.today/series/cached/season_1/episode_1/")
        val repository = FakeHomeLostFilmRepository(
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
        val viewModel = createHomeViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(listOf(cachedItem), state.items)
        assertFalse(state.isInitialLoading)
        assertEquals("Сеть недоступна", state.fullScreenErrorMessage)
        assertNull(state.pagingErrorMessage)
        assertTrue(state.allNewModeState is HomeModeContentState.Content)
    }

    @Test
    fun loadPage_paginationUsesObservePage() = runTest(dispatcher) {
        val firstPageItem =
            homeSummary(detailsUrl = "https://www.lostfilm.today/series/page1/season_1/episode_1/")
        val secondPageItem =
            homeSummary(detailsUrl = "https://www.lostfilm.today/series/page2/season_1/episode_1/")
        val repository = FakeHomeLostFilmRepository(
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
        val viewModel = createHomeViewModel(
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
        val firstPageItem = homeSummary("https://www.lostfilm.today/series/q1/season_1/episode_1/")
        val secondPageItem = homeSummary("https://www.lostfilm.today/series/q2/season_1/episode_1/")
        val staleCachedItem =
            homeSummary("https://www.lostfilm.today/series/q1/season_1/episode_9/")
        val repository = FakeHomeLostFilmRepository(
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
        val viewModel = createHomeViewModel(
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
        val firstPageItem = homeSummary("https://www.lostfilm.today/series/w1/season_1/episode_1/")
        val staleCachedItem =
            homeSummary("https://www.lostfilm.today/series/w1/season_1/episode_9/")
        // Поток второй страницы отдаёт только stale-кэш и сразу завершается:
        // свежей эмиссии не будет, значит спиннер обязан погасить finally.
        val repository = FakeHomeLostFilmRepository(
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
        val viewModel = createHomeViewModel(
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
        val pageTwoFlow = MutableSharedFlow<PageState>(replay = 0, extraBufferCapacity = 4)
        val firstPageItem = homeSummary("https://www.lostfilm.today/series/e1/season_1/episode_1/")
        val cachedSecondPageItem =
            homeSummary("https://www.lostfilm.today/series/e2/season_1/episode_1/")
        val retriedPageItem =
            homeSummary("https://www.lostfilm.today/series/e3/season_1/episode_1/")
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(1, listOf(firstPageItem), true, false),
                3 to PageState.Content(3, listOf(firstPageItem, retriedPageItem), false, false),
            ),
            observePageFlows = mapOf(2 to pageTwoFlow),
        )
        val viewModel = createHomeViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(),
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onEndReached()
        advanceUntilIdle()

        val fallback = PageState.Content(
            pageNumber = 2,
            items = listOf(firstPageItem, cachedSecondPageItem),
            hasNextPage = true,
            isStale = true,
            pagingErrorMessage = "Unable to load page 2",
        )
        pageTwoFlow.tryEmit(fallback)
        advanceUntilIdle()

        assertEquals("Unable to load page 2", viewModel.uiState.value.pagingErrorMessage)
        assertEquals(listOf(firstPageItem, cachedSecondPageItem), viewModel.uiState.value.items)
        assertFalse(viewModel.uiState.value.isPaging)

        repeat(2) { retry ->
            viewModel.onPagingRetry()
            advanceUntilIdle()
            assertEquals(listOf(1) + List(retry + 2) { 2 }, repository.observePageCalls)
            if (retry == 0) {
                pageTwoFlow.tryEmit(fallback.copy(hasNextPage = false))
                advanceUntilIdle()
            }
        }
        val refreshedItems = listOf(firstPageItem, cachedSecondPageItem, retriedPageItem)
        pageTwoFlow.tryEmit(PageState.Content(2, refreshedItems, true, false))
        advanceUntilIdle()
        assertEquals(refreshedItems, viewModel.uiState.value.items)
        assertNull(viewModel.uiState.value.pagingErrorMessage)
        viewModel.onEndReached()
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 2, 2, 3), repository.observePageCalls)
    }

    @Test
    fun paging_cancelsFirstPageStream_soLatePosterEmissionCannotRevertItems() =
        runTest(dispatcher) {
            // Первая страница долго стримит постеры. Пользователь докручивает ленту
            // до конца и включает пагинацию, после чего приходит ещё один постер
            // первой страницы. Он не должен откатывать список к первой странице.
            val pageOneFlow = MutableSharedFlow<PageState>(replay = 0, extraBufferCapacity = 8)
            val firstPagePlaceholder = homeSummary(
                "https://www.lostfilm.today/series/c1/season_1/episode_1/",
            ).copy(posterUrl = "")
            val firstPageWithPoster = firstPagePlaceholder.copy(
                posterUrl = "https://image.tmdb.org/t/p/w780/c1.jpg",
            )
            val firstPageSecondPoster = firstPagePlaceholder.copy(
                posterUrl = "https://image.tmdb.org/t/p/w780/c1b.jpg",
            )
            val secondPageItem =
                homeSummary("https://www.lostfilm.today/series/c2/season_1/episode_1/")
            val repository = FakeHomeLostFilmRepository(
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
            val viewModel = createHomeViewModel(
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
        val firstPageItem = homeSummary(
            "https://www.lostfilm.today/series/s1/season_1/episode_1/",
        ).copy(posterUrl = "")
        val firstPageWithPoster = firstPageItem.copy(
            posterUrl = "https://image.tmdb.org/t/p/w780/s1.jpg",
        )
        val repository = FakeHomeLostFilmRepository(
            observePageFlows = mapOf(1 to pageOneChannel.receiveAsFlow()),
        )
        var syncsCompleted = 0
        val viewModel = createHomeViewModel(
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
            val firstPageItem =
                homeSummary("https://www.lostfilm.today/series/x1/season_1/episode_1/")
            val secondPageItem =
                homeSummary("https://www.lostfilm.today/series/x2/season_1/episode_1/")
            val repository = FakeHomeLostFilmRepository(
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
            val viewModel = createHomeViewModel(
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

    @Test
    fun cancelledPageCannotClearSpinnerOfReplacementPage() = runTest(dispatcher) {
        val firstItem = homeSummary("https://www.lostfilm.today/series/alpha/season_1/episode_1/")
        val secondItem = homeSummary("https://www.lostfilm.today/series/beta/season_1/episode_1/")
        val oldCleanup = CompletableDeferred<Unit>()
        val newResult = CompletableDeferred<PageState>()
        var pageTwoStarts = 0
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, listOf(firstItem), true, false)),
            observePageFlows = mapOf(
                2 to flow {
                    if (++pageTwoStarts == 1) {
                        try {
                            awaitCancellation()
                        } finally {
                            withContext(NonCancellable) { oldCleanup.await() }
                        }
                    }
                    emit(newResult.await())
                },
            ),
        )
        val viewModel =
            createHomeViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher)
        try {
            viewModel.onStart()
            advanceUntilIdle()
            viewModel.onEndReached()
            advanceUntilIdle()
            viewModel.onRetry()
            advanceUntilIdle()
            repeat(3) { viewModel.onEndReached() }
            advanceUntilIdle()
            assertEquals(listOf(1, 2, 1, 2), repository.observePageCalls)
            assertTrue(viewModel.uiState.value.isPaging)

            oldCleanup.complete(Unit)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isPaging)
            newResult.complete(PageState.Content(2, listOf(firstItem, secondItem), false, false))
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isPaging)
            assertEquals(listOf(firstItem, secondItem), viewModel.uiState.value.items)
        } finally {
            oldCleanup.complete(Unit)
            newResult.cancel()
            advanceUntilIdle()
        }
    }

    @Test
    fun cancellingCurrentPageStopsSpinnerAndKeepsPreviousItems() = runTest(dispatcher) {
        val item = homeSummary("https://www.lostfilm.today/series/alpha/season_1/episode_1/")
        val request = CompletableDeferred<PageState>()
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, listOf(item), true, false)),
            observePageFlows = mapOf(2 to flow { emit(request.await()) }),
        )
        val viewModel =
            createHomeViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher)
        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onEndReached()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isPaging)

        request.cancel(CancellationException("cancel current page"))
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isPaging)
        assertEquals(listOf(item), viewModel.uiState.value.items)
        assertNull(viewModel.uiState.value.pagingErrorMessage)
    }
}
