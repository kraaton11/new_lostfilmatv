package com.kraat.lostfilmnewtv.ui.schedule

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ScheduleDay
import com.kraat.lostfilmnewtv.data.model.ScheduleItem
import com.kraat.lostfilmnewtv.data.model.ScheduleMonth
import com.kraat.lostfilmnewtv.ui.theme.CompactScreenPadding
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru")
class ScheduleScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
    fun compactLayoutAt540() = checkCompactLayout()

    @Test
    @Config(qualifiers = "ru-w1366dp-h768dp-land-mdpi")
    fun compactLayoutAt768() = checkCompactLayout()

    private fun checkCompactLayout() {
        composeRule.setContent {
            LostFilmTheme {
                ScheduleScreen(
                    state = ScheduleUiState(isLoading = false, schedule = testSchedule()),
                    onRetry = {},
                    onOpenItem = {},
                    onModeSelected = {},
                )
            }
        }
        control("Все").assertIsDisplayed()
        control("Избранные сериалы").assertIsDisplayed()
        item("Серия 1").assertIsDisplayed()
        val logo = composeRule.onNodeWithContentDescription("LOSTFILM")
            .assertIsDisplayed().fetchSemanticsNode()
        val left = CompactScreenPadding.calculateLeftPadding(LayoutDirection.Ltr)
        assertEquals(with(composeRule.density) { left.roundToPx() }, logo.boundsInRoot.left.toInt())
    }

    @Test
    fun scheduleScreen_initialLoadFocusesFirstItem() {
        var state by mutableStateOf(ScheduleUiState(isLoading = true))

        composeRule.setContent {
            LostFilmTheme {
                ScheduleScreen(
                    state = state,
                    onRetry = {},
                    onOpenItem = {},
                    onModeSelected = {},
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.runOnIdle {
            state = ScheduleUiState(isLoading = false, schedule = testSchedule())
        }

        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused("Серия 1") }
        item("Серия 1").assertIsFocused()
    }

    @Test
    fun scheduleScreen_reloadDoesNotStealFocusFromFocusedItem() {
        var state by mutableStateOf(
            ScheduleUiState(
                isLoading = false,
                schedule = testSchedule(),
                errorMessage = null,
                favoritesOnly = false,
            ),
        )

        composeRule.setContent {
            LostFilmTheme {
                ScheduleScreen(
                    state = state,
                    onRetry = {},
                    onOpenItem = {},
                    onModeSelected = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused("Серия 1") }
        item("Серия 1").assertIsFocused()

        item("Серия 2").performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused("Серия 2") }
        item("Серия 2").assertIsFocused()

        composeRule.runOnIdle { state = state.copy(isLoading = true) }
        composeRule.runOnIdle {
            state = state.copy(isLoading = false, schedule = testSchedule())
        }
        composeRule.waitForIdle()

        item("Серия 2").assertIsFocused()
        item("Серия 1").assertIsNotFocused()
    }

    @Test
    fun scheduleScreen_filterSwitchKeepsFocusOnSelectedFilter() {
        var state by mutableStateOf(
            ScheduleUiState(
                isLoading = false,
                schedule = testSchedule(),
                errorMessage = null,
                favoritesOnly = false,
            ),
        )

        composeRule.setContent {
            LostFilmTheme {
                ScheduleScreen(
                    state = state,
                    onRetry = {},
                    onOpenItem = {},
                    onModeSelected = { favoritesOnly ->
                        state = state.copy(
                            favoritesOnly = favoritesOnly,
                            isLoading = true,
                            schedule = null,
                            errorMessage = null,
                        )
                    },
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused("Серия 1") }

        control("Избранные сериалы").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused("Избранные сериалы") }
        control("Избранные сериалы").assertIsFocused().assertIsSelected()

        composeRule.runOnIdle {
            state = state.copy(
                isLoading = false,
                schedule = testSchedule(prefix = "Избранная серия"),
            )
        }
        composeRule.waitForIdle()

        control("Избранные сериалы").assertIsFocused().assertIsSelected()
        item("Избранная серия 1").assertIsNotFocused()
    }

    @Test
    fun refreshFailureKeepsScheduleVisible() {
        var attempts = 0
        composeRule.setContent {
            LostFilmTheme {
                ScheduleScreen(
                    state = ScheduleUiState(
                        schedule = testSchedule(),
                        isLoading = false,
                        errorMessage = "Ошибка обновления",
                    ),
                    onRetry = { attempts++ },
                    onOpenItem = {},
                )
            }
        }
        item("Серия 1").assertIsFocused()
        composeRule.onNodeWithText("Ошибка обновления").assertIsDisplayed()
        composeRule.onNodeWithText("Повторить").performClick()
        org.junit.Assert.assertEquals(1, attempts)
    }

    @Test
    fun scheduleScreen_retryFocusesFirstItemAfterRecovery() {
        var state by mutableStateOf(
            ScheduleUiState(
                isLoading = false,
                schedule = null,
                errorMessage = "Ошибка загрузки",
                favoritesOnly = false,
            ),
        )

        composeRule.setContent {
            LostFilmTheme {
                ScheduleScreen(
                    state = state,
                    onRetry = {
                        state = state.copy(isLoading = true, errorMessage = null)
                    },
                    onOpenItem = {},
                    onModeSelected = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused("Повторить") }
        composeRule.onNodeWithTag("schedule-retry").assertIsFocused().performClick()
        composeRule.onNodeWithTag("schedule-retry").assertDoesNotExist()
        composeRule.runOnIdle { state = state.copy(isLoading = false, errorMessage = "Повтор") }
        composeRule.onNodeWithTag("schedule-retry").assertIsFocused().performClick()
        composeRule.runOnIdle {
            state = state.copy(isLoading = false, schedule = testSchedule())
        }

        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused("Серия 1") }
        item("Серия 1").assertIsFocused()
    }

    @Test
    fun scheduleScreen_initialLoadingFocusesSelectedFilter() {
        composeRule.setContent {
            LostFilmTheme {
                ScheduleScreen(
                    state = ScheduleUiState(isLoading = true),
                    onRetry = {},
                    onOpenItem = {},
                    onModeSelected = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused("Все") }
        control("Все").assertIsFocused().assertIsSelected()
    }

    @Test
    fun scheduleScreen_emptyStateKeepsFocusOnSelectedFilter() {
        var state by mutableStateOf(ScheduleUiState(isLoading = true))

        composeRule.setContent {
            LostFilmTheme {
                ScheduleScreen(
                    state = state,
                    onRetry = {},
                    onOpenItem = {},
                    onModeSelected = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused("Все") }
        composeRule.runOnIdle {
            state = ScheduleUiState(
                isLoading = false,
                schedule = ScheduleMonth(title = "Тест", days = emptyList()),
            )
        }
        composeRule.waitForIdle()

        control("Все").assertIsFocused().assertIsSelected()
    }

    @Test
    fun scheduleScreen_reloadPreservesScrollPosition() {
        val days = (1..20).map { index ->
            ScheduleDay(
                date = LocalDate.now().plusDays(index.toLong() - 1),
                label = "День $index",
                isToday = index == 1,
                items = listOf(
                    ScheduleItem(
                        title = "Серия $index",
                        episodeLabel = null,
                        targetUrl = "/series/$index",
                        kind = ReleaseKind.SERIES,
                    ),
                ),
            )
        }
        val initialSchedule = ScheduleMonth(title = "Тест", days = days)
        val refreshedSchedule = initialSchedule.copy(
            days = days.mapIndexed { index, day ->
                if (index == 0) {
                    day.copy(
                        items = day.items.map { it.copy(episodeTitle = "Обновлено") },
                    )
                } else {
                    day
                }
            },
        )
        var state by mutableStateOf(
            ScheduleUiState(isLoading = false, schedule = initialSchedule),
        )

        composeRule.setContent {
            LostFilmTheme {
                ScheduleScreen(
                    state = state,
                    onRetry = {},
                    onOpenItem = {},
                    onModeSelected = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused("Серия 1") }
        composeRule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Серия 15") and hasClickAction())
        composeRule.waitForIdle()
        val scrolledTop = item("Серия 15").assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot.top

        composeRule.runOnIdle {
            state = state.copy(schedule = refreshedSchedule)
        }
        composeRule.waitForIdle()

        val refreshedTop = item("Серия 15").assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot.top
        org.junit.Assert.assertEquals(scrolledTop, refreshedTop, 0.5f)
    }

    @Test
    fun scheduleScreen_duplicateTargetUrlShowsFocusedItemInPreview() {
        val schedule = ScheduleMonth(
            title = "Тест",
            days = listOf(
                ScheduleDay(
                    date = LocalDate.now(),
                    label = "Сегодня",
                    isToday = true,
                    items = listOf(
                        ScheduleItem(
                            title = "Первый",
                            episodeLabel = "1х01",
                            targetUrl = "/series/1",
                            kind = ReleaseKind.SERIES,
                        ),
                    ),
                ),
                ScheduleDay(
                    date = LocalDate.now().plusDays(1),
                    label = "Завтра",
                    isToday = false,
                    items = listOf(
                        ScheduleItem(
                            title = "Второй",
                            episodeLabel = "1х02",
                            targetUrl = "/series/1",
                            kind = ReleaseKind.SERIES,
                        ),
                    ),
                ),
            ),
        )

        composeRule.setContent {
            LostFilmTheme {
                ScheduleScreen(
                    state = ScheduleUiState(isLoading = false, schedule = schedule),
                    onRetry = {},
                    onOpenItem = {},
                    onModeSelected = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused("Первый") }
        item("Второй").performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused("Второй") }
        composeRule.waitForIdle()

        val focusedEpisodeNodes = composeRule.onAllNodes(hasText("1×02"))
            .fetchSemanticsNodes().size
        org.junit.Assert.assertEquals(2, focusedEpisodeNodes)
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun agendaShowsTomorrowBelowThreeReleasesAndUpdatesPreviewAcrossDays() {
        val today = testSchedule().days.single()
        val third = today.items.first().copy(title = "Третий", targetUrl = "/series/3")
        val tomorrow = today.copy(
            date = today.date.plusDays(1),
            label = "Завтра",
            isToday = false,
            items = listOf(third.copy(title = "Четвёртый", targetUrl = "/series/4")),
        )
        val days = listOf(today.copy(items = today.items + third), tomorrow)
        composeRule.setContent {
            LostFilmTheme {
                ScheduleScreen(
                    state = ScheduleUiState(schedule = ScheduleMonth("Тест", days)),
                    onRetry = {},
                    onOpenItem = {},
                    loadPreview = { SchedulePreview(null, null, "IMDb 6.7", "Триллер") },
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused("Серия 1") }
        val first = item("Серия 1").fetchSemanticsNode().boundsInRoot
        val facts = composeRule.onNode(hasText("IMDb 6.7")).assertIsDisplayed()
        org.junit.Assert.assertTrue(facts.fetchSemanticsNode().boundsInRoot.left > first.right)
        item("Четвёртый").assertIsDisplayed()
        for (title in listOf("Серия 1", "Серия 2", "Третий")) {
            item(title).assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        }
        item("Четвёртый").assertIsFocused()
        org.junit.Assert.assertEquals(
            2,
            composeRule.onAllNodes(hasText("Четвёртый")).fetchSemanticsNodes().size,
        )
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun thumbnailStaysInListWhilePreviewLoads() {
        val day = testSchedule().days.single()
        val release = day.items.first().copy(posterUrl = "/Static/Images/1/Posters/icon.jpg")
        val schedule = ScheduleMonth("Тест", listOf(day.copy(items = listOf(release))))
        val preview = kotlinx.coroutines.CompletableDeferred<SchedulePreview>()
        composeRule.setContent {
            LostFilmTheme {
                ScheduleScreen(
                    state = ScheduleUiState(schedule = schedule),
                    onRetry = {},
                    onOpenItem = {},
                    loadPreview = { preview.await() },
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) { isFocused(release.title) }
        val artwork = composeRule.onAllNodes(
            hasContentDescription(release.title),
            useUnmergedTree = true,
        )
        org.junit.Assert.assertEquals(1, artwork.fetchSemanticsNodes().size)
        preview.complete(SchedulePreview("/Static/Images/1/Posters/image.jpg", null, "", null))
        composeRule.waitUntil(timeoutMillis = 5_000) { artwork.fetchSemanticsNodes().size == 2 }
    }

    private fun item(title: String) = composeRule.onNode(hasText(title) and hasClickAction())

    private fun control(title: String) = composeRule.onNode(hasText(title) and hasClickAction())

    private fun isFocused(text: String): Boolean {
        val nodes = composeRule.onAllNodes(hasText(text, substring = true) and hasClickAction())
            .fetchSemanticsNodes()
        return nodes.any { node ->
            SemanticsProperties.Focused in node.config &&
                node.config[SemanticsProperties.Focused]
        }
    }

    private fun testSchedule(prefix: String = "Серия") = ScheduleMonth(
        title = "Тест",
        days = listOf(
            ScheduleDay(
                date = LocalDate.now(),
                label = "Сегодня",
                isToday = true,
                items = listOf(
                    ScheduleItem(
                        title = "$prefix 1",
                        episodeLabel = null,
                        targetUrl = "/series/1",
                        kind = ReleaseKind.SERIES,
                    ),
                    ScheduleItem(
                        title = "$prefix 2",
                        episodeLabel = null,
                        targetUrl = "/series/2",
                        kind = ReleaseKind.SERIES,
                    ),
                ),
            ),
        ),
    )
}
