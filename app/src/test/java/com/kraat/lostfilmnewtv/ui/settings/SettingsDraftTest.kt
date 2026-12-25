package com.kraat.lostfilmnewtv.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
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
@Config(qualifiers = "ru-w853dp-h480dp-land-mdpi")
class SettingsDraftTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val state = mutableStateOf(
        SettingsUiState(
            appliedLostFilmHost = "https://mirror.test",
            lostFilmHost = "other.test",
            hasUnsavedTorrServeChanges = true,
        ),
    )
    private var exits = 0
    private var writes = 0

    private fun back() = rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }

    private fun open() {
        rule.setContent {
            LostFilmTheme {
                SettingsScreen(
                    state.value,
                    SettingsActions(
                        onQualitySelected = {},
                        onUpdateModeSelected = {},
                        onChannelModeSelected = {},
                        onInstallUpdateClick = {},
                        onCheckForUpdatesClick = {},
                        onNavigateBack = { exits++ },
                        onSaveTorrServeClick = {
                            writes++
                            state.value = state.value.copy(savingServer = true)
                        },
                        onSaveLostFilmHostClick = {
                            writes++
                            state.value = state.value.copy(savingMirror = true)
                        },
                    ),
                )
            }
        }
        back()
    }

    private fun press(label: String, key: Key) {
        rule.onNodeWithText(label).assertIsDisplayed().assertIsFocused()
            .performKeyInput { pressKey(key) }
    }

    @Test
    fun discardAndContinueNeverWrite() {
        open()
        press("Продолжить редактирование", Key.DirectionCenter)
        rule.runOnIdle { assertEquals(0, exits) }
        back()
        press("Продолжить редактирование", Key.DirectionDown)
        press("Сохранить", Key.DirectionDown)
        press("Выйти без сохранения", Key.DirectionCenter)
        rule.runOnIdle {
            assertEquals(1, exits)
            assertEquals(0, writes)
        }
    }

    @Test
    fun normalizedDraftExitsImmediately() {
        state.value = state.value.copy(
            lostFilmHost = " mirror.test/ ",
            hasUnsavedTorrServeChanges = false,
        )
        open()
        rule.runOnIdle { assertEquals(1, exits) }
    }

    @Test
    fun waitsForBothWritesAndRetriesOnlyFailedDraft() {
        open()
        press("Продолжить редактирование", Key.DirectionDown)
        press("Сохранить", Key.DirectionCenter)
        rule.runOnIdle {
            assertEquals(2, writes)
            state.value = state.value.copy(savingServer = false, hasUnsavedTorrServeChanges = false)
        }
        rule.runOnIdle {
            assertEquals(0, exits)
            state.value = state.value.copy(savingMirror = false, lostFilmHostStatusText = "Ошибка")
        }
        rule.onNodeWithText("Ошибка", substring = true).assertIsDisplayed()
        rule.runOnIdle { assertEquals(0, exits) }
        press("Продолжить редактирование", Key.DirectionDown)
        press("Сохранить", Key.DirectionCenter)
        rule.runOnIdle {
            assertEquals(3, writes)
            state.value = state.value.copy(
                savingMirror = false,
                lostFilmHost = state.value.appliedLostFilmHost,
            )
        }
        rule.runOnIdle { assertEquals(1, exits) }
    }

    @Test
    fun legacyDestinationsResolve() {
        assertEquals(SettingsSection.TORRSERVE, SettingsSection.fromName("TORRSERVE"))
        assertEquals(SettingsSection.INTERFACE, SettingsSection.fromName("CHANNEL"))
        assertEquals(SettingsSection.SOURCE, SettingsSection.fromName("ACCOUNT"))
        assertEquals(SettingsSection.SOURCE, SettingsSection.fromName("SERVER"))
        assertEquals(SettingsSection.PLAYBACK, SettingsSection.fromName("QUALITY"))
        assertEquals(SettingsSection.INTERFACE, SettingsSection.fromName("HOME_SCREEN"))
        assertEquals(SettingsSection.INTERFACE, SettingsSection.fromName("APPEARANCE"))
    }
}
