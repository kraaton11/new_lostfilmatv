package com.kraat.lostfilmnewtv.ui.search

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import com.kraat.lostfilmnewtv.data.model.LostFilmSearchItem
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
class SearchScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun remoteRetryReplacesErrorWithLoadingAndEmptyResult() {
        val message =
            "Не удалось получить результаты поиска. Проверьте подключение и повторите попытку."
        val state = mutableStateOf(
            SearchUiState(query = "кино", submittedQuery = "кино", errorMessage = message),
        )
        composeRule.setContent {
            LostFilmTheme(AppTheme.BLUE) {
                SearchScreen(
                    state = state.value,
                    onQueryChanged = {},
                    onSearchTriggered = {},
                    onRetry = {
                        state.value = state.value.copy(isLoading = true, errorMessage = null)
                    },
                    onOpenItem = {},
                )
            }
        }

        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.onNodeWithTag("search-retry").assertIsFocused()
        composeRule.onNodeWithTag("search-submit")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.runOnIdle { state.value = state.value.copy(query = "фильм") }
        composeRule.onNodeWithTag("search-submit").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("search-retry").assertIsDisplayed().assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithTag("search-loading").assertIsDisplayed()
        composeRule.onNodeWithTag("search-retry").assertDoesNotExist()

        composeRule.runOnIdle { state.value = state.value.copy(isLoading = false) }
        composeRule.onNodeWithText("По запросу ничего не найдено").assertIsDisplayed()
        composeRule.onNodeWithTag("search-query-input").assertIsFocused()
    }

    @Test
    fun editingAfterErrorKeepsFocusOnQueryWhenResultsArrive() {
        val state = mutableStateOf(
            SearchUiState(query = "кино", submittedQuery = "кино", errorMessage = "Нет сети"),
        )
        composeRule.setContent {
            LostFilmTheme(AppTheme.BLUE) {
                SearchScreen(
                    state = state.value,
                    onQueryChanged = {
                        state.value = state.value.copy(
                            query = it,
                            submittedQuery = it,
                            isLoading = true,
                            errorMessage = null,
                        )
                    },
                    onSearchTriggered = {},
                    onRetry = {},
                    onOpenItem = {},
                )
            }
        }
        composeRule.onNodeWithTag("search-retry").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithTag("search-query-input").assertIsFocused()
            .performTextInput("а")
        composeRule.runOnIdle {
            check(state.value.isLoading)
            val item = LostFilmSearchItem("Кино", targetUrl = "/film", kind = ReleaseKind.MOVIE)
            state.value = state.value.copy(isLoading = false, items = listOf(item))
        }
        composeRule.onNodeWithTag("search-query-input").assertIsFocused()
    }
}
