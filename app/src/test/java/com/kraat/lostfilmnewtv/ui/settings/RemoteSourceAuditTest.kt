package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import com.kraat.lostfilmnewtv.updates.UpdateCheckMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
class RemoteSourceAuditTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun customHostOpensEditorAfterCenter() = enterSource(Key.DirectionCenter)

    @Test
    fun customHostOpensEditorAfterRight() = enterSource(Key.DirectionRight)

    private val phone = mutableStateOf<PhoneAddressInput>(PhoneAddressInput.Idle)

    private fun press(tag: String, key: Key) {
        composeRule.onNodeWithTag(tag).assertIsDisplayed().assertIsFocused()
            .performKeyInput { pressKey(key) }
    }

    @Test
    fun cancelAfterErrorReturnsToPhoneButton() {
        enterSource(Key.DirectionRight)
        press("settings-lostfilm-host", Key.DirectionUp)
        press("settings-lostfilm-phone-address", Key.DirectionCenter)
        val close = composeRule.onNodeWithTag("settings-phone-address-close")
        close.assertIsDisplayed().assertIsFocused()
        composeRule.runOnIdle { phone.value = PhoneAddressInput.Error("Ошибка") }
        press("settings-phone-address-close", Key.DirectionCenter)
        close.assertDoesNotExist()
        press("settings-lostfilm-phone-address", Key.DirectionDown)
        composeRule.onNodeWithTag("settings-lostfilm-host").assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun receivedAddressFocusesSave() {
        enterSource(Key.DirectionCenter)
        press("settings-lostfilm-host", Key.DirectionUp)
        press("settings-lostfilm-phone-address", Key.DirectionCenter)
        composeRule.onNodeWithTag("settings-phone-address-close").assertIsFocused()
        composeRule.runOnIdle { phone.value = PhoneAddressInput.Received }
        composeRule.onNodeWithTag("settings-lostfilm-host-save").assertIsDisplayed()
            .assertIsFocused()
    }

    private fun enterSource(key: Key) {
        composeRule.setContent {
            LostFilmTheme {
                SettingsScreen(
                    activeLostFilmHost = "https://custom.example",
                    state = SettingsUiState(
                        phoneAddressSection = SettingsSection.SOURCE,
                        phoneAddressInput = phone.value,
                        currentSection = SettingsSection.SOURCE,
                        playbackQuality = PlaybackQualityPreference.Q1080,
                        updateMode = UpdateCheckMode.MANUAL,
                        channelMode = AndroidTvChannelMode.ALL_NEW,
                        isTorrServeClientAvailable = true,
                        installedVersionText = "0.1.0",
                        latestVersionText = null,
                        statusText = null,
                        isCheckingForUpdates = false,
                        installUrl = null,
                    ),
                    actions = SettingsActions(
                        onStartPhoneMirrorAddressInput = {
                            phone.value = PhoneAddressInput.Starting
                        },
                        onClosePhoneAddressInput = { phone.value = PhoneAddressInput.Idle },
                        onQualitySelected = {},
                        onUpdateModeSelected = {},
                        onChannelModeSelected = {},
                        onCheckForUpdatesClick = {},
                        onInstallUpdateClick = {},
                    ),
                )
            }
        }
        composeRule.onNodeWithTag("settings-section-source").assertIsDisplayed().assertIsFocused()
            .performKeyInput { pressKey(key) }
        composeRule.onNodeWithTag(
            "settings-account-auth-action",
        ).assertIsDisplayed().assertIsFocused()
        repeat(com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl.selectableMirrors.size + 3) {
            composeRule.onNode(androidx.compose.ui.test.isFocused())
                .performKeyInput { pressKey(Key.DirectionDown) }
        }
        press("settings-custom-mirror", Key.DirectionCenter)
        composeRule.onNodeWithTag("settings-lostfilm-host").assertIsDisplayed().assertIsFocused()
    }
}
