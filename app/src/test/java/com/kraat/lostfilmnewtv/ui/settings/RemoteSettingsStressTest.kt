package com.kraat.lostfilmnewtv.ui.settings

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onKeyEvent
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
        onNavigateBack: () -> Unit = {},
        onCheckForUpdatesClick: () -> Unit = {},
        onToggleAutoNext: () -> Unit = {},
    ) = SettingsActions(
        onNavigateBack = onNavigateBack,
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
        assertEquals("settings-readiness", focusedTag())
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
        holdKey(KeyEvent.KEYCODE_DPAD_CENTER, repeats = 5)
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
        holdKey(KeyEvent.KEYCODE_DPAD_CENTER, repeats = 5)
        rule.runOnIdle { assertEquals(1, checks) }
        focused("settings-action-check-updates")
    }

    private fun holdKey(code: Int, repeats: Int) {
        val start = android.os.SystemClock.uptimeMillis()
        rule.runOnIdle {
            rule.activity.dispatchKeyEvent(
                KeyEvent(
                    start,
                    start,
                    KeyEvent.ACTION_DOWN,
                    code,
                    0,
                ),
            )
        }
        rule.waitForIdle()
        repeat(repeats) { index ->
            rule.runOnIdle {
                rule.activity.dispatchKeyEvent(
                    KeyEvent(
                        start,
                        start + 500 + index * 50L,
                        KeyEvent.ACTION_DOWN,
                        code,
                        index + 1,
                    ),
                )
            }
            rule.waitForIdle()
        }
        rule.runOnIdle {
            rule.activity.dispatchKeyEvent(
                KeyEvent(
                    start,
                    start + 500 + repeats * 50L,
                    KeyEvent.ACTION_UP,
                    code,
                    0,
                ),
            )
        }
        rule.waitForIdle()
    }

    private fun dispatch(code: Int) {
        rule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        rule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private fun burst(vararg codes: Int) {
        rule.runOnIdle { codes.forEach(::dispatch) }
    }

    @Test
    fun downRightBeforeRecomposition() {
        setScreen()
        focused(SettingsSection.PLAYBACK.tag)
        burst(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)
        focused("settings-torrserve-phone-address")
    }

    @Test
    fun downCenterBeforeRecomposition() {
        setScreen()
        focused(SettingsSection.PLAYBACK.tag)
        burst(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        focused("settings-torrserve-phone-address")
    }

    @Test
    fun changedSectionCancelsPendingEntry() {
        setScreen()
        focused(SettingsSection.PLAYBACK.tag)
        burst(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN)
        focused(SettingsSection.SOURCE.tag)
        burst(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        focused("settings-account-auth-action")
    }

    @Test
    fun reverseDuringScrollAndReenter() {
        setScreen()
        focused(SettingsSection.PLAYBACK.tag)
        burst(
            KeyEvent.KEYCODE_DPAD_RIGHT,
            *IntArray(9) { KeyEvent.KEYCODE_DPAD_DOWN },
            KeyEvent.KEYCODE_DPAD_UP,
        )
        focused("settings-clear-position")
        burst(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT)
        focused("settings-clear-position")
    }

    @Test
    fun releaseFromHomeDoesNotEnterContent() {
        setScreen()
        focused(SettingsSection.PLAYBACK.tag)
        rule.runOnIdle {
            rule.activity.dispatchKeyEvent(
                KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER),
            )
        }
        focused(SettingsSection.PLAYBACK.tag)
        holdKey(KeyEvent.KEYCODE_DPAD_CENTER, repeats = 5)
        focused("settings-quality-1080")
    }

    @Test
    fun upAtPlaybackIsConsumedBeforeImmediateDown() {
        checkBoundary(SettingsSection.PLAYBACK, SettingsSection.TORRSERVE)
    }

    @Test
    fun downAtAboutIsConsumedBeforeImmediateUp() {
        checkBoundary(SettingsSection.ABOUT, SettingsSection.UPDATES)
    }

    private fun checkBoundary(start: SettingsSection, expected: SettingsSection) {
        val atTop = start == SettingsSection.PLAYBACK
        val outward = if (atTop) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_DOWN
        val escaped = mutableListOf<Int>()
        rule.setContent {
            LostFilmTheme {
                Box(
                    Modifier.onKeyEvent {
                        if (it.nativeKeyEvent.keyCode == outward) {
                            escaped.add(it.nativeKeyEvent.action)
                        }
                        false
                    },
                ) {
                    SettingsScreen(SettingsUiState(currentSection = start), actions())
                }
            }
        }
        focused(start.tag)
        rule.runOnIdle {
            val now = android.os.SystemClock.uptimeMillis()
            rule.activity.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, outward, 0))
            rule.activity.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, outward, 1))
            rule.activity.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, outward, 0))
            dispatch(if (atTop) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP)
        }
        focused(expected.tag)
        assertEquals(emptyList<Int>(), escaped)
    }

    @Test
    fun heldArrowsStopAtRailBoundaries() {
        setScreen()
        focused(SettingsSection.PLAYBACK.tag)
        holdKey(KeyEvent.KEYCODE_DPAD_DOWN, repeats = 8)
        focused(SettingsSection.ABOUT.tag)
        holdKey(KeyEvent.KEYCODE_DPAD_UP, repeats = 8)
        focused(SettingsSection.PLAYBACK.tag)
    }

    @Test
    fun centerDownBeforeSectionChangeAndUpAfter() {
        setScreen()
        focused(SettingsSection.PLAYBACK.tag)
        rule.runOnIdle {
            dispatch(KeyEvent.KEYCODE_DPAD_DOWN)
            rule.activity.dispatchKeyEvent(
                KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER),
            )
        }
        focused(SettingsSection.TORRSERVE.tag)
        rule.runOnIdle {
            rule.activity.dispatchKeyEvent(
                KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER),
            )
        }
        focused("settings-torrserve-phone-address")
    }

    @Test
    fun horizontalRoundTripBeforeRecomposition() {
        state.value = SettingsUiState(currentSection = SettingsSection.TORRSERVE)
        setScreen()
        focused(SettingsSection.TORRSERVE.tag)
        burst(
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_UP,
        )
        focused("settings-torrserve-search")
    }

    @Test
    fun leftCancelsEntryBeforePanelAppears() {
        setScreen()
        focused(SettingsSection.PLAYBACK.tag)
        burst(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT)
        focused(SettingsSection.TORRSERVE.tag)
    }

    @Test
    fun backCancelsEntryBeforePanelAppears() {
        var exits = 0
        setScreen(actions(onNavigateBack = { exits++ }))
        focused(SettingsSection.PLAYBACK.tag)
        rule.runOnIdle {
            dispatch(KeyEvent.KEYCODE_DPAD_DOWN)
            dispatch(KeyEvent.KEYCODE_DPAD_CENTER)
            rule.activity.onBackPressedDispatcher.onBackPressed()
        }
        assertEquals(0, exits)
        focused(SettingsSection.TORRSERVE.tag)
    }
}
