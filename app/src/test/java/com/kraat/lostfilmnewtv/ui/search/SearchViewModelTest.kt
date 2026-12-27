package com.kraat.lostfilmnewtv.ui.search

import androidx.lifecycle.SavedStateHandle
import com.kraat.lostfilmnewtv.data.model.LostFilmSearchItem
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.repository.DetailsResult
import com.kraat.lostfilmnewtv.data.repository.RepositoryFake
import com.kraat.lostfilmnewtv.data.repository.SearchResultsResult
import com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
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
class SearchViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Test
    fun onStart_withRestoredQuery_searchesImmediately() = runTest(dispatcher) {
        val item = searchItem("House")
        val repository = FakeSearchRepository { query ->
            SearchResultsResult.Success(query, listOf(item))
        }
        val viewModel = SearchViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(mapOf("search.query" to "house")),
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()

        assertEquals(listOf("house"), repository.queries)
        assertEquals(listOf(item), viewModel.uiState.value.items)
        assertEquals("house", viewModel.uiState.value.submittedQuery)
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun onStart_withShortRestoredQuery_doesNotSearch() = runTest(dispatcher) {
        val repository = FakeSearchRepository { query ->
            SearchResultsResult.Success(query, emptyList())
        }
        val viewModel = SearchViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(mapOf("search.query" to "h")),
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        advanceUntilIdle()

        assertTrue(repository.queries.isEmpty())
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun onQueryChanged_debouncesAndShowsResults() = runTest(dispatcher) {
        val item = searchItem("Ted")
        val repository = FakeSearchRepository { query ->
            SearchResultsResult.Success(query, listOf(item))
        }
        val viewModel = SearchViewModel(repository, SavedStateHandle(), dispatcher)

        viewModel.onStart()
        viewModel.onQueryChanged("ted")
        runCurrent()

        // До debounce поиск ещё не запущен.
        assertTrue(repository.queries.isEmpty())
        advanceTimeBy(349)
        runCurrent()
        assertTrue(repository.queries.isEmpty())

        advanceTimeBy(1)
        advanceUntilIdle()

        assertEquals(listOf("ted"), repository.queries)
        assertEquals(listOf(item), viewModel.uiState.value.items)
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun onQueryChanged_shortQuery_clearsResults() = runTest(dispatcher) {
        val item = searchItem("Ted")
        val repository = FakeSearchRepository { query ->
            SearchResultsResult.Success(query, listOf(item))
        }
        val viewModel = SearchViewModel(repository, SavedStateHandle(), dispatcher)

        viewModel.onStart()
        viewModel.onSearchTriggered()
        viewModel.onQueryChanged("ted")
        advanceUntilIdle()
        assertEquals(listOf(item), viewModel.uiState.value.items)

        viewModel.onQueryChanged("t")
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.items.isEmpty())
        assertNull(viewModel.uiState.value.submittedQuery)
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun search_error_showsMessageAndClearsItems() = runTest(dispatcher) {
        val repository = FakeSearchRepository { query ->
            SearchResultsResult.Error(query, "Сеть недоступна")
        }
        val viewModel = SearchViewModel(repository, SavedStateHandle(), dispatcher)

        viewModel.onStart()
        viewModel.onQueryChanged("house")
        advanceUntilIdle()

        assertEquals("house", viewModel.uiState.value.submittedQuery)
        assertTrue(viewModel.uiState.value.items.isEmpty())
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals("Сеть недоступна", viewModel.uiState.value.errorMessage)
    }

    @Test
    fun search_emptyResult_showsEmptyWithoutError() = runTest(dispatcher) {
        val repository = FakeSearchRepository { query ->
            SearchResultsResult.Success(query, emptyList())
        }
        val viewModel = SearchViewModel(repository, SavedStateHandle(), dispatcher)

        viewModel.onStart()
        viewModel.onQueryChanged("zzzz")
        advanceUntilIdle()

        assertEquals("zzzz", viewModel.uiState.value.submittedQuery)
        assertTrue(viewModel.uiState.value.items.isEmpty())
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun staleRequest_isIgnored_afterNewerQuery() = runTest(dispatcher) {
        val firstGate = CompletableDeferred<SearchResultsResult>()
        val firstItem = searchItem("First")
        val secondItem = searchItem("Second")
        var call = 0
        val repository = FakeSearchRepository { query ->
            call += 1
            if (call == 1) {
                firstGate.await()
            } else {
                SearchResultsResult.Success(query, listOf(secondItem))
            }
        }
        val viewModel = SearchViewModel(repository, SavedStateHandle(), dispatcher)

        viewModel.onStart()
        viewModel.onQueryChanged("first")
        advanceTimeBy(350)
        runCurrent()
        assertTrue(viewModel.uiState.value.isLoading)

        viewModel.onQueryChanged("second")
        advanceTimeBy(350)
        advanceUntilIdle()
        assertEquals(listOf(secondItem), viewModel.uiState.value.items)

        // Запоздавший первый запрос завершается позже и не должен затирать второй.
        firstGate.complete(SearchResultsResult.Success("first", listOf(firstItem)))
        advanceUntilIdle()

        assertEquals(listOf(secondItem), viewModel.uiState.value.items)
        assertEquals("second", viewModel.uiState.value.submittedQuery)
    }

    @Test
    fun onRetry_researchesSubmittedQuery() = runTest(dispatcher) {
        var attempts = 0
        val item = searchItem("Ted")
        val repository = FakeSearchRepository { query ->
            attempts += 1
            if (attempts == 1) {
                SearchResultsResult.Error(query, "timeout")
            } else {
                SearchResultsResult.Success(query, listOf(item))
            }
        }
        val viewModel = SearchViewModel(repository, SavedStateHandle(), dispatcher)

        viewModel.onStart()
        viewModel.onQueryChanged("ted")
        advanceUntilIdle()
        assertEquals("timeout", viewModel.uiState.value.errorMessage)

        viewModel.onRetry()
        advanceUntilIdle()

        assertEquals(listOf(item), viewModel.uiState.value.items)
        assertNull(viewModel.uiState.value.errorMessage)
        assertEquals(2, attempts)
    }

    @Test
    fun onSearchTriggered_shortQuery_staysEmpty() = runTest(dispatcher) {
        val repository = FakeSearchRepository { query ->
            SearchResultsResult.Success(query, emptyList())
        }
        val viewModel = SearchViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(mapOf("search.query" to "a")),
            ioDispatcher = dispatcher,
        )

        viewModel.onStart()
        viewModel.onSearchTriggered()
        advanceUntilIdle()

        assertTrue(repository.queries.isEmpty())
        assertNull(viewModel.uiState.value.submittedQuery)
        assertFalse(viewModel.uiState.value.isLoading)
    }

    private fun searchItem(title: String) = LostFilmSearchItem(
        titleRu = title,
        targetUrl = "/series/$title",
        kind = ReleaseKind.SERIES,
    )
}

private class FakeSearchRepository(private val handler: suspend (String) -> SearchResultsResult) :
    RepositoryFake() {
    val queries = mutableListOf<String>()

    override suspend fun search(query: String): SearchResultsResult {
        queries += query
        return handler(query)
    }
    override suspend fun loadPage(pageNumber: Int): PageState = error("Unexpected loadPage call")

    override suspend fun loadDetails(detailsUrl: String): DetailsResult =
        error("Unexpected loadDetails call")

    override suspend fun loadSeriesGuide(detailsUrl: String): SeriesGuideResult =
        error("Unexpected loadSeriesGuide call")

    override suspend fun loadWatchedState(detailsUrl: String): Boolean? = null

    override suspend fun setEpisodeWatched(
        detailsUrl: String,
        playEpisodeId: String,
        targetWatched: Boolean,
    ): Boolean? = null

    override fun observeFavoriteReleases(
        pageNumber: Int,
        filter: com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter,
        latestOnly: Boolean,
    ): kotlinx.coroutines.flow.Flow<com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult> =
        error("Unexpected observeFavoriteReleases call")

    override suspend fun setFavorite(
        detailsUrl: String,
        targetFavorite: Boolean,
    ): com.kraat.lostfilmnewtv.data.model.FavoriteMutationResult =
        error("Unexpected setFavorite call")

    override suspend fun invalidateCache() = Unit
}
