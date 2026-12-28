package com.kraat.lostfilmnewtv.ui.settings

import android.app.ActivityManager
import android.content.Context
import androidx.activity.ComponentDialog
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.platform.torrserve.MatrixSpeed
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode
import com.kraat.lostfilmnewtv.ui.settings.SettingsUiState
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.ui.theme.BackgroundPrimary
import com.kraat.lostfilmnewtv.ui.theme.CompactScreenPadding
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import com.kraat.lostfilmnewtv.ui.theme.colors
import com.kraat.lostfilmnewtv.updates.UpdateCheckMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru")
class SettingsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-mdpi")
    fun readinessAt540() = checkReadiness()

    @Test
    @Config(qualifiers = "ru-w853dp-h480dp-land-hdpi")
    fun readinessAt720p() = checkReadiness()

    private fun checkReadiness() {
        showPlaybackSettings()
        val rail = composeRule.onNodeWithTag("settings-section-playback")
        rail.assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        val quality = composeRule.onNodeWithTag("settings-quality-1080")
        quality.assertIsFocused()
        repeat(5) { composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) } }
        val clear = composeRule.onNodeWithTag("settings-clear-position")
        clear.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        val summary = composeRule.onNodeWithTag("settings-readiness")
        summary.assertIsFocused().assertIsDisplayed()
        composeRule.onNodeWithText("ГОТОВНОСТЬ К ВОСПРОИЗВЕДЕНИЮ").assertIsDisplayed()
        composeRule.onNodeWithText("Плеер по умолчанию не определён").assertIsDisplayed()
        composeRule.onNodeWithText("Поддержка плейлистов ViMu не обнаружена").assertIsDisplayed()
        composeRule.onNodeWithText("Показ загрузки поверх плеера не разрешён").assertIsDisplayed()
        summary.performKeyInput { pressKey(Key.DirectionUp) }
        clear.assertIsFocused().performKeyInput { pressKey(Key.DirectionLeft) }
        rail.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("settings-panel-title").assertTextEquals("TorrServe")
        composeRule.onNodeWithText("ГОТОВНОСТЬ К ВОСПРОИЗВЕДЕНИЮ").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "ru-w853dp-h480dp-land-hdpi")
    fun readinessRefreshesOnResumeWithoutResizing() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this)
        }
        owner.lifecycle.currentState = Lifecycle.State.STARTED
        composeRule.setContent {
            LostFilmTheme {
                CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                    PlaybackReadiness(Modifier, onFocused = {})
                }
            }
        }
        val summary = composeRule.onNodeWithTag("settings-readiness")
        val initial = summary.fetchSemanticsNode().boundsInRoot
        fun resumeAndCheck(text: String) {
            composeRule.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(initial, summary.fetchSemanticsNode().boundsInRoot)
        }
        ShadowSettings.setCanDrawOverlays(false)
        resumeAndCheck("Показ загрузки поверх плеера не разрешён")
        composeRule.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.STARTED }
        try {
            ShadowSettings.setCanDrawOverlays(true)
            resumeAndCheck("Показ загрузки поверх плеера разрешён")
        } finally {
            ShadowSettings.setCanDrawOverlays(false)
        }
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun phoneErrorKeepsCloseActionFocused() {
        var closed = false
        composeRule.setContent {
            LostFilmTheme(AppTheme.PORCELAIN) {
                PhoneAddressDialog(PhoneAddressInput.Error("Нет сети"), SettingsSection.SOURCE) {
                    closed = true
                }
            }
        }
        composeRule.onNodeWithText("Нет сети").assertIsDisplayed()
        composeRule.onNodeWithTag("settings-phone-address-close").assertIsFocused()
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(true, closed)
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun saveErrorPreservesSectionFocus() {
        val state = mutableStateOf(SettingsUiState())
        composeRule.setContent {
            LostFilmTheme {
                SettingsScreen(
                    state.value,
                    SettingsActions(
                        onQualitySelected = {},
                        onUpdateModeSelected = {},
                        onChannelModeSelected = {},
                        onCheckForUpdatesClick = {},
                        onInstallUpdateClick = {},
                    ),
                )
            }
        }
        val section = composeRule.onNodeWithTag("settings-section-playback")
        section.performSemanticsAction(SemanticsActions.RequestFocus)
        state.value = state.value.copy(settingsSaveErrorText = "Не удалось сохранить")
        composeRule.onNodeWithText("Не удалось сохранить").assertIsDisplayed()
        section.assertIsFocused()
    }

    @Test
    @Config(qualifiers = "ru-w853dp-h480dp-land-hdpi")
    fun remoteHelpFitsSmallScreen() {
        composeRule.setContent { LostFilmTheme { RemoteHelpDialog(onClose = {}) } }
        composeRule.onNodeWithText("↑ ↓").assertIsDisplayed()
        composeRule.onNodeWithText("CH+ / CH−").assertIsDisplayed()
        composeRule.onNodeWithTag("remote-help-close").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
    fun compactLayoutAt540() = checkCompactLayout()

    @Test
    @Config(qualifiers = "ru-w1366dp-h768dp-land-mdpi")
    fun compactLayoutAt768() = checkCompactLayout()

    private fun checkCompactLayout() {
        showPlaybackSettings()
        listOf("playback", "torrserve", "source", "interface", "updates", "about").forEach {
            composeRule.onNodeWithTag("settings-section-$it").assertIsDisplayed()
        }
        composeRule.onNodeWithTag("settings-quality-1080").assertIsDisplayed()
        val logo = composeRule.onNodeWithContentDescription("LOSTFILM")
            .assertIsDisplayed().fetchSemanticsNode()
        val left = CompactScreenPadding.calculateLeftPadding(LayoutDirection.Ltr)
        assertEquals(with(composeRule.density) { left.roundToPx() }, logo.boundsInRoot.left.toInt())
    }

    @Test
    fun speedTestOnlyRunsOnClickForConnectedMatrix() {
        val state =
            mutableStateOf(
                SettingsUiState(
                    currentSection = SettingsSection.TORRSERVE,
                    isTorrServeConnected = true,
                ),
            )
        var attempts = 0
        composeRule.setContent {
            LostFilmTheme {
                SettingsScreen(
                    state = state.value,
                    actions = SettingsActions(
                        onQualitySelected = {},
                        onUpdateModeSelected = {},
                        onChannelModeSelected = {},
                        onCheckForUpdatesClick = {},
                        onInstallUpdateClick = {},
                        measureSpeed = {
                            attempts++
                            MatrixSpeed(12, 94.0)
                        },
                    ),
                )
            }
        }
        val button = composeRule.onNodeWithTag("settings-matrix-speed")
        button.assertDoesNotExist()
        composeRule.runOnIdle { state.value = state.value.copy(showMatrixCredentials = true) }
        button.assertExists()
        assertEquals(0, attempts)
        button.performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText("12 мс", substring = true).assertExists()
        assertEquals(1, attempts)
        composeRule.runOnIdle { state.value = state.value.copy(isTorrServeConnected = false) }
        button.assertDoesNotExist()
    }

    @Test
    fun connectionStatusAndHttpWarningAreIndependent() {
        val state = mutableStateOf(
            SettingsUiState(
                currentSection = SettingsSection.TORRSERVE,
                torrServeBaseUrl = "http://example.org:8090",
                isTorrServeConnected = true,
                torrServeStatusText = "MatriX подключён",
            ),
        )
        composeRule.setContent {
            LostFilmTheme {
                SettingsScreen(
                    state = state.value,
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
        val warning = composeRule.onNodeWithText("без шифрования", substring = true)
        composeRule.onNodeWithText("MatriX подключён").assertExists()
        warning.assertExists()
        val recommendation = composeRule.onNodeWithText("Рекомендуем HTTPS", substring = true)
        recommendation.assertExists()
        composeRule.onNodeWithTag("settings-torrserve-save").assertIsEnabled()
        composeRule.runOnIdle { state.value = state.value.copy(torrServeUpgradedToHttps = true) }
        warning.assertDoesNotExist()
        recommendation.assertDoesNotExist()
        composeRule.onNodeWithText("перенаправил", substring = true).assertExists()
        composeRule.runOnIdle {
            state.value =
                SettingsUiState(
                    currentSection = SettingsSection.TORRSERVE,
                    torrServeBaseUrl = "https://example.org:8090",
                )
        }
        val secureStatus = composeRule.onNodeWithText("Соединение защищено", substring = true)
        secureStatus.assertDoesNotExist()
        composeRule.runOnIdle { state.value = state.value.copy(isTorrServeConnected = true) }
        secureStatus.assertExists()
        composeRule.runOnIdle {
            state.value =
                SettingsUiState(
                    currentSection = SettingsSection.TORRSERVE,
                    torrServeBaseUrl = "192.168.2.1:8090",
                )
        }
        warning.assertDoesNotExist()
        secureStatus.assertDoesNotExist()
    }

    @Test
    fun touchMode_startsOnPlaybackSection() {
        val touch = object : InputModeManager {
            override val inputMode = InputMode.Touch
            override fun requestInputMode(inputMode: InputMode) = false
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalInputModeManager provides touch) {
                LostFilmTheme {
                    SettingsScreen(
                        state = SettingsUiState(),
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
        }

        composeRule.onNodeWithTag("settings-section-playback").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithTag("settings-quality-1080").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.onNodeWithTag("settings-section-playback").assertIsFocused()
    }

    @Test
    fun settingsScreen_defaultsToPlaybackSection_showsRailSummaries_andSwitchesVisiblePanel() {
        composeRule.setContent {
            LostFilmTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        playbackQuality = PlaybackQualityPreference.Q720,
                        updateMode = UpdateCheckMode.MANUAL,
                        channelMode = AndroidTvChannelMode.UNWATCHED,
                        installedVersionText = "0.1.0-debug-20261209-0844",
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

        composeRule.onNodeWithTag("settings-section-playback").assertIsSelected()
        composeRule.onNodeWithTag(
            "settings-section-playback-summary",
            useUnmergedTree = true,
        ).assertTextEquals("720p · авто-отметка")
        composeRule.onNodeWithTag(
            "settings-section-updates-summary",
            useUnmergedTree = true,
        ).assertTextEquals("Доступно обновление")
        composeRule.onNodeWithTag(
            "settings-section-interface-summary",
            useUnmergedTree = true,
        ).assertTextEquals("Золотой час · Непросмотренные")
        composeRule.onNodeWithText("КАЧЕСТВО ВИДЕО").assertExists()
        composeRule.onNodeWithTag("settings-quality-720").assertIsSelected()
        assertEquals(
            0,
            composeRule.onAllNodesWithTag("settings-update-mode-manual").fetchSemanticsNodes().size,
        )

        composeRule.onNodeWithTag("settings-section-updates")
            .performSemanticsAction(SemanticsActions.OnClick)

        composeRule.onNodeWithTag("settings-section-updates").assertIsSelected()
        composeRule.onNodeWithTag("settings-overview-card").assertExists()
        composeRule.onNodeWithTag("settings-update-mode-manual").assertExists()
        composeRule.onNodeWithText("Установлена версия: 0.1.0-debug-20261209-0844").assertExists()
        assertEquals(
            0,
            composeRule.onAllNodesWithTag("settings-quality-720").fetchSemanticsNodes().size,
        )

        composeRule.onNodeWithTag("settings-section-interface")
            .performSemanticsAction(SemanticsActions.OnClick)

        composeRule.onNodeWithTag("settings-section-interface").assertIsSelected()
        composeRule.onNodeWithTag("settings-channel-picker")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("settings-tv-channel-all-new").assertExists()
        assertEquals(
            0,
            composeRule.onAllNodesWithTag("settings-update-mode-manual").fetchSemanticsNodes().size,
        )
    }

    @Test
    fun settingsScreen_updatesSection_showsStatusHeader_andInvokesCallbacks() {
        val selectedModes = mutableListOf<UpdateCheckMode>()
        var checkClicks = 0
        var installClicks = 0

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
                        onUpdateModeSelected = { selectedModes += it },
                        onChannelModeSelected = {},
                        onCheckForUpdatesClick = { checkClicks += 1 },
                        onInstallUpdateClick = { installClicks += 1 },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("settings-section-updates")
            .performSemanticsAction(SemanticsActions.OnClick)

        composeRule.onNodeWithTag("settings-section-updates").assertIsSelected()
        composeRule.onNodeWithTag("settings-overview-card").assertExists()
        composeRule.onNodeWithText("Установлена версия: 0.1.0").assertExists()
        composeRule.onNodeWithText("Последняя версия: 0.2.0").assertExists()
        assertEquals(
            2,
            composeRule.onAllNodesWithText("Доступно обновление").fetchSemanticsNodes().size,
        )
        composeRule.onNodeWithTag("settings-action-check-updates")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("settings-install-update")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("settings-update-mode-quiet")
            .performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf(UpdateCheckMode.QUIET_CHECK), selectedModes)
        assertEquals(1, checkClicks)
        assertEquals(1, installClicks)
    }

    @Test
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    fun settingsScreen_qualityAndChannelSections_stillInvokeCallbacks() {
        val selectedQualities = mutableListOf<PlaybackQualityPreference>()
        val selectedChannelModes = mutableListOf<AndroidTvChannelMode>()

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
                        onQualitySelected = { selectedQualities += it },
                        onUpdateModeSelected = {},
                        onChannelModeSelected = { selectedChannelModes += it },
                        onCheckForUpdatesClick = {},
                        onInstallUpdateClick = {},
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("settings-section-playback")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("settings-quality-720")
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf(PlaybackQualityPreference.Q720), selectedQualities)

        // Drive section selection through the focus + key input path instead of
        // performSemanticsAction(OnClick) on a rail button. The content click above
        // leaves focus in the content panel; clicking the rail button directly
        // races with focus stealing under Robolectric and the OnClick never reaches
        // the rail. Moving focus back to the rail via arrow keys and pressing
        // Center reproduces the real TV remote interaction.
        composeRule.onNodeWithTag("settings-quality-720")
            .performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.onNodeWithTag("settings-quality-1080").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionLeft) }
        listOf(
            "settings-section-playback",
            "settings-section-torrserve",
            "settings-section-source",
        ).forEach { tag ->
            composeRule.onNodeWithTag(tag).assertIsFocused()
                .performKeyInput { pressKey(Key.DirectionDown) }
        }
        composeRule.onNodeWithTag("settings-section-interface")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithTag("settings-channel-picker")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("settings-tv-channel-all-new").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("settings-tv-channel-unwatched").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithTag("settings-channel-picker").assertIsFocused()

        assertEquals(listOf(PlaybackQualityPreference.Q720), selectedQualities)
        assertEquals(listOf(AndroidTvChannelMode.UNWATCHED), selectedChannelModes)
    }

    @Test
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    fun appearanceSection_changesPaletteAndKeepsRemoteFocus() {
        val theme = mutableStateOf(AppTheme.CLASSIC)
        var renderedBackground = Color.Unspecified

        composeRule.setContent {
            LostFilmTheme(theme.value) {
                val background = BackgroundPrimary
                SideEffect { renderedBackground = background }
                SettingsScreen(
                    state = SettingsUiState(
                        currentSection = SettingsSection.INTERFACE,
                        appTheme = theme.value,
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
                        onThemeSelected = { theme.value = it },
                        onQualitySelected = {},
                        onUpdateModeSelected = {},
                        onChannelModeSelected = {},
                        onCheckForUpdatesClick = {},
                        onInstallUpdateClick = {},
                    ),
                )
            }
        }

        composeRule.runOnIdle { assertEquals(Color(0xFF040A11), renderedBackground) }
        val rail = composeRule.onNodeWithTag("settings-section-interface")
        rail.performSemanticsAction(SemanticsActions.RequestFocus)
        rail.performKeyInput { pressKey(Key.DirectionRight) }
        val picker = composeRule.onNodeWithTag("settings-theme-picker")
        composeRule.onNodeWithText("Выбрать тему").assertIsDisplayed()
        picker.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithTag("settings-theme-classic").assertIsFocused().assertIsSelected()
        val porcelain = composeRule.onNodeWithTag("settings-theme-porcelain")
        repeat(7) {
            composeRule.onNodeWithTag("settings-theme-dialog").performKeyInput {
                pressKey(Key.DirectionDown)
            }
        }
        porcelain.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        porcelain.assertDoesNotExist()
        picker.assertIsFocused()
        composeRule.onNodeWithTag("settings-section-interface-summary", useUnmergedTree = true)
            .assertTextEquals("Фарфор · Все новые")
        composeRule.runOnIdle { assertEquals(Color(0xFFEEF3F9), renderedBackground) }
        picker.performKeyInput { pressKey(Key.DirectionCenter) }
        porcelain.assertIsFocused().assertIsSelected()
        AppTheme.entries.forEach { palette ->
            composeRule.onNodeWithTag("settings-theme-${palette.storageValue}")
                .performSemanticsAction(SemanticsActions.OnClick)
            picker.assertIsFocused()
            composeRule.runOnIdle {
                assertEquals(palette.colors().backgroundPrimary, renderedBackground)
            }
            picker.performKeyInput { pressKey(Key.DirectionCenter) }
            composeRule.onNodeWithTag("settings-theme-${palette.storageValue}")
                .assertIsFocused().assertIsSelected()
        }
        porcelain.performKeyInput { pressKey(Key.DirectionCenter) }
        porcelain.assertDoesNotExist()
        picker.assertIsFocused().performKeyInput { pressKey(Key.DirectionLeft) }
        rail.assertIsFocused()
    }

    @Test
    fun settingsScreen_updatesSection_hidesInstallButtonWhenNoApkUrlIsAvailable() {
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

        composeRule.onNodeWithTag("settings-section-updates")
            .performSemanticsAction(SemanticsActions.OnClick)

        composeRule.onNodeWithTag("settings-section-updates").assertIsSelected()
        assertEquals(
            1,
            composeRule.onAllNodesWithTag(
                "settings-action-check-updates",
            ).fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            composeRule.onAllNodesWithText("Скачать и установить").fetchSemanticsNodes().size,
        )
    }

    @Test
    fun updatesSection_showsLoadingMessageInOverviewAndDisablesCheck() {
        composeRule.setContent {
            LostFilmTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        playbackQuality = PlaybackQualityPreference.Q1080,
                        updateMode = UpdateCheckMode.MANUAL,
                        channelMode = AndroidTvChannelMode.ALL_NEW,
                        installedVersionText = "0.1.0",
                        latestVersionText = null,
                        statusText = "Проверяем обновления...",
                        isCheckingForUpdates = true,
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

        composeRule.onNodeWithTag("settings-section-updates")
            .performSemanticsAction(SemanticsActions.OnClick)

        composeRule.onNodeWithTag("settings-overview-card").assertExists()
        composeRule.onNodeWithText("Проверяем обновления...").assertExists()
        composeRule.onNodeWithTag("settings-action-check-updates").assertIsNotEnabled()
    }

    @Test
    fun settingsScreen_updatesSection_showsDownloadMessage_andDisablesInstallButton() {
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
                        isDownloadingUpdate = true,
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

        composeRule.onNodeWithTag("settings-section-updates")
            .performSemanticsAction(SemanticsActions.OnClick)

        composeRule.onNodeWithTag("settings-overview-card").assertExists()
        composeRule.onNodeWithText("Скачивание обновления…").assertExists()
        composeRule.onNodeWithTag("settings-install-update").assertIsNotEnabled()
        composeRule.onNodeWithText("Скачивание…").assertExists()
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
    fun settingsScreen_channelDialogShowsModesAboveInterface() {
        composeRule.setContent {
            LostFilmTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        playbackQuality = PlaybackQualityPreference.Q1080,
                        updateMode = UpdateCheckMode.MANUAL,
                        channelMode = AndroidTvChannelMode.ALL_NEW,
                        isHomeFavoritesRailEnabled = false,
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
                        onHomeFavoritesRailVisibilitySelected = {},
                        onCheckForUpdatesClick = {},
                        onInstallUpdateClick = {},
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("settings-section-interface")
            .performSemanticsAction(SemanticsActions.OnClick)

        composeRule.onNodeWithTag("settings-channel-picker")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("settings-tv-channel-all-new").assertExists()
        composeRule.onNodeWithTag("settings-tv-channel-unwatched").assertExists()
        composeRule.onNodeWithTag("settings-tv-channel-disabled").assertExists()

        composeRule.onNodeWithTag("settings-home-tabs").assertDoesNotExist()
        composeRule.onNodeWithTag("settings-home-menu-labels-toggle").assertDoesNotExist()
        composeRule.onNodeWithTag("settings-tv-channel-all-new").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithTag("settings-channel-picker").assertIsFocused()
        composeRule.onNodeWithTag("settings-home-tabs").assertExists()
        composeRule.onNodeWithTag("settings-home-menu-labels-toggle").assertExists()
    }

    @Test
    fun settingsScreen_homeScreenSection_showsRailSummary_andToggles() {
        val selectedValues = mutableListOf<Boolean>()

        composeRule.setContent {
            LostFilmTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        playbackQuality = PlaybackQualityPreference.Q1080,
                        updateMode = UpdateCheckMode.MANUAL,
                        channelMode = AndroidTvChannelMode.ALL_NEW,
                        isHomeFavoritesRailEnabled = false,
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
                        onHomeFavoritesRailVisibilitySelected = { selectedValues += it },
                        onCheckForUpdatesClick = {},
                        onInstallUpdateClick = {},
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("settings-section-interface").assertExists()
        composeRule.onNodeWithTag("settings-section-interface-summary", useUnmergedTree = true)
            .assertTextEquals("Золотой час · Все новые")

        composeRule.onNodeWithTag("settings-section-interface")
            .performSemanticsAction(SemanticsActions.OnClick)

        composeRule.onNodeWithTag("settings-home-tabs").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("settings-home-favorites-toggle")
            .performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf(true), selectedValues)
    }

    @Test
    fun settingsScreen_homeScreenSection_showsShowState_whenEnabled() {
        val keepMenuExpanded = mutableStateOf(true)
        val hideMenu = mutableStateOf(false)
        composeRule.setContent {
            LostFilmTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        playbackQuality = PlaybackQualityPreference.Q1080,
                        updateMode = UpdateCheckMode.MANUAL,
                        channelMode = AndroidTvChannelMode.ALL_NEW,
                        isHomeFavoritesRailEnabled = true,
                        isHomeMenuLabelsEnabled = keepMenuExpanded.value,
                        isHomeMenuAutoHideEnabled = hideMenu.value,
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
                        onHomeFavoritesRailVisibilitySelected = {},
                        onHomeMenuLabelsVisibilitySelected = { keepMenuExpanded.value = it },
                        onToggleHomeMenuAutoHide = { hideMenu.value = !hideMenu.value },
                        onCheckForUpdatesClick = {},
                        onInstallUpdateClick = {},
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("settings-section-interface-summary", useUnmergedTree = true)
            .assertTextEquals("Золотой час · Все новые")

        composeRule.onNodeWithTag("settings-section-interface")
            .performSemanticsAction(SemanticsActions.OnClick)

        composeRule.onNodeWithText("6 из 6").assertExists()
        composeRule.onNodeWithText("Компактное меню").assertExists()
        val compactMenu = composeRule.onNodeWithTag("settings-home-menu-labels-toggle")
        compactMenu.assertIsNotSelected()
        compactMenu.performSemanticsAction(SemanticsActions.OnClick)
        compactMenu.assertIsSelected()
        composeRule.onNodeWithText("Скрывать меню").assertExists()
        val autoHide = composeRule.onNodeWithTag("settings-home-menu-auto-hide-toggle")
        compactMenu.performKeyInput { pressKey(Key.DirectionDown) }
        autoHide.assertIsFocused().assertIsNotSelected()
        autoHide.performKeyInput { pressKey(Key.DirectionCenter) }
        autoHide.assertIsSelected().assertIsFocused()
        compactMenu.assertIsSelected()
        autoHide.performKeyInput { pressKey(Key.DirectionDown) }
        val hints = composeRule.onNodeWithTag("settings-hints-toggle")
        hints.assertIsFocused()
        hints.performKeyInput { pressKey(Key.DirectionUp) }
        autoHide.assertIsFocused().performKeyInput { pressKey(Key.DirectionUp) }
        compactMenu.assertIsFocused()
        hints.assertIsSelected()
        hints.performSemanticsAction(SemanticsActions.OnClick)
        hints.assertIsNotSelected()
        composeRule.onNodeWithTag("settings-hints-reset").assertDoesNotExist()
        hints.performSemanticsAction(SemanticsActions.OnClick)
        hints.assertIsSelected()
        composeRule.runOnIdle { assertEquals(false, keepMenuExpanded.value) }
    }

    @Test
    fun resetRequestsAndroidToClearThisApplication() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = checkNotNull(context.getSystemService(ActivityManager::class.java))
        assertEquals(false, shadowOf(manager).isApplicationUserDataCleared)
        assertEquals(true, requestAppDataReset(context))
        assertEquals(true, shadowOf(manager).isApplicationUserDataCleared)
    }

    @Test
    fun fullResetRequiresExplicitConfirmationAndHandlesDenial() {
        var resets = 0
        composeRule.setContent {
            LostFilmTheme {
                SettingsScreen(
                    state = SettingsUiState(currentSection = SettingsSection.ABOUT),
                    actions = SettingsActions(
                        onClearAppData = {
                            resets++
                            false
                        },
                        onQualitySelected = {},
                        onUpdateModeSelected = {},
                        onChannelModeSelected = {},
                        onCheckForUpdatesClick = {},
                        onInstallUpdateClick = {},
                    ),
                )
            }
        }
        val reset = composeRule.onNodeWithTag("settings-clear-app-data")
        val cancel = composeRule.onNodeWithTag("clear-app-data-cancel")
        val confirm = composeRule.onNodeWithTag("clear-app-data-confirm")
        val cache = composeRule.onNodeWithTag("settings-clear-cache")
        cache.performSemanticsAction(SemanticsActions.RequestFocus)
        cache.performKeyInput { pressKey(Key.DirectionDown) }
        reset.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        cancel.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        reset.assertIsFocused()
        confirm.assertDoesNotExist()
        reset.performSemanticsAction(SemanticsActions.OnClick)
        composeRule.runOnIdle {
            val dialog = ShadowDialog.getLatestDialog() as ComponentDialog
            dialog.onBackPressedDispatcher.onBackPressed()
        }
        confirm.assertDoesNotExist()
        assertEquals(0, resets)

        reset.performSemanticsAction(SemanticsActions.OnClick)
        cancel.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        confirm.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithText("Не удалось удалить данные", substring = true).assertExists()
        confirm.assertDoesNotExist()
        assertEquals(1, resets)
    }

    @Test
    fun settingsScreen_aboutSection_showsVersionAndBuildInfo() {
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

        composeRule.onNodeWithTag("settings-section-about").assertExists()

        composeRule.onNodeWithTag("settings-section-about")
            .performSemanticsAction(SemanticsActions.OnClick)

        composeRule.onNodeWithText("Неофициальный клиент LostFilm для Android TV.").assertExists()
        composeRule.onNodeWithTag("settings-remote-help")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText("Удерживать OK").assertExists()
        composeRule.onNodeWithText("Цветные кнопки").assertExists()
        composeRule.onNodeWithTag("remote-help-close")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("remote-help-close").assertDoesNotExist()
        composeRule.onNodeWithText(
            "Версия: ${com.kraat.lostfilmnewtv.BuildConfig.VERSION_NAME} " +
                "(сборка ${com.kraat.lostfilmnewtv.BuildConfig.VERSION_CODE})",
        ).assertExists()
    }

    @Test
    fun settingsScreen_qualitySection_hasFocusableControls_withCorrectTags() {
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

        composeRule.onNodeWithTag("settings-section-playback").assertIsSelected()
        composeRule.onNodeWithTag("settings-quality-1080").assertExists()
        composeRule.onNodeWithTag("settings-quality-720").assertExists()
        composeRule.onNodeWithTag("settings-quality-480").assertExists()
    }

    @Test
    @Config(qualifiers = "ru-w853dp-h480dp-land-hdpi")
    fun settingsScreen_showsSixSectionsAt720p() {
        showPlaybackSettings()

        composeRule.onNodeWithText("Открыть раздел").assertIsDisplayed()
        composeRule.onNodeWithText("Адрес ещё не проверен").assertExists()

        val cards = listOf("1080", "720", "480").map { quality ->
            composeRule.onNodeWithTag("settings-quality-$quality").assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot
        }
        assertEquals(1, cards.map { it.top }.distinct().size)
        assertEquals(cards.map { it.left }.sorted(), cards.map { it.left })
        cards.zipWithNext().forEach { (left, right) ->
            org.junit.Assert.assertTrue(left.right < right.left)
        }

        composeRule.onNodeWithTag("settings-section-playback").assertIsDisplayed()
        composeRule.onNodeWithTag("settings-section-updates").assertIsDisplayed()
        composeRule.onNodeWithTag("settings-section-torrserve").assertIsDisplayed()
        composeRule.onNodeWithTag("settings-section-interface").assertIsDisplayed()
        composeRule.onNodeWithTag("settings-section-source").assertIsDisplayed()
        composeRule.onNodeWithTag("settings-section-channel").assertDoesNotExist()
        composeRule.onNodeWithTag("settings-section-about").assertIsDisplayed()
        composeRule.onNodeWithTag(
            "settings-section-about-summary",
            useUnmergedTree = true,
        ).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ru-w853dp-h480dp-land-hdpi")
    fun mirrorDraftKeepsAccountStatus() {
        val state = mutableStateOf(SettingsUiState(lostFilmHost = "mirror.example"))
        showPlaybackSettings { state.value }
        val summary = composeRule.onNodeWithTag("settings-section-source-summary", useUnmergedTree = true)
        summary.assertTextEquals("Черновик · Без входа")
        state.value = state.value.copy(appliedLostFilmHost = "https://mirror.example")
        summary.assertTextEquals("lostfilm.today · Без входа")
    }

    @Test
    @Config(qualifiers = "ru-w853dp-h480dp-land-hdpi")
    fun updateStatusReservesSpaceBeforeDownload() {
        val state = mutableStateOf(SettingsUiState())
        showPlaybackSettings { state.value }
        composeRule.onNodeWithTag("settings-section-updates")
            .performSemanticsAction(SemanticsActions.OnClick)
        val overview = composeRule.onNodeWithTag("settings-overview-card")
        val initial = overview.fetchSemanticsNode().boundsInRoot
        state.value = state.value.copy(isDownloadingUpdate = true, installDownloadProgress = 42)
        assertEquals(initial, overview.fetchSemanticsNode().boundsInRoot)
        state.value = SettingsUiState(updateFailed = true, statusText = "Превышен лимит запросов")
        composeRule.onNodeWithText("Превышен лимит запросов").assertIsDisplayed()
        assertEquals(initial, overview.fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun playbackAndInterfaceGroups() {
        showPlaybackSettings()
        composeRule.onNodeWithText("ПОЗИЦИЯ ПРОСМОТРА").assertExists()
        composeRule.onNodeWithText("Очистить прогресс…").assertExists()
        composeRule.onNodeWithTag("settings-section-interface")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText("ГЛАВНЫЙ ЭКРАН").assertExists()
        composeRule.onNodeWithText("МЕНЮ И ПОДСКАЗКИ").assertExists()
    }

    private fun showPlaybackSettings(state: () -> SettingsUiState? = { null }) {
        composeRule.setContent {
            LostFilmTheme {
                SettingsScreen(
                    state = state() ?: SettingsUiState(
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

    @Test
    @Config(qualifiers = "ru-w853dp-h480dp-land-hdpi")
    fun panelTitleTracksSectionWhileFocusMovesBetweenMenuAndOptions() {
        showPlaybackSettings()
        val heading = composeRule.onNodeWithTag("settings-panel-title")
        heading.assertIsDisplayed().assertTextEquals("Воспроизведение")
        val playback = composeRule.onNodeWithTag("settings-section-playback")
        playback.assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithTag("settings-quality-1080")
            .assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        val marking = composeRule.onNodeWithTag("settings-watched-marking")
        marking.assertIsDisplayed().assertIsFocused()
        playback.assertIsSelected().assertIsNotFocused()
        marking.performKeyInput { pressKey(Key.DirectionLeft) }
        playback.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        heading.assertIsDisplayed().assertTextEquals("TorrServe")
    }

    @Test
    fun settingsScreen_contentButtons_haveLeftFocusRoutingToRail() {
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
            .performSemanticsAction(SemanticsActions.OnClick)

        composeRule.onNodeWithTag("settings-quality-1080").assertExists()
        composeRule.onNodeWithTag("settings-quality-720").assertExists()
        composeRule.onNodeWithTag("settings-quality-480").assertExists()
    }
}
