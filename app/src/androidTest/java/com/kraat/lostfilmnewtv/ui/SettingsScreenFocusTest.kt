package com.kraat.lostfilmnewtv.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.AnnotatedString
import androidx.test.platform.app.InstrumentationRegistry
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClient
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import com.kraat.lostfilmnewtv.playback.WatchedMarkingMode
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode
import com.kraat.lostfilmnewtv.ui.settings.CacheClearState
import com.kraat.lostfilmnewtv.ui.settings.PhoneAddressInput
import com.kraat.lostfilmnewtv.ui.settings.SettingsActions
import com.kraat.lostfilmnewtv.ui.settings.SettingsScreen
import com.kraat.lostfilmnewtv.ui.settings.SettingsSection
import com.kraat.lostfilmnewtv.ui.settings.SettingsUiState
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import com.kraat.lostfilmnewtv.updates.UpdateCheckMode
import kotlinx.coroutines.awaitCancellation
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class SettingsScreenFocusTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun initialFocus_landsOnQualityRailItem_andMovesBetweenZones() {
        composeRule.setContent {
            LostFilmTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        playbackQuality = PlaybackQualityPreference.Q1080,
                        updateMode = UpdateCheckMode.MANUAL,
                        channelMode = AndroidTvChannelMode.ALL_NEW,
                        installedVersionText = "0.1.0",
                        latestVersionText = "0.2.0",
                        statusText = "Доступно обновление",
                        isCheckingForUpdates = false,
                        installUrl = "https://example.test/app.apk",
                    ),
                    actions = SettingsActions(
                        onQualitySelected = {},
                        onUpdateModeSelected = {},
                        onChannelModeSelected = {},
                        onCheckForUpdatesClick = {},
                        onInstallUpdateClick = {},
                    ),
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching {
                composeRule.onNodeWithTag("settings-section-playback").assertIsFocused()
                true
            }.getOrDefault(false)
        }

        composeRule.onNodeWithTag("settings-section-playback").assertIsFocused()
        composeRule.onNodeWithTag("settings-section-playback").performKeyInput {
            keyDown(Key.DirectionRight)
            keyUp(Key.DirectionRight)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings-quality-1080").assertIsFocused()
        composeRule.onNodeWithTag("settings-quality-1080").performKeyInput {
            keyDown(Key.DirectionLeft)
            keyUp(Key.DirectionLeft)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings-section-playback").assertIsFocused()
    }

    @Test
    fun returningToQualitySection_restoresLastFocusedValue() {
        composeRule.setContent {
            LostFilmTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        playbackQuality = PlaybackQualityPreference.Q1080,
                        updateMode = UpdateCheckMode.MANUAL,
                        channelMode = AndroidTvChannelMode.ALL_NEW,
                        installedVersionText = "0.1.0",
                        latestVersionText = null,
                        statusText = null,
                        isCheckingForUpdates = false,
                        installUrl = null,
                    ),
                    actions = SettingsActions(
                        onQualitySelected = {},
                        onUpdateModeSelected = {},
                        onChannelModeSelected = {},
                        onCheckForUpdatesClick = {},
                        onInstallUpdateClick = {},
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("settings-section-playback")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.onNodeWithTag("settings-section-playback").performKeyInput {
            keyDown(Key.DirectionRight)
            keyUp(Key.DirectionRight)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings-quality-720")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.onNodeWithTag("settings-quality-720").assertIsFocused()

        composeRule.onNodeWithTag("settings-section-torrserve")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("settings-section-playback")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("settings-section-playback")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.onNodeWithTag("settings-section-playback").performKeyInput {
            keyDown(Key.DirectionRight)
            keyUp(Key.DirectionRight)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings-quality-720").assertIsFocused()
    }

    @Test
    fun positionToggleAndClearConfirmationAreIndependent() {
        showSettings()
        val toggle = composeRule.onNodeWithTag("settings-remember-position")
        toggle.performSemanticsAction(SemanticsActions.RequestFocus)
        toggle.assertIsSelected().performKeyInput { pressKey(Key.DirectionCenter) }
        toggle.assertIsNotSelected().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("settings-sync-position").assertIsNotEnabled()

        composeRule.onNodeWithTag("settings-clear-position").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithText(
            composeRule.activity.getString(R.string.action_cancel),
        ).performClick()
        toggle.assertIsNotSelected()
    }

    @Test
    fun remoteCanToggleWatchedMarkingIndependently() {
        showSettings(
            SettingsUiState(watchedMarkingMode = WatchedMarkingMode.DISABLED),
            onToggleSaveTorrents = { error("Unexpected torrent history change") },
        )
        composeRule.onNodeWithTag("settings-clear-position")
            .performSemanticsAction(SemanticsActions.RequestFocus)

        composeRule.onNodeWithTag("settings-clear-position").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithTag("settings-sync-position").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithTag("settings-remember-position").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        val next = composeRule.onNodeWithTag("settings-auto-next")
        next.assertIsFocused().assertIsNotSelected().performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        next.assertIsFocused().assertIsSelected().performKeyInput { pressKey(Key.DirectionUp) }
        val marking = composeRule.onNodeWithTag("settings-watched-marking")
        marking.assertIsFocused().assertIsNotSelected()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        marking.assertIsFocused().assertIsSelected()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        marking.assertIsFocused().assertIsNotSelected()
            .performKeyInput { pressKey(Key.DirectionDown) }
        next.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("settings-remember-position").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("settings-sync-position").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("settings-clear-position").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("settings-clear-position").assertIsFocused()
        composeRule.onNodeWithTag("settings-save-torrents").assertDoesNotExist()
    }

    @Test
    fun remoteCanToggleTorrentHistoryAndReturnToCheck() {
        var clicked = false
        showSettings(
            SettingsUiState(currentSection = SettingsSection.TORRSERVE),
            onToggleSaveTorrents = { clicked = true },
        )
        val check = composeRule.onNodeWithTag("settings-torrserve-check")
        check.performSemanticsAction(SemanticsActions.RequestFocus)
        check.performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("settings-torrserve-base-url").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("settings-torrserve-save").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        val history = composeRule.onNodeWithTag("settings-save-torrents")
        history.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { org.junit.Assert.assertTrue(clicked) }
        history.performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithTag("settings-torrserve-save").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithTag("settings-torrserve-base-url").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithTag("settings-torrserve-phone-address").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionRight) }
        check.assertIsFocused()
    }

    @Test
    fun standaloneSilo_movesFocusBetweenAddressAndSaveWithoutCredentials() {
        showSettings(
            SettingsUiState(
                currentSection = SettingsSection.TORRSERVE,
                isTorrServeClientAvailable = false,
            ),
        )
        composeRule.onNodeWithTag("settings-torrserve-configure").assertDoesNotExist()

        composeRule.onNodeWithTag("settings-torrserve-login").assertDoesNotExist()
        composeRule.onNodeWithTag("settings-torrserve-password").assertDoesNotExist()

        composeRule.onNodeWithTag("settings-section-torrserve").performKeyInput {
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionDown)
        }
        val address = composeRule.onNodeWithTag("settings-torrserve-base-url")
        address.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("settings-torrserve-save").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        address.assertIsFocused()
    }

    @Test
    fun playbackFields_restoreFocusAfterReturningToRail() {
        val testPassword = "test-password"
        showSettings(
            SettingsUiState(
                torrServePassword = testPassword,
                installedClients = listOf(TorrServeClient.MATRIX),
                isTorrServeClientAvailable = true,
            ),
        )
        val rail = composeRule.onNodeWithTag("settings-section-playback")
        rail.performSemanticsAction(SemanticsActions.RequestFocus)
        rail.performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithText("Открыть раздел").assertIsDisplayed()
        rail.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithText("Переместить фокус").assertIsDisplayed()

        composeRule.onNodeWithTag("settings-quality-1080").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithTag("settings-quality-720").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithTag("settings-quality-480").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("settings-watched-marking").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithTag("settings-quality-480").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        listOf(
            "settings-watched-marking",
            "settings-auto-next",
            "settings-remember-position",
            "settings-sync-position",
            "settings-clear-position",

        ).forEach { tag ->
            composeRule.onNodeWithTag(tag).assertIsFocused()
                .performKeyInput { pressKey(Key.DirectionDown) }
        }
        composeRule.onNodeWithTag("settings-clear-position").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionLeft) }
        rail.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("settings-section-torrserve").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithTag("settings-torrserve-phone-address").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithTag("settings-torrserve-check").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("settings-torrserve-base-url").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }

        val configure = composeRule.onNodeWithTag("settings-torrserve-configure")
        configure.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithTag("settings-torrserve-base-url").assertIsDisplayed()
        // Drive the test clock explicitly while a focused field animates its cursor.
        composeRule.mainClock.autoAdvance = false
        try {
            fun press(tag: String, key: Key) {
                composeRule.onNodeWithTag(tag).assertIsFocused().performKeyInput { pressKey(key) }
                composeRule.mainClock.advanceTimeBy(300)
            }

            press("settings-torrserve-login", Key.DirectionDown)
            val password = composeRule.onNodeWithTag("settings-torrserve-password")
            val hiddenText = SemanticsMatcher.expectValue(
                SemanticsProperties.EditableText,
                AnnotatedString("•".repeat(testPassword.length)),
            )
            password.assert(hiddenText)
            composeRule.onNodeWithText(
                "По полям",
            ).assertIsDisplayed()
            press("settings-torrserve-password", Key.DirectionDown)
            composeRule.mainClock.autoAdvance = true
            val visibility = composeRule.onNodeWithTag("settings-torrserve-password-visibility")
            visibility.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
            password.assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.EditableText,
                    AnnotatedString(testPassword),
                ),
            )
            visibility.performKeyInput { pressKey(Key.DirectionCenter) }
            password.assert(hiddenText)
            visibility.performKeyInput { pressKey(Key.DirectionDown) }
            composeRule.mainClock.autoAdvance = false
            press("settings-torrserve-save", Key.DirectionUp)
            press("settings-torrserve-password-visibility", Key.DirectionUp)
            composeRule.onNodeWithTag("settings-torrserve-password").assertIsFocused()

            composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
            composeRule.mainClock.advanceTimeBy(300)
            composeRule.onNodeWithText("Открыть раздел").assertIsDisplayed()
            press("settings-section-torrserve", Key.DirectionRight)
            composeRule.onNodeWithTag("settings-torrserve-password").assertIsFocused()
        } finally {
            composeRule.runOnUiThread {
                composeRule.activity.onBackPressedDispatcher.onBackPressed()
            }
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun interface_movesFromThemeToHomeAndRestoresFocus() {
        showSettings()
        val rail = composeRule.onNodeWithTag("settings-section-interface")
        rail.performSemanticsAction(SemanticsActions.RequestFocus)
        rail.performKeyInput { pressKey(Key.DirectionRight) }

        val picker = composeRule.onNodeWithTag("settings-theme-picker")
        composeRule.onNodeWithText("Выбрать тему").assertIsDisplayed()
        picker.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithTag("settings-theme-classic").assertIsFocused()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(
            android.view.KeyEvent.KEYCODE_BACK,
        )
        picker.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        val favorites = composeRule.onNodeWithTag("settings-home-favorites-toggle")
        favorites.assertIsFocused().performKeyInput { pressKey(Key.DirectionLeft) }
        rail.assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        favorites.assertIsFocused()
    }

    @Test
    fun source_movesFromMirrorToAccountAndRestoresFocus() {
        showSettings()
        val rail = composeRule.onNodeWithTag("settings-section-source")
        rail.performSemanticsAction(SemanticsActions.RequestFocus)
        rail.performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithTag("settings-account-auth-action").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("settings-lostfilm-mirror-www.lostfilm.today").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }

        val account = composeRule.onNodeWithTag("settings-account-auth-action")
        account.assertIsFocused().performKeyInput { pressKey(Key.DirectionLeft) }
        rail.assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        account.assertIsFocused()
    }

    @Test
    fun phoneQrCancel_returnsFocusToPhoneAction() {
        val state = mutableStateOf<PhoneAddressInput>(PhoneAddressInput.Idle)
        showSettings(
            SettingsUiState(currentSection = SettingsSection.TORRSERVE),
            phoneInput = { state.value },
            onPhoneStart = {
                state.value =
                    PhoneAddressInput.Waiting("http://192.168.1.2:8765/?t=test")
            },
            onPhoneClose = { state.value = PhoneAddressInput.Idle },
        )
        val phone = composeRule.onNodeWithTag("settings-torrserve-phone-address")
        phone.performScrollTo().performSemanticsAction(SemanticsActions.RequestFocus)
        phone.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithTag("settings-phone-address-qr").assertIsDisplayed()
        composeRule.onNodeWithTag("settings-phone-address-close").assertIsFocused()

        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(
            android.view.KeyEvent.KEYCODE_BACK,
        )

        composeRule.onNodeWithTag("settings-phone-address-qr").assertDoesNotExist()
        phone.assertIsFocused()
    }

    @Test
    fun phoneAddressReceived_opensEditorAndFocusesSave() {
        val state = mutableStateOf<PhoneAddressInput>(PhoneAddressInput.Idle)
        showSettings(
            SettingsUiState(currentSection = SettingsSection.TORRSERVE),
            phoneInput = { state.value },
            onPhoneStart = {
                state.value =
                    PhoneAddressInput.Waiting("http://192.168.1.2:8765/?t=test")
            },
            onPhoneClose = { state.value = PhoneAddressInput.Idle },
        )
        val phone = composeRule.onNodeWithTag("settings-torrserve-phone-address")
        phone.performScrollTo().performSemanticsAction(SemanticsActions.RequestFocus)
        phone.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithTag("settings-phone-address-qr").assertIsDisplayed()

        composeRule.runOnIdle { state.value = PhoneAddressInput.Received }

        composeRule.onNodeWithTag("settings-phone-address-qr").assertDoesNotExist()
        composeRule.onNodeWithTag("settings-torrserve-base-url").assertExists()
        composeRule.onNodeWithTag("settings-torrserve-save").assertIsFocused()
    }

    @Test
    fun mirrorQrReturnsFocusToSourceActions() {
        val state = mutableStateOf<PhoneAddressInput>(PhoneAddressInput.Idle)
        showSettings(
            SettingsUiState(currentSection = SettingsSection.SOURCE),
            phoneInput = { state.value },
            onPhoneStart = {
                state.value =
                    PhoneAddressInput.Waiting("http://192.168.1.2:8765/?t=test")
            },
            onPhoneClose = { state.value = PhoneAddressInput.Idle },
        )
        composeRule.onNodeWithTag("settings-custom-mirror").performScrollTo().performClick()
        val phone = composeRule.onNodeWithTag("settings-lostfilm-phone-address")
        phone.performScrollTo().performSemanticsAction(SemanticsActions.RequestFocus)
        phone.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithTag("settings-phone-address-qr").assertIsDisplayed()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(
            android.view.KeyEvent.KEYCODE_BACK,
        )
        phone.assertIsFocused()

        phone.performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithTag("settings-phone-address-qr").assertIsDisplayed()
        composeRule.runOnIdle { state.value = PhoneAddressInput.Received }

        composeRule.onNodeWithTag("settings-phone-address-qr").assertDoesNotExist()
        composeRule.onNodeWithTag("settings-lostfilm-host-save").assertIsFocused()
    }

    @Test
    fun aboutCacheActionShowsResultAndKeepsFocus() {
        val cacheState = mutableStateOf(CacheClearState.IDLE)
        showSettings(
            SettingsUiState(currentSection = SettingsSection.ABOUT),
            cacheState = cacheState,
        )

        composeRule.onNodeWithTag("settings-section-about")
            .performKeyInput { pressKey(Key.DirectionRight) }
        val help = composeRule.onNodeWithTag("settings-remote-help")
        help.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithTag("remote-help-close").assertIsFocused()
            .performKeyInput { pressKey(Key.Back) }
        help.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("settings-diagnostics").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("settings-about-github-link").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("settings-about-telegram-link").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        val clear = composeRule.onNodeWithTag("settings-clear-cache")
        clear.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithText("Кеш очищен.").assertIsDisplayed()
        clear.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        val reset = composeRule.onNodeWithTag("settings-clear-app-data")
        reset.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithTag("clear-app-data-cancel").assertIsFocused()
            .performKeyInput { pressKey(Key.Back) }
        reset.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        reset.assertIsFocused()
    }

    @Suppress("LongParameterList")
    private fun showSettings(
        initialState: SettingsUiState = SettingsUiState(),
        phoneInput: () -> PhoneAddressInput = { PhoneAddressInput.Idle },
        onPhoneStart: () -> Unit = {},
        onPhoneClose: () -> Unit = {},
        onToggleSaveTorrents: () -> Unit = {},
        cacheState: MutableState<CacheClearState> = mutableStateOf(CacheClearState.IDLE),
    ) {
        val marking = mutableStateOf(initialState.watchedMarkingMode)
        val autoNext = mutableStateOf(initialState.autoNext)
        val rememberPosition = mutableStateOf(initialState.rememberPosition)
        composeRule.setContent {
            // Exercise app focus without letting the device keyboard take the window.
            InterceptPlatformTextInput(interceptor = { _, _ -> awaitCancellation() }) {
                LostFilmTheme {
                    SettingsScreen(
                        state = initialState.copy(
                            watchedMarkingMode = marking.value,
                            autoNext = autoNext.value,
                            rememberPosition = rememberPosition.value,
                            phoneAddressSection = initialState.currentSection,
                            phoneAddressInput = phoneInput(),
                            cacheClearState = cacheState.value,
                            playbackQuality = PlaybackQualityPreference.Q1080,
                            updateMode = UpdateCheckMode.MANUAL,
                            channelMode = AndroidTvChannelMode.ALL_NEW,
                            installedVersionText = "0.1.0",
                            latestVersionText = null,
                            statusText = null,
                            isCheckingForUpdates = false,
                            installUrl = null,
                        ),
                        actions = SettingsActions(
                            onWatchedMarkingModeSelected = { marking.value = it },
                            onToggleSaveTorrents = onToggleSaveTorrents,
                            onToggleAutoNext = { autoNext.value = !autoNext.value },
                            onToggleRememberPosition = {
                                rememberPosition.value =
                                    !rememberPosition.value
                            },
                            onClearCache = { cacheState.value = CacheClearState.CLEARED },
                            onStartPhoneAddressInput = onPhoneStart,
                            onStartPhoneMirrorAddressInput = onPhoneStart,
                            onClosePhoneAddressInput = onPhoneClose,
                            onQualitySelected = {},
                            onUpdateModeSelected = {},
                            onChannelModeSelected = {},
                            onCheckForUpdatesClick = {},
                            onInstallUpdateClick = {},
                        ),
                    )
                }
            }
        }
        composeRule.onNodeWithTag(initialState.currentSection.tag).assertIsFocused()
    }
}
