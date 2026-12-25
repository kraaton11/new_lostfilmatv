package com.kraat.lostfilmnewtv.navigation

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.kraat.lostfilmnewtv.data.model.LostFilmSearchItem
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ScheduleDay
import com.kraat.lostfilmnewtv.data.model.ScheduleItem
import com.kraat.lostfilmnewtv.data.model.ScheduleMonth
import com.kraat.lostfilmnewtv.ui.schedule.ScheduleScreen
import com.kraat.lostfilmnewtv.ui.schedule.ScheduleUiState
import com.kraat.lostfilmnewtv.ui.search.SearchScreen
import com.kraat.lostfilmnewtv.ui.search.SearchUiState
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
class RemoteReturnAuditTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun searchReturn() = checkReturn(true)

    @Test
    fun scheduleReturn() = checkReturn(false)

    @Test
    fun scheduleReturnDistinguishesDaysWithSameUrl() = checkReturn(false, perDay = 4)

    private fun checkReturn(search: Boolean, perDay: Int = 30) {
        val items = List(30) {
            LostFilmSearchItem("Кино $it", targetUrl = "/movie/$it", kind = ReleaseKind.MOVIE)
        }
        val days = scheduleDays(items, perDay)
        var opened = ""
        rule.setContent {
            LostFilmTheme(AppTheme.BLUE) {
                val nav = rememberNavController()
                fun open(url: String) {
                    opened = url
                    nav.navigate("child")
                }
                NavHost(nav, startDestination = "list") {
                    composable("list") {
                        if (search) {
                            SearchScreen(
                                SearchUiState("Кино", "Кино", items),
                                onQueryChanged = {},
                                onSearchTriggered = {},
                                onRetry = {},
                                onOpenItem = { open(it.targetUrl) },
                            )
                        } else {
                            ScheduleScreen(
                                ScheduleUiState(schedule = ScheduleMonth("Месяц", days)),
                                onRetry = {},
                                onOpenItem = { open(it.targetUrl) },
                            )
                        }
                    }
                    composable("child") { Text("Открыто $opened") }
                }
            }
        }
        fun row(index: Int) = if (search) {
            rule.onNodeWithTag("search-result-$index")
        } else {
            rule.onNode(hasText("Кино $index") and hasClickAction())
        }
        if (search) {
            rule.onNodeWithTag("search-query-input").assertIsDisplayed().assertIsFocused()
                .performKeyInput { pressKey(Key.DirectionDown) }
        }
        repeat(15) {
            row(it).assertIsDisplayed().assertIsFocused()
                .performKeyInput { pressKey(Key.DirectionDown) }
        }
        row(15).assertIsDisplayed().assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        rule.onNodeWithText("Открыто /movie/15").assertIsDisplayed()
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        row(15).assertIsDisplayed().assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        row(16).assertIsDisplayed().assertIsFocused()
    }

    private fun scheduleDays(items: List<LostFilmSearchItem>, perDay: Int): List<ScheduleDay> {
        val today = LocalDate.now()
        return items.chunked(perDay).mapIndexed { index, group ->
            ScheduleDay(
                date = today.plusDays(index.toLong()),
                label = "День $index",
                isToday = index == 0,
                items = group.map {
                    val url = if (perDay == 4 && it == items[3]) {
                        items[15].targetUrl
                    } else {
                        it.targetUrl
                    }
                    ScheduleItem(it.titleRu, null, url, it.kind)
                },
            )
        }
    }
}
