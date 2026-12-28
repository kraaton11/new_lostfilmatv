package com.kraat.lostfilmnewtv.ui.overview

import androidx.lifecycle.SavedStateHandle
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.SeriesOverview
import com.kraat.lostfilmnewtv.data.repository.DetailsResult
import com.kraat.lostfilmnewtv.data.repository.RepositoryFake
import com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult
import com.kraat.lostfilmnewtv.data.repository.SeriesOverviewResult
import com.kraat.lostfilmnewtv.navigation.AppDestination
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class SeriesOverviewViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Test
    fun onStart_loadsOverview_success() = runTest(dispatcher) {
        val overview = overview("Test Series")
        val repository = FakeOverviewRepository { SeriesOverviewResult.Success(overview) }
        val viewModel = createViewModel(repository)

        viewModel.onStart()
        advanceUntilIdle()

        assertEquals(listOf(DETAILS_URL), repository.requests)
        assertEquals(overview, viewModel.uiState.value.overview)
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun load_error_showsMessage() = runTest(dispatcher) {
        val repository = FakeOverviewRepository {
            SeriesOverviewResult.Error("Обзор недоступен")
        }
        val viewModel = createViewModel(repository)

        viewModel.onStart()
        advanceUntilIdle()

        assertEquals("Обзор недоступен", viewModel.uiState.value.errorMessage)
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.overview)
    }

    @Test
    fun onRetry_afterError_reloadsOverview() = runTest(dispatcher) {
        var attempts = 0
        val overview = overview("Test Series")
        val repository = FakeOverviewRepository {
            attempts += 1
            if (attempts == 1) {
                SeriesOverviewResult.Error("timeout")
            } else {
                SeriesOverviewResult.Success(overview)
            }
        }
        val viewModel = createViewModel(repository)

        viewModel.onStart()
        advanceUntilIdle()
        assertEquals("timeout", viewModel.uiState.value.errorMessage)

        viewModel.onRetry()
        advanceUntilIdle()

        assertEquals(overview, viewModel.uiState.value.overview)
        assertNull(viewModel.uiState.value.errorMessage)
        assertEquals(2, attempts)
    }

    @Test
    fun staleLoad_isIgnored_afterRetry() = runTest(dispatcher) {
        val firstGate = CompletableDeferred<SeriesOverviewResult>()
        val fresh = overview("Fresh")
        var call = 0
        val repository = FakeOverviewRepository {
            call += 1
            if (call == 1) {
                firstGate.await()
            } else {
                SeriesOverviewResult.Success(fresh)
            }
        }
        val viewModel = createViewModel(repository)

        viewModel.onStart()
        advanceUntilIdle()
        org.junit.Assert.assertTrue(viewModel.uiState.value.isLoading)

        viewModel.onRetry()
        advanceUntilIdle()
        assertEquals(fresh, viewModel.uiState.value.overview)

        firstGate.complete(SeriesOverviewResult.Success(overview("Stale")))
        advanceUntilIdle()

        assertEquals(fresh, viewModel.uiState.value.overview)
    }

    @Test
    fun onStart_calledTwice_loadsOnlyOnce() = runTest(dispatcher) {
        val repository = FakeOverviewRepository {
            SeriesOverviewResult.Success(overview("Test Series"))
        }
        val viewModel = createViewModel(repository)

        viewModel.onStart()
        viewModel.onStart()
        advanceUntilIdle()

        assertEquals(1, repository.requests.size)
    }

    private fun createViewModel(repository: FakeOverviewRepository): SeriesOverviewViewModel =
        SeriesOverviewViewModel(
            repository = repository,
            savedStateHandle = SavedStateHandle(
                mapOf(AppDestination.SeriesOverview.DETAILS_URL_ARG to DETAILS_URL),
            ),
            ioDispatcher = dispatcher,
        )

    private fun overview(title: String) = SeriesOverview(
        seriesUrl = DETAILS_URL,
        titleRu = title,
    )

    private companion object {
        const val DETAILS_URL = "https://www.lostfilm.today/series/test"
    }
}

private class FakeOverviewRepository(private val handler: suspend () -> SeriesOverviewResult) :
    RepositoryFake() {
    val requests = mutableListOf<String>()

    override suspend fun loadSeriesOverview(detailsUrl: String): SeriesOverviewResult {
        requests += detailsUrl
        return handler()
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
