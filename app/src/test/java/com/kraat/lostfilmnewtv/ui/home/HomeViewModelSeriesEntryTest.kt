package com.kraat.lostfilmnewtv.ui.home

import androidx.lifecycle.SavedStateHandle
import com.kraat.lostfilmnewtv.data.model.PageState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class HomeViewModelSeriesEntryTest {
    private val dispatcher = StandardTestDispatcher()

    private fun repository(pageState: PageState) = FakeHomeLostFilmRepository(
        pageResults = mapOf(1 to pageState),
    )

    private fun pageState() = PageState.Content(
        pageNumber = 1,
        items = listOf(homeSummary(detailsUrl = "https://www.lostfilm.today/series/9-1-1/")),
        hasNextPage = false,
        isStale = false,
    )

    @Test
    fun onSeriesEntryRequested_opensEpisodeCard_whenSeriesResolves() = runTest(dispatcher) {
        val episodeUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        val fake = repository(pageState()).apply { seriesEntryUrl = episodeUrl }
        val viewModel = createHomeViewModel(
            repository = fake,
            savedStateHandle = SavedStateHandle(),
            ioDispatcher = dispatcher,
        )
        viewModel.onStart()
        advanceUntilIdle()

        viewModel.onSeriesEntryRequested("https://www.lostfilm.today/series/9-1-1/")
        advanceUntilIdle()

        assertEquals(
            OpenSeriesTarget.Episode(episodeUrl),
            viewModel.openSeriesTarget.value,
        )
    }

    @Test
    fun onSeriesEntryRequested_opensSeriesGuide_whenSeriesCannotBeResolved() = runTest(dispatcher) {
        val seriesUrl = "https://www.lostfilm.today/series/9-1-1/"
        val fake = repository(pageState()).apply { seriesEntryUrl = null }
        val viewModel = createHomeViewModel(
            repository = fake,
            savedStateHandle = SavedStateHandle(),
            ioDispatcher = dispatcher,
        )
        viewModel.onStart()
        advanceUntilIdle()

        viewModel.onSeriesEntryRequested(seriesUrl)
        advanceUntilIdle()

        assertEquals(
            OpenSeriesTarget.SeriesGuide(seriesUrl),
            viewModel.openSeriesTarget.value,
        )
    }

    @Test
    fun onSeriesEntryHandled_clearsPendingTarget() = runTest(dispatcher) {
        val fake = repository(pageState()).apply {
            seriesEntryUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        }
        val viewModel = createHomeViewModel(
            repository = fake,
            savedStateHandle = SavedStateHandle(),
            ioDispatcher = dispatcher,
        )
        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onSeriesEntryRequested("https://www.lostfilm.today/series/9-1-1/")
        advanceUntilIdle()

        viewModel.onSeriesEntryHandled()

        assertNull(viewModel.openSeriesTarget.value)
    }
}
