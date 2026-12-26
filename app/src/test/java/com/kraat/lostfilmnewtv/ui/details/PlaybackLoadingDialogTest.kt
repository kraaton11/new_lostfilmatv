package com.kraat.lostfilmnewtv.ui.details

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.platform.torrserve.StreamProgress
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeOpenResult
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru-w853dp-h480dp-land-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlaybackLoadingDialogTest {
    @get:Rule
    val compose = createComposeRule()

    private val episode = ReleaseDetails(
        detailsUrl = "/series/test",
        kind = ReleaseKind.SERIES,
        titleRu = "Полярная ночь",
        seasonNumber = 2,
        episodeNumber = 4,
        releaseDateRu = "",
        posterUrl = "",
        fetchedAt = 0,
        episodeTitleRu = "Сигнал",
    )
    private val stats = StreamProgress.Stats(
        peers = 24,
        seeds = 12,
        bytesPerSecond = 8808038,
        cachedBytes = 67108864,
        fileBytes = 2576980378L,
    )

    @Test
    fun timeoutKeepsErrorVisibleUntilBackAndDoesNotRetry() {
        var retries = 0
        var cancelled = false
        val error = mutableStateOf<PlaybackError?>(null)
        compose.setContent {
            LostFilmTheme {
                PlaybackLoadingDialog(episode, "1080p", stats, 68, false, error.value) {
                    cancelled = true
                }
            }
        }
        compose.onNodeWithText("68%").assertIsDisplayed()
        compose.runOnIdle {
            error.value = PlaybackError(TorrServeOpenResult.ServerTimeout) { retries++ }
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(5000)
        checkFits("MatriX не ответил вовремя при добавлении торрента")
        checkFits("Проверьте доступ к источнику и настройки DNS на сервере MatriX.")
        compose.onNodeWithText("68%").assertDoesNotExist()
        compose.onNodeWithText("Пиры").assertDoesNotExist()
        compose.onNodeWithText("Повторить").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionRight) }
        compose.onNodeWithText("Назад").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertTrue(cancelled)
        assertEquals(0, retries)
    }

    private fun checkFits(text: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertFalse(text, layouts.single().hasVisualOverflow)
    }
}
