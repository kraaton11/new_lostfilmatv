package com.kraat.lostfilmnewtv.ui.home

import androidx.lifecycle.SavedStateHandle
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.repository.EpisodeWatchedChange
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class HomeViewModelWatchedTest {
    private val dispatcher = StandardTestDispatcher()

    @Test
    fun watchedEventsUpdateFocusedCardInBothDirections() = runTest(dispatcher) {
        val item = homeSummary("/series/a/season_1/episode_1/")
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(1 to PageState.Content(1, listOf(item), false, false)),
        )
        val viewModel =
            createHomeViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher)
        viewModel.onStart()
        advanceUntilIdle()
        viewModel.onItemFocused(item.detailsUrl)
        for (target in listOf(true, false)) {
            repository.watchedChanges.emit(EpisodeWatchedChange(item.detailsUrl, "1001001", target))
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.selectedItem?.isWatched == target)
        }
    }

    @Test
    fun onItemWatched_marksExistingItemAndSelectedCardImmediately() = runTest(dispatcher) {
        val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
        val repository = FakeHomeLostFilmRepository(
            pageResults = mapOf(
                1 to PageState.Content(
                    pageNumber = 1,
                    items = listOf(homeSummary(detailsUrl = detailsUrl)),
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
        viewModel.onItemFocused(detailsUrl)

        viewModel.onItemWatchedStateChanged(detailsUrl, isWatched = true)

        assertTrue(viewModel.uiState.value.items.single().isWatched)
        assertTrue(viewModel.uiState.value.selectedItem?.isWatched == true)
    }

    @Test
    fun onItemWatchedStateChanged_unmarksExistingItemAndSelectedCardImmediately() =
        runTest(dispatcher) {
            val detailsUrl = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"
            val repository = FakeHomeLostFilmRepository(
                pageResults = mapOf(
                    1 to PageState.Content(
                        pageNumber = 1,
                        items = listOf(homeSummary(detailsUrl = detailsUrl, isWatched = true)),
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
            viewModel.onItemFocused(detailsUrl)

            viewModel.onItemWatchedStateChanged(detailsUrl, isWatched = false)

            assertFalse(viewModel.uiState.value.items.single().isWatched)
            assertTrue(viewModel.uiState.value.selectedItem?.isWatched == false)
        }
}
