package com.kraat.lostfilmnewtv.ui.settings

import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru-w960dp-h540dp-land-mdpi")
@OptIn(ExperimentalComposeUiApi::class)
class SettingsInputTest {
    @get:Rule
    val rule = createComposeRule()

    private val sessions = mutableListOf<EditorInfo>()

    private fun press(tag: String, key: Key) {
        rule.onNodeWithTag("settings-torrserve-$tag").assertIsFocused().assertIsDisplayed()
            .performKeyInput { pressKey(key) }
    }

    private fun checkEditor(variation: Int, action: Int) {
        rule.runOnIdle {
            val editor = sessions.last()
            assertEquals(variation, editor.inputType and InputType.TYPE_MASK_VARIATION)
            assertEquals(action, editor.imeOptions and EditorInfo.IME_MASK_ACTION)
            assertEquals(0, editor.inputType and InputType.TYPE_TEXT_FLAG_AUTO_CORRECT)
        }
    }

    @Test
    fun navigationDoesNotStartInputAndDoneAllowsReopening() {
        rule.setContent {
            InterceptPlatformTextInput(interceptor = { request, _ ->
                val editor = EditorInfo()
                request.createInputConnection(editor)
                sessions.add(editor)
                awaitCancellation()
            }) {
                LostFilmTheme {
                    SettingsScreen(
                        SettingsUiState(
                            currentSection = SettingsSection.TORRSERVE,
                            showMatrixCredentials = true,
                            torrServeBaseUrl = "http://127.0.0.1:8090",
                        ),
                        SettingsActions(
                            onQualitySelected = {},
                            onChannelModeSelected = {},
                            onUpdateModeSelected = {},
                            onInstallUpdateClick = {},
                            onCheckForUpdatesClick = {},
                            onSaveTorrServeClick = { error("Unexpected save") },
                        ),
                    )
                }
            }
        }
        rule.onNodeWithTag("settings-section-torrserve").performKeyInput {
            pressKey(Key.DirectionRight)
        }
        press("phone-address", Key.DirectionDown)
        press("base-url", Key.DirectionDown)
        press("configure", Key.DirectionCenter)
        press("login", Key.DirectionUp)
        press("configure", Key.DirectionUp)
        rule.runOnIdle { assertEquals(0, sessions.size) }
        press("base-url", Key.DirectionCenter)
        checkEditor(InputType.TYPE_TEXT_VARIATION_URI, EditorInfo.IME_ACTION_NEXT)
        press("base-url", Key.DirectionLeft)
        press("base-url", Key.DirectionRight)
        rule.onNodeWithTag("settings-torrserve-base-url").assertIsFocused().performImeAction()
        press("login", Key.DirectionCenter)
        checkEditor(InputType.TYPE_TEXT_VARIATION_NORMAL, EditorInfo.IME_ACTION_NEXT)
        rule.onNodeWithTag("settings-torrserve-login").performImeAction()
        press("password", Key.DirectionCenter)
        checkEditor(InputType.TYPE_TEXT_VARIATION_PASSWORD, EditorInfo.IME_ACTION_DONE)
        rule.onNodeWithTag("settings-torrserve-password").performImeAction()
        val before = rule.runOnIdle { sessions.size }
        press("password", Key.DirectionCenter)
        rule.runOnIdle { assertEquals(before + 1, sessions.size) }
    }
}
