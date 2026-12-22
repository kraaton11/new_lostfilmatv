package com.kraat.lostfilmnewtv.ui.home

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru")
class HomeHintsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun continueHintsRotateSeparatelyForMenuAndCards() {
        val hints = HomeHints(ApplicationProvider.getApplicationContext())
        val menu = mutableStateOf(true)
        compose.setContent {
            HomeHintLine(
                hints,
                HomeFeedMode.AllNew,
                seriesView = false,
                canSwitch = true,
                inMenu = menu.value,
                continuing = true,
            )
        }
        fun expect(text: String) {
            compose.onNodeWithText(text, substring = true).assertExists()
        }

        expect("перейти к недосмотренным")
        compose.mainClock.advanceTimeBy(10_100)
        expect("в настройках воспроизведения")
        compose.runOnIdle { menu.value = false }
        expect("открыть карточку и продолжить просмотр")
        compose.mainClock.advanceTimeBy(10_100)
        expect("убрать карточку из списка")
        compose.mainClock.advanceTimeBy(10_100)
        expect("последняя недосмотренная серия")
        compose.mainClock.advanceTimeBy(10_100)
        expect("на 5 секунд раньше")
        compose.mainClock.advanceTimeBy(10_100)
        expect("открыть карточку и продолжить просмотр")
        compose.runOnIdle { menu.value = true }
        expect("перейти к недосмотренным")
    }

    @Test
    fun shortcutsMatchVisibleControls() {
        val favorites = availableHints(HomeFeedMode.Favorites, true, true)
        assertTrue(HomeHint.Favorites in favorites && HomeHint.Sort in favorites)
        assertFalse(HomeHint.Filter in favorites)
        val episodes = availableHints(HomeFeedMode.Favorites, false, true)
        assertTrue(HomeHint.Filter in episodes && HomeHint.Sort !in episodes)
        val series = availableHints(HomeFeedMode.Series, false, true)
        assertTrue(HomeHint.Status in series && HomeHint.Sections in series)
        val movies = availableHints(HomeFeedMode.Movies, false, false)
        assertFalse(HomeHint.Status in movies || HomeHint.Sections in movies)
    }

    @Test
    fun togglePersistsAcrossRestarts() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val hints = HomeHints(context)
        assertTrue(hints.enabled)
        hints.toggle()
        val restored = HomeHints(context)
        assertFalse(restored.enabled)
        restored.toggle()
        assertTrue(HomeHints(context).enabled)
    }

    @Test
    fun menuHintsRepeatEveryCycle() {
        val hints = HomeHints(ApplicationProvider.getApplicationContext())
        compose.setContent {
            HomeHintLine(hints, HomeFeedMode.AllNew, false, true, inMenu = true)
        }
        val first = compose.onNodeWithText("Нажмите →", substring = true)
        first.assertExists()
        compose.mainClock.advanceTimeBy(10_100)
        compose.onNodeWithText("Чтобы выбрать раздел", substring = true).assertExists()
        compose.mainClock.advanceTimeBy(10_000)
        compose.onNodeWithText("Чтобы выйти", substring = true).assertExists()
        compose.mainClock.advanceTimeBy(10_000)
        first.assertExists()
    }

    @Test
    fun cardHintsRotateUntilDisabled() {
        val hints = HomeHints(ApplicationProvider.getApplicationContext())
        compose.setContent {
            HomeHintLine(hints, HomeFeedMode.AllNew, seriesView = false, canSwitch = false)
        }
        val first = compose.onNodeWithText("Чтобы открыть фильтры", substring = true)
        compose.mainClock.advanceTimeBy(9_000)
        first.assertExists()
        compose.mainClock.advanceTimeBy(1_100)
        compose.onNodeWithText("Чтобы вернуться в боковое меню", substring = true).assertExists()
        compose.runOnIdle { hints.toggle() }
        compose.onNodeWithText("Подсказка", substring = true).assertDoesNotExist()
        compose.runOnIdle { hints.toggle() }
        first.assertExists()
    }
}
