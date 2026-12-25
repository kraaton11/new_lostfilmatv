package com.kraat.lostfilmnewtv.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
class RemoteSettingsStressTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val state = mutableStateOf(SettingsUiState())

    private fun focused(tag: String) = rule.onNodeWithTag(tag).assertIsDisplayed().assertIsFocused()

    private fun waitFocused(tag: String) {
        rule.waitUntil(5_000) {
            rule.onAllNodesWithTag(tag).fetchSemanticsNodes().any {
                it.config.getOrElse(SemanticsProperties.Focused) { false }
            }
        }
    }

    private fun press(key: Key) {
        rule.onNode(isFocused()).assertIsDisplayed().performKeyInput { pressKey(key) }
    }

    private fun focusedTag(): String =
        rule.onNode(isFocused()).assertIsDisplayed().fetchSemanticsNode()
            .config.getOrElse(SemanticsProperties.TestTag) { "" }

    private fun actions(
        onCheckForUpdatesClick: () -> Unit = {},
        onToggleAutoNext: () -> Unit = {},
    ) = SettingsActions(
        onQualitySelected = {},
        onUpdateModeSelected = {},
        onChannelModeSelected = {},
        onCheckForUpdatesClick = onCheckForUpdatesClick,
        onInstallUpdateClick = {},
        onToggleAutoNext = onToggleAutoNext,
    )

    private fun setScreen(actions: SettingsActions = actions()) {
        rule.setContent {
            LostFilmTheme {
                SettingsScreen(state.value, actions)
            }
        }
    }

    @Test
    fun rapidSectionRailNavigationKeepsFocus() {
        setScreen()
        val sections = SettingsSection.entries
        waitFocused(SettingsSection.PLAYBACK.tag)
        var index = 0
        repeat(40) {
            press(Key.DirectionDown)
            index = (index + 1).coerceAtMost(sections.lastIndex)
            focused(sections[index].tag)
        }
        assertEquals(SettingsSection.ABOUT, sections[index])
        repeat(40) {
            press(Key.DirectionUp)
            index = (index - 1).coerceAtLeast(0)
            focused(sections[index].tag)
        }
        assertEquals(SettingsSection.PLAYBACK, sections[index])
    }

    @Test
    fun rapidPlaybackOptionsNavigationKeepsFocus() {
        setScreen()
        waitFocused(SettingsSection.PLAYBACK.tag)
        press(Key.DirectionRight)
        focused("settings-quality-1080")
        repeat(40) {
            press(Key.DirectionDown)
            rule.onNode(isFocused()).assertIsDisplayed()
        }
        assertEquals("settings-clear-position", focusedTag())
        repeat(40) {
            press(Key.DirectionUp)
            rule.onNode(isFocused()).assertIsDisplayed()
        }
        assertEquals(SettingsSection.PLAYBACK.tag, focusedTag())
    }

    @Test
    fun holdingCenterOnSettingsRowActivatesOnce() {
        var toggles = 0
        setScreen(actions(onToggleAutoNext = { toggles++ }))
        waitFocused(SettingsSection.PLAYBACK.tag)
        press(Key.DirectionRight)
        focused("settings-quality-1080")
        press(Key.DirectionDown)
        focused("settings-watched-marking")
        press(Key.DirectionDown)
        focused("settings-auto-next")
        holdKey(android.view.KeyEvent.KEYCODE_DPAD_CENTER, repeats = 5)
        rule.runOnIdle { assertEquals(1, toggles) }
        focused("settings-auto-next")
    }

    @Test
    fun holdingCenterOnCheckUpdatesActivatesOnce() {
        state.value = SettingsUiState(currentSection = SettingsSection.UPDATES)
        var checks = 0
        setScreen(actions(onCheckForUpdatesClick = { checks++ }))
        waitFocused(SettingsSection.UPDATES.tag)
        press(Key.DirectionRight)
        focused("settings-update-mode-quiet")
        press(Key.DirectionDown)
        focused("settings-update-mode-manual")
        press(Key.DirectionDown)
        focused("settings-action-check-updates")
        holdKey(android.view.KeyEvent.KEYCODE_DPAD_CENTER, repeats = 5)
        rule.runOnIdle { assertEquals(1, checks) }
        focused("settings-action-check-updates")
    }

    private fun holdKey(code: Int, repeats: Int) {
        val start = android.os.SystemClock.uptimeMillis()
        rule.runOnIdle {
            rule.activity.dispatchKeyEvent(
                android.view.KeyEvent(
                    start,
                    start,
                    android.view.KeyEvent.ACTION_DOWN,
                    code,
                    0,
                ),
            )
        }
        rule.waitForIdle()
        repeat(repeats) { index ->
            rule.runOnIdle {
                rule.activity.dispatchKeyEvent(
                    android.view.KeyEvent(
                        start,
                        start + 500 + index * 50L,
                        android.view.KeyEvent.ACTION_DOWN,
                        code,
                        index + 1,
                    ),
                )
            }
            rule.waitForIdle()
        }
        rule.runOnIdle {
            rule.activity.dispatchKeyEvent(
                android.view.KeyEvent(
                    start,
                    start + 500 + repeats * 50L,
                    android.view.KeyEvent.ACTION_UP,
                    code,
                    0,
                ),
            )
        }
        rule.waitForIdle()
    }
}
