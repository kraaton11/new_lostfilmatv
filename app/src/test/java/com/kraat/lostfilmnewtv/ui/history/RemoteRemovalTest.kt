package com.kraat.lostfilmnewtv.ui.history

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.data.repository.EpisodeWatchedChange
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-w960dp-h540dp-land-hdpi")
class RemoteRemovalTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun removeDistantHistoryItem() {
        val initial = (1..22).map { historyEntry("Сериал $it", "/series/$it") }
        val refreshed = initial.dropLast(1)
        val results = ArrayDeque(listOf(initial, refreshed))
        val repository = FakeHistoryRepository { results.removeFirst() }
        val model = HistoryViewModel(repository, createStore(), Dispatchers.Unconfined)
        var opened = ""
        composeRule.setContent {
            LostFilmTheme {
                HistoryRoute(true, {}, { opened = it }, model)
            }
        }
        fun row(index: Int) = composeRule.onNode(hasText("Сериал $index") and hasClickAction())
            .assertIsDisplayed().assertIsFocused()
        for (index in 1..21) row(index).performKeyInput { pressKey(Key.DirectionDown) }
        row(22)
        composeRule.runOnIdle {
            repository.watchedChanges.tryEmit(
                EpisodeWatchedChange("/series/22", isWatched = true),
            )
        }
        composeRule.waitUntil(5_000) { model.uiState.value == HistoryState.Loaded(refreshed) }
        row(21).performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { assertEquals("/series/21", opened) }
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
