package com.kraat.lostfilmnewtv.ui.history

import android.content.Context
import android.view.KeyEvent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import coil3.ColorImage
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.AsyncImagePainter
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import coil3.request.ErrorResult
import com.kraat.lostfilmnewtv.data.model.WatchHistoryFilter
import com.kraat.lostfilmnewtv.data.repository.EpisodeWatchedChange
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.ui.components.PosterCardSize
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class HistoryRouteTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @OptIn(ExperimentalCoilApi::class)
    @Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
    fun previewUsesWideArtworkOnlyWhenAvailable() {
        val repository = FakeHistoryRepository {
            (1..3).map { index ->
                historyEntry("Сериал $index")
                    .copy(posterUrl = "/Static/Images/$index/Posters/icon.jpg")
            }
        }
        val model = HistoryViewModel(repository, createStore(), Dispatchers.Unconfined)
        val success = AsyncImagePreviewHandler { request ->
            if (request.data.toString().endsWith("/1/Posters/image.jpg")) {
                ColorImage(width = 800, height = 450)
            } else {
                ColorImage(width = 112, height = 172)
            }
        }
        val images = AsyncImagePreviewHandler { loader, request ->
            if (request.data.toString().endsWith("/2/Posters/image.jpg")) {
                AsyncImagePainter.State.Error(null, ErrorResult(null, request, IOException()))
            } else {
                success.handle(loader, request)
            }
        }
        composeRule.setContent {
            CompositionLocalProvider(
                LocalInspectionMode provides true,
                LocalAsyncImagePreviewHandler provides images,
            ) {
                LostFilmTheme { HistoryRoute(true, {}, {}, model) }
            }
        }

        fun poster() = composeRule.onNodeWithTag("history-preview-poster")
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot

        val wide = poster()
        assertEquals(wide.height * 16 / 9, wide.width, 1f)
        for (index in 1..2) {
            row("Сериал $index").assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
            val fallback = poster()
            val ratio = PosterCardSize.width / PosterCardSize.height
            assertEquals(fallback.height * ratio, fallback.width, 1f)
        }
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun previewKeepsCatalogPosterProportionsWhenTitleWraps() {
        val longTitle = "Очень длинное название сериала, которое занимает несколько строк"
        val repository = FakeHistoryRepository {
            listOf(
                historyEntry("Первый"),
                historyEntry(longTitle, watchedCount = 5).copy(titleEn = "Original title"),
            )
        }
        val model = HistoryViewModel(repository, createStore(), Dispatchers.Unconfined)
        composeRule.setContent {
            LostFilmTheme { HistoryRoute(true, {}, {}, model) }
        }

        fun posterBounds() = composeRule.onNodeWithTag("history-preview-poster")
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot

        val initial = posterBounds()
        val ratio = PosterCardSize.width / PosterCardSize.height
        assertEquals(initial.height * ratio, initial.width, 1f)
        row("Первый").assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        row(longTitle).assertIsFocused()
        assertEquals(initial, posterBounds())
        val title = composeRule.onNode(hasText(longTitle) and !hasClickAction())
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(title.top >= initial.bottom)
        composeRule.onNodeWithText("50%").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
    fun previewFollowsRemoteFocusAndShowsWatchedEpisodes() {
        val repository = FakeHistoryRepository {
            listOf(
                historyEntry("Сверхъестественное", watchedCount = 120, totalCount = 327)
                    .copy(titleEn = "Supernatural"),
                historyEntry("Во все тяжкие", watchedCount = 62, totalCount = 62),
            )
        }
        val model = HistoryViewModel(repository, createStore(), Dispatchers.Unconfined)
        composeRule.setContent {
            LostFilmTheme { HistoryRoute(true, {}, {}, model) }
        }

        composeRule.onNodeWithText("37%").assertIsDisplayed()
        composeRule.onNodeWithText("Просмотрено 120 из 327").assertIsDisplayed()
        composeRule.onNode(hasText("Supernatural") and !hasClickAction()).assertIsDisplayed()
        row("Сверхъестественное").assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }

        row("Во все тяжкие").assertIsFocused()
        composeRule.onNodeWithText("100%").assertIsDisplayed()
        composeRule.onNodeWithText("Просмотрено 62 из 62").assertIsDisplayed()
        composeRule.onNodeWithText("37%").assertDoesNotExist()
        composeRule.onNode(hasText("✓") and hasText("62 / 62")).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
    fun colorKeyWithEmptyResultsMovesFocusToSelectedFilter() {
        val repository = FakeHistoryRepository { filter ->
            if (filter == WatchHistoryFilter.All) listOf(historyEntry("Сериал")) else emptyList()
        }
        val model = HistoryViewModel(repository, createStore(), Dispatchers.Unconfined)
        composeRule.setContent {
            LostFilmTheme { HistoryRoute(true, {}, {}, model) }
        }

        row("Сериал").assertIsFocused().performKeyInput {
            pressKey(Key(KeyEvent.KEYCODE_PROG_GREEN))
        }
        composeRule.onNodeWithText("Избранные").assertIsSelected().assertIsFocused()
        composeRule.onNodeWithText("История просмотра пока пуста").assertIsDisplayed()
        composeRule.onNodeWithText("Просмотрено 1 из 10").assertDoesNotExist()
        composeRule.onNodeWithText("Избранные").performKeyInput {
            pressKey(Key.DirectionLeft)
            pressKey(Key.DirectionCenter)
        }
        row("Сериал").assertIsFocused()
        composeRule.onNodeWithText("Все").assertIsSelected()
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
    fun openingSeriesRestoresPreviewAndFocusOnReturn() {
        val longTitle = "Очень длинное название сериала, которое занимает несколько строк"
        val repository = FakeHistoryRepository {
            listOf(historyEntry("Первый"), historyEntry(longTitle, "/series/2", watchedCount = 5))
        }
        val model = HistoryViewModel(repository, createStore(), Dispatchers.Unconfined)
        val restoration = StateRestorationTester(composeRule)
        var opened = ""
        restoration.setContent {
            LostFilmTheme { HistoryRoute(true, {}, { opened = it }, model) }
        }

        composeRule.onNodeWithContentDescription("LOSTFILM").assertIsDisplayed()
        row("Первый").assertIsFocused().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithText("Все").assertIsFocused().performKeyInput {
            pressKey(Key.DirectionDown)
        }
        row("Первый").assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        row(longTitle).assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { assertEquals("/series/2", opened) }
        restoration.emulateSavedInstanceStateRestore()
        row(longTitle).assertIsFocused()
        composeRule.onNodeWithText("50%").assertIsDisplayed()
    }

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
