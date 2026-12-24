package com.kraat.lostfilmnewtv.ui.history

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.data.repository.EpisodeWatchedChange
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class HistoryRouteTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun retryReplacesLoadErrorWithEmptyHistory() {
        var attempts = 0
        val repository = FakeHistoryRepository {
            if (++attempts == 1) throw IOException()
            emptyList()
        }
        val model = HistoryViewModel(repository, createStore(), Dispatchers.Unconfined)
        composeRule.setContent {
            LostFilmTheme {
                HistoryRoute(
                    isAuthenticated = true,
                    onSignIn = {},
                    onOpenSeries = {},
                    viewModel = model,
                )
            }
        }
        composeRule.onNodeWithText("Повторить").assertIsFocused()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText("История просмотра пока пуста").assertIsDisplayed()
        composeRule.onNodeWithText("Повторить").assertDoesNotExist()
        assertEquals(2, attempts)
    }

    @Test
    fun silentRefresh_doesNotStealFocus() {
        val initialEntries = listOf(
            historyEntry("Первый сериал", "/series/1", watchedCount = 1),
            historyEntry("Второй сериал", "/series/2", watchedCount = 2),
            historyEntry("Третий сериал", "/series/3", watchedCount = 3),
        )
        val refreshedEntries = initialEntries.mapIndexed { index, entry ->
            if (index == 0) entry.copy(watchedCount = 2) else entry
        }
        val results = ArrayDeque(listOf(initialEntries, refreshedEntries))
        val repository = FakeHistoryRepository { results.removeFirst() }
        val viewModel = HistoryViewModel(repository, createStore(), Dispatchers.Unconfined)

        composeRule.setContent {
            LostFilmTheme {
                HistoryRoute(
                    isAuthenticated = true,
                    onSignIn = {},
                    onOpenSeries = {},
                    viewModel = viewModel,
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused("Первый сериал") }
        row("Второй сериал").performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused("Второй сериал") }

        composeRule.runOnIdle {
            repository.watchedChanges.tryEmit(
                EpisodeWatchedChange(detailsUrl = "/series/1", isWatched = true),
            )
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value == HistoryState.Loaded(refreshedEntries)
        }
        composeRule.waitForIdle()

        row("Второй сериал").assertIsFocused()
        row("Первый сериал").assertIsNotFocused()
    }

    @Test
    fun silentRefresh_removedFocusedEntry_movesFocusToAvailableEntry() {
        val initialEntries = listOf(
            historyEntry("Первый сериал", "/series/1", watchedCount = 1),
            historyEntry("Второй сериал", "/series/2", watchedCount = 2),
            historyEntry("Третий сериал", "/series/3", watchedCount = 3),
        )
        val refreshedEntries = listOf(initialEntries[0], initialEntries[2])
        val results = ArrayDeque(listOf(initialEntries, refreshedEntries))
        val repository = FakeHistoryRepository { results.removeFirst() }
        val viewModel = HistoryViewModel(repository, createStore(), Dispatchers.Unconfined)

        composeRule.setContent {
            LostFilmTheme {
                HistoryRoute(
                    isAuthenticated = true,
                    onSignIn = {},
                    onOpenSeries = {},
                    viewModel = viewModel,
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused("Первый сериал") }
        row("Второй сериал").performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused("Второй сериал") }

        composeRule.runOnIdle {
            repository.watchedChanges.tryEmit(
                EpisodeWatchedChange(detailsUrl = "/series/2", isWatched = true),
            )
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value == HistoryState.Loaded(refreshedEntries)
        }
        composeRule.waitForIdle()

        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused("Первый сериал") }
        row("Первый сериал").assertIsFocused()
        row("Третий сериал").assertIsNotFocused()
    }

    @Test
    fun silentRefresh_preservesScrollPosition() {
        val initialEntries = (1..30).map { index ->
            historyEntry("Сериал $index", "/series/$index")
        }
        val refreshedEntries = initialEntries.mapIndexed { index, entry ->
            if (index == 0) entry.copy(watchedCount = 2) else entry
        }
        val results = ArrayDeque(listOf(initialEntries, refreshedEntries))
        val repository = FakeHistoryRepository { results.removeFirst() }
        val viewModel = HistoryViewModel(repository, createStore(), Dispatchers.Unconfined)

        composeRule.setContent {
            LostFilmTheme {
                HistoryRoute(
                    isAuthenticated = true,
                    onSignIn = {},
                    onOpenSeries = {},
                    viewModel = viewModel,
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused("Сериал 1") }
        composeRule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Сериал 20") and hasClickAction())
        composeRule.waitForIdle()

        val scrolledTop = row("Сериал 20").assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot.top

        composeRule.runOnIdle {
            repository.watchedChanges.tryEmit(
                EpisodeWatchedChange(detailsUrl = "/series/1", isWatched = true),
            )
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value == HistoryState.Loaded(refreshedEntries)
        }
        composeRule.waitForIdle()

        val refreshedTop = row("Сериал 20").assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot.top
        assertEquals(scrolledTop, refreshedTop, 0.5f)
    }

    private fun row(title: String) = composeRule.onNode(hasText(title) and hasClickAction())

    private fun isFocused(text: String): Boolean {
        val nodes = composeRule.onAllNodes(hasText(text) and hasClickAction())
            .fetchSemanticsNodes()
        return nodes.any { node ->
            SemanticsProperties.Focused in node.config &&
                node.config[SemanticsProperties.Focused]
        }
    }

    private fun createStore(): PlaybackPreferencesStore {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "history-route-test-${System.nanoTime()}"
        context.deleteSharedPreferences(prefsName)
        return PlaybackPreferencesStore(context, prefsName).also {
            runBlocking { it.awaitInitialRead() }
        }
    }
}
