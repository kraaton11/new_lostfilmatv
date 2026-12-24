package com.kraat.lostfilmnewtv.ui.auth

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru-w853dp-h480dp-land-hdpi")
class PhoneLoginPanelTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun qrOnLeftAndRemoteActionsOnRight() {
        val actions = mutableListOf<String>()
        composeRule.setContent {
            LostFilmTheme {
                PhoneLoginPanel(
                    url = "https://example.invalid/demo",
                    onRefresh = { actions.add("refresh") },
                    onCredentials = { actions.add("credentials") },
                    onCancel = { actions.add("cancel") },
                )
            }
        }
        val qr = composeRule.onNodeWithContentDescription("QR code for phone login")
            .assertIsDisplayed().assertWidthIsAtLeast(320.dp).fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithText("Вход с телефона").assertIsDisplayed()
        assertTrue(qr.right < title.fetchSemanticsNode().boundsInRoot.left)
        composeRule.onNodeWithText("по HTTP без шифрования", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Ссылка действует 10 минут").assertIsDisplayed()
        val refresh = composeRule.onNodeWithText("Обновить QR-код")
        val credentials = composeRule.onNodeWithText("Ввести логин и пароль на ТВ")
        val cancel = composeRule.onNodeWithText("Отмена").assertIsDisplayed()
        refresh.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        refresh.performKeyInput { pressKey(Key.DirectionDown) }
        credentials.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        credentials.performKeyInput { pressKey(Key.DirectionDown) }
        cancel.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle {
            assertEquals(listOf("refresh", "credentials", "cancel"), actions)
        }
    }
}
