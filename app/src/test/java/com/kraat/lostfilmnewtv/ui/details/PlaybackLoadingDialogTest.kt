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
import com.kraat.lostfilmnewtv.platform.torrserve.MatrixPreload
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
        compose.onNodeWithText("24 пира").assertDoesNotExist()
        compose.onNodeWithText("Повторить").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionRight) }
        compose.onNodeWithText("Назад").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertTrue(cancelled)
        assertEquals(0, retries)
    }

    @Test
    fun separatesEpisodeProgressAndFileInfoAsStatsArrive() {
        val transfer = mutableStateOf<StreamProgress.Stats?>(null)
        compose.setContent {
            LostFilmTheme {
                PlaybackLoadingDialog(episode, "1080p", transfer.value, 68, false) {}
            }
        }
        val start = bounds("68%")
        assertTrue(bounds("Сезон 2 · Серия 4").bottom <= bounds("Сигнал").top)
        compose.runOnIdle { transfer.value = stats }
        assertEquals(start, bounds("68%"))
        listOf("Полярная ночь", "1080p", "8,4 МБ/с", "24 пира", "12 сидов").forEach(::checkFits)
        checkFits("Файл 2,40 ГБ · В кеше 64 МБ")
        assertTrue(bounds("12 сидов").bottom < bounds("Файл 2,40 ГБ · В кеше 64 МБ").top)
    }

    @Test
    fun longNamesLeaveRoomForQualityAndSlowSpeedWarning() {
        val transfer = mutableStateOf(
            stats.copy(peers = 1, seeds = 22, preload = MatrixPreload(1048576, 2097152)),
        )
        val longEpisode = episode.copy(titleRu = "Очень длинное название сериала ".repeat(4))
        compose.setContent {
            LostFilmTheme {
                PlaybackLoadingDialog(longEpisode, "1080p", transfer.value, 42, false) {}
            }
        }
        assertTrue(bounds(longEpisode.titleRu).right < bounds("1080p").left)
        checkFits("1 пир")
        checkFits("22 сида")
        checkFits("Предзагрузка MatriX · 50% · 1,0 МБ из 2,0 МБ")
        val start = bounds("42%")
        compose.runOnIdle { transfer.value = transfer.value.copy(lowSpeed = true) }
        checkFits("Скорость ниже битрейта видео. Попробуйте качество пониже.")
        assertEquals(start, bounds("42%"))
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-xhdpi")
    fun movieWithPartialStatsKeepsProgressInPlaceWhileWaitingForTail() {
        val film = episode.copy(
            kind = ReleaseKind.MOVIE,
            seasonNumber = null,
            episodeNumber = null,
            episodeTitleRu = null,
        )
        val tail = mutableStateOf(false)
        val partial = StreamProgress.Stats(peers = 0, fileBytes = stats.fileBytes)
        compose.setContent {
            LostFilmTheme {
                PlaybackLoadingDialog(film, null, partial, 99, tail.value) {}
            }
        }
        val stage = bounds("Загрузка видео")
        checkFits("Файл 2,40 ГБ")
        checkFits("0 пиров")
        compose.runOnIdle { tail.value = true }
        compose.onNodeWithText("99%").assertDoesNotExist()
        assertEquals(stage.top, bounds("Загрузка конца файла").top)
    }

    private fun bounds(text: String) =
        compose.onNodeWithText(text).assertIsDisplayed().fetchSemanticsNode().boundsInRoot

    private fun checkFits(text: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertFalse(text, layouts.single().hasVisualOverflow)
    }
}
