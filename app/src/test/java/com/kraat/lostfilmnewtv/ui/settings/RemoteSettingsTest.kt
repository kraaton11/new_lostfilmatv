package com.kraat.lostfilmnewtv.ui.settings

import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.playback.FirstLaunchServers
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

abstract class RemoteSettingsTestBase {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    protected val state = mutableStateOf(SettingsUiState())
    protected val check = "settings-action-check-updates"
    protected val install = "settings-install-update"
    protected val manual = "settings-update-mode-manual"
    protected val speed = "settings-matrix-speed"
    protected val server = "settings-torrserve-check"
    protected val clear = "settings-clear-position"

    protected fun focused(tag: String) =
        rule.onNodeWithTag(tag).assertIsDisplayed().assertIsFocused()

    protected fun press(key: Key) {
        rule.onNode(isFocused()).assertIsDisplayed().performKeyInput { pressKey(key) }
    }

    protected fun enter(section: SettingsSection, servers: List<String> = emptyList()) {
        state.value = SettingsUiState(
            currentSection = section,
            isTorrServeConnected = true,
            showMatrixCredentials = true,
            installUrl = "https://example.test/app",
        )
        rule.setContent {
            LostFilmTheme {
                SettingsScreen(
                    state.value,
                    SettingsActions(
                        onQualitySelected = {},
                        onHomeFavoritesRailVisibilitySelected = {
                            state.value = state.value.copy(isHomeFavoritesRailEnabled = it)
                        },
                        onHomeMoviesVisibilitySelected = {
                            state.value = state.value.copy(isHomeMoviesEnabled = it)
                        },
                        onHomeSeriesVisibilitySelected = {
                            state.value = state.value.copy(isHomeSeriesEnabled = it)
                        },
                        onHomeScheduleVisibilitySelected = {
                            state.value = state.value.copy(isHomeScheduleEnabled = it)
                        },
                        onHomeHistoryVisibilitySelected = {
                            state.value = state.value.copy(isHomeHistoryEnabled = it)
                        },
                        onHomeFiltersVisibilitySelected = {
                            state.value = state.value.copy(isHomeFiltersEnabled = it)
                        },
                        findTorrServe = { servers },
                        onSelectTorrServe = {
                            state.value = state.value.copy(torrServeBaseUrl = it)
                        },
                        onSaveTorrServeClick = {
                            state.value = state.value.copy(
                                torrServeStatusText = "Некорректный адрес",
                                isTorrServeConnected = false,
                            )
                        },
                        onChannelModeSelected = {
                            state.value = state.value.copy(channelMode = it)
                        },
                        onUpdateModeSelected = {},
                        onCheckForUpdatesClick = {
                            state.value = state.value.copy(isCheckingForUpdates = true)
                        },
                        onInstallUpdateClick = {
                            state.value = state.value.copy(isDownloadingUpdate = true)
                        },
                    ),
                )
            }
        }
        focused(section.tag)
        press(Key.DirectionRight)
    }

    protected fun downTo(tag: String) {
        repeat(12) {
            val matches = rule.onAllNodes(hasTestTag(tag) and isFocused())
            if (matches.fetchSemanticsNodes().isNotEmpty()) {
                focused(tag)
                return
            }
            press(Key.DirectionDown)
        }
        focused(tag)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
class RemoteSettingsTest : RemoteSettingsTestBase() {
    @Test
    fun authReturnRestoresAccountAction() {
        val restoration = StateRestorationTester(rule)
        val signedIn = mutableStateOf(false)
        restoration.setContent {
            LostFilmTheme {
                SettingsScreen(
                    SettingsUiState(currentSection = SettingsSection.SOURCE),
                    SettingsActions(
                        onAuthClick = { signedIn.value = true },
                        onQualitySelected = {},
                        onChannelModeSelected = {},
                        onUpdateModeSelected = {},
                        onCheckForUpdatesClick = {},
                        onInstallUpdateClick = {},
                    ),
                    isAuthenticated = signedIn.value,
                )
            }
        }
        press(Key.DirectionRight)
        focused("settings-account-auth-action")
        press(Key.DirectionCenter)
        rule.runOnIdle { check(signedIn.value) }
        restoration.emulateSavedInstanceStateRestore()
        focused("settings-account-auth-action")
    }

    @Test
    fun collapsingCredentialsKeepsConfigureVisibleWithDrafts() {
        enter(SettingsSection.TORRSERVE)
        rule.runOnIdle {
            state.value = state.value.copy(
                torrServeBaseUrl = "http://example.test",
                hasUnsavedTorrServeChanges = true,
                lostFilmHost = "mirror.test",
            )
        }
        downTo("settings-torrserve-configure")
        press(Key.DirectionCenter)
        focused("settings-torrserve-login")
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        focused("settings-torrserve-configure")
        rule.onNodeWithTag("settings-torrserve-login").assertDoesNotExist()
        press(Key.DirectionLeft)
        press(Key.DirectionDown)
        focused(SettingsSection.SOURCE.tag)
        press(Key.DirectionUp)
        press(Key.DirectionRight)
        focused("settings-torrserve-configure")
        rule.onNodeWithText("http://example.test").assertIsDisplayed()
    }

    @Test
    fun interfaceScrollReturnsBeforeEnteringContent() {
        enter(SettingsSection.INTERFACE)
        val title = rule.onNodeWithTag("settings-panel-title")
        val initialTop = title.getUnclippedBoundsInRoot().top
        downTo("settings-channel-picker")
        press(Key.DirectionLeft)
        val savedTop = title.getUnclippedBoundsInRoot().top
        check(savedTop < initialTop)
        press(Key.DirectionDown)
        focused(SettingsSection.UPDATES.tag)
        assertEquals(initialTop, title.getUnclippedBoundsInRoot().top)
        press(Key.DirectionDown)
        focused(SettingsSection.ABOUT.tag)
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        focused(SettingsSection.INTERFACE.tag)
        rule.onNodeWithTag("settings-channel-picker").assertIsDisplayed()
        assertEquals(savedTop, title.getUnclippedBoundsInRoot().top)
        press(Key.DirectionRight)
        focused("settings-channel-picker")
        assertEquals(savedTop, title.getUnclippedBoundsInRoot().top)
    }

    @Test
    fun serverResetRemainsReachableAfterSectionHeightChanges() {
        enter(SettingsSection.TORRSERVE)
        downTo("settings-torrserve-reset")
        press(Key.DirectionLeft)
        press(Key.DirectionUp)
        focused(SettingsSection.PLAYBACK.tag)
        rule.runOnIdle {
            state.value = state.value.copy(
                showMatrixCredentials = false,
                isTorrServeConnected = false,
            )
        }
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        focused("settings-torrserve-reset")
    }

    @Test
    fun disabledFavoritesViewUsesAvailableRowOnReturn() {
        enter(SettingsSection.INTERFACE)
        downTo("settings-home-favorites-view")
        press(Key.DirectionLeft)
        press(Key.DirectionUp)
        focused(SettingsSection.SOURCE.tag)
        rule.runOnIdle { state.value = state.value.copy(isHomeFavoritesRailEnabled = false) }
        focused(SettingsSection.SOURCE.tag)
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        focused("settings-home-tabs")
    }

    @Test
    fun disabledInstallDoesNotStealRailFocus() {
        enter(SettingsSection.UPDATES)
        downTo(install)
        press(Key.DirectionLeft)
        rule.runOnIdle { state.value = state.value.copy(isDownloadingUpdate = true) }
        focused(SettingsSection.UPDATES.tag)
        press(Key.DirectionRight)
        focused(check)
        press(Key.DirectionLeft)
        focused(SettingsSection.UPDATES.tag)
    }

    @Test
    fun saveErrorRemainsVisible() {
        enter(SettingsSection.TORRSERVE)
        downTo("settings-torrserve-configure")
        press(Key.DirectionCenter)
        downTo("settings-torrserve-save")
        press(Key.DirectionCenter)
        rule.onNode(hasTestTag("settings-torrserve-save") and hasText("Некорректный адрес"))
            .assertIsFocused().assertIsDisplayed()
    }

    @Test
    fun removedLoginReturnsToAddress() {
        enter(SettingsSection.TORRSERVE)
        downTo("settings-torrserve-configure")
        focused("settings-torrserve-configure")
        press(Key.DirectionCenter)
        focused("settings-torrserve-login")
        rule.runOnIdle { state.value = state.value.copy(showMatrixCredentials = false) }
        focused("settings-torrserve-base-url")
    }

    @Test
    fun checkingWithoutInstallRestoresManualMode() {
        enter(SettingsSection.UPDATES)
        rule.runOnIdle { state.value = state.value.copy(installUrl = null) }
        downTo(check)
        press(Key.DirectionCenter)
        focused(manual)
        press(Key.DirectionDown)
        focused(manual)
    }

    @Test
    fun checkingSkipsDisabledButton() {
        enter(SettingsSection.UPDATES)
        downTo(check)
        press(Key.DirectionCenter)
        focused(install)
        press(Key.DirectionUp)
        focused(manual)
        press(Key.DirectionDown)
        focused(install)
        rule.runOnIdle { state.value = state.value.copy(isCheckingForUpdates = false) }
        focused(install)
        press(Key.DirectionUp)
        focused(check)
    }

    @Test
    fun downloadingReturnsToCheck() {
        enter(SettingsSection.UPDATES)
        downTo(install)
        press(Key.DirectionCenter)
        focused(check)
        press(Key.DirectionDown)
        focused(check)
    }

    @Test
    fun removedInstallReturnsToCheck() {
        enter(SettingsSection.UPDATES)
        downTo(install)
        rule.runOnIdle { state.value = state.value.copy(installUrl = null) }
        focused(check)
    }

    @Test
    fun firstLaunchListsAllServersAndSelectsWithoutExtraConfirmation() {
        val servers = listOf("http://10.0.0.2:8090", "http://10.0.0.3:9090", "http://10.0.0.4:8090")
        val selected = mutableListOf<String>()
        rule.setContent {
            LostFilmTheme {
                InitialTorrServeSearch({ FirstLaunchServers(servers) }) { selected.add(it) }
            }
        }
        servers.forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        rule.onNodeWithText(servers.first()).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        rule.onNodeWithText(servers[1]).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        rule.onNodeWithText(servers.first()).assertDoesNotExist()
        rule.runOnIdle { assertEquals(listOf(servers[1]), selected) }
    }

    @Test
    fun matrixChoiceLeavesAddressUnsetForPlayback() {
        val servers = listOf("http://10.0.0.2:8090", "http://10.0.0.3:9090")
        rule.setContent {
            LostFilmTheme {
                InitialTorrServeSearch({ FirstLaunchServers(servers, offerMatrix = true) }) {
                    error("Must not save an mDNS result")
                }
            }
        }
        rule.onNodeWithText(servers.first()).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        rule.onNodeWithText(servers.last()).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        rule.onNodeWithText(rule.activity.getString(R.string.torr_search_matrix)).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        rule.onNodeWithText(servers.first()).assertDoesNotExist()
    }

    @Test
    fun firstLaunchCanDismissWithoutSaving() {
        val servers = listOf("http://10.0.0.2:8090", "http://10.0.0.3:9090")
        rule.setContent {
            LostFilmTheme {
                InitialTorrServeSearch({
                    FirstLaunchServers(servers)
                }) { error("Unexpected selection") }
            }
        }
        rule.onNodeWithText(servers.first()).assertIsFocused()
        rule.runOnIdle {
            val dialog = ShadowDialog.getLatestDialog() as ComponentDialog
            dialog.onBackPressedDispatcher.onBackPressed()
        }
        rule.onNodeWithText(servers.first()).assertDoesNotExist()
    }

    @Test
    fun serverDiscoverySelectsAnAddressAndMovesFocusToSave() {
        val second = "http://192.168.0.4:9090"
        enter(SettingsSection.TORRSERVE, listOf("http://10.0.0.2:8090", second))
        openDiscovery()
        rule.onNodeWithText("http://10.0.0.2:8090").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        rule.onNodeWithText(second).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        focused("settings-torrserve-save")
        rule.runOnIdle { assertEquals(second, state.value.torrServeBaseUrl) }
    }

    @Test
    fun emptyDiscoveryReturnsFocusToSearchButton() {
        enter(SettingsSection.TORRSERVE)
        openDiscovery()
        rule.onNodeWithText(rule.activity.getString(R.string.torr_search_empty)).assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.action_cancel))
            .assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        focused("settings-torrserve-search")
    }

    private fun openDiscovery() {
        press(Key.DirectionRight)
        focused(server)
        press(Key.DirectionRight)
        focused("settings-torrserve-search")
        press(Key.DirectionCenter)
    }

    @Test
    fun missingSpeedReturnsToHistory() {
        enter(SettingsSection.TORRSERVE)
        downTo(speed)
        rule.runOnIdle { state.value = state.value.copy(isTorrServeConnected = false) }
        focused("settings-save-torrents")
    }

    @Test
    fun missingSpeedWhileInMenu() {
        enter(SettingsSection.TORRSERVE)
        downTo(speed)
        press(Key.DirectionLeft)
        rule.runOnIdle { state.value = state.value.copy(isTorrServeConnected = false) }
        focused(SettingsSection.TORRSERVE.tag)
        press(Key.DirectionCenter)
        focused("settings-save-torrents")
    }

    @Test
    fun clearProgressStartsOnCancel() {
        enter(SettingsSection.PLAYBACK)
        downTo(clear)
        press(Key.DirectionCenter)
        rule.onNodeWithText(rule.activity.getString(R.string.action_cancel))
            .assertIsDisplayed().assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        focused(clear)
    }

    @Test
    fun helpReturnsToOpener() {
        enter(SettingsSection.ABOUT)
        focused("settings-remote-help")
        press(Key.DirectionCenter)
        focused("remote-help-close").performKeyInput { pressKey(Key.DirectionCenter) }
        focused("settings-remote-help")
    }

    @Test
    fun resetFailureFocusesClose() {
        enter(SettingsSection.ABOUT)
        downTo("settings-clear-app-data")
        press(Key.DirectionCenter)
        focused("clear-app-data-cancel").performKeyInput { pressKey(Key.DirectionDown) }
        focused("clear-app-data-confirm").performKeyInput { pressKey(Key.DirectionCenter) }
        focused("clear-app-data-cancel").performKeyInput { pressKey(Key.DirectionCenter) }
        focused("settings-clear-app-data")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
class RemoteSettingsNavigationTest : RemoteSettingsTestBase() {
    @Test
    @Config(qualifiers = "ru-w853dp-h480dp-land-hdpi")
    fun themeAndTabsShareActivityAndRestoreTheirOwnRow() {
        enter(SettingsSection.INTERFACE)
        press(Key.DirectionCenter)
        rule.onAllNodes(isDialog()).assertCountEquals(0)
        val selected = "settings-theme-classic"
        focused(selected).assertIsSelected()
        val last = rule.onNodeWithTag("settings-theme-porcelain").fetchSemanticsNode()
        assertEquals(last.size.height.toFloat(), last.boundsInRoot.height, 1f)
        press(Key.DirectionLeft)
        focused(selected)
        press(Key.DirectionRight)
        focused(selected)
        press(Key.DirectionDown)
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        focused("settings-theme-picker")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        focused("settings-home-favorites-toggle")
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        focused("settings-home-tabs")
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        focused(selected).assertIsSelected()
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        downTo("settings-channel-picker")
        press(Key.DirectionCenter)
        focused("settings-tv-channel-all-new").assertIsSelected()
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        focused("settings-channel-picker")
    }

    @Test
    fun themesAreReachable() {
        enter(SettingsSection.INTERFACE)
        focused("settings-theme-picker")
        press(Key.DirectionCenter)
        for (theme in AppTheme.entries) {
            focused("settings-theme-${theme.storageValue}")
                .performKeyInput { pressKey(Key.DirectionDown) }
        }
        focused("settings-theme-${AppTheme.entries.last().storageValue}")
            .performKeyInput { pressKey(Key.DirectionCenter) }
        focused("settings-theme-picker")
    }

    @Test
    @Config(qualifiers = "ru-w853dp-h480dp-land-hdpi")
    fun tabsStayInActivityAndKeepFocusInsidePanel() {
        enter(SettingsSection.INTERFACE)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        rule.onAllNodes(isDialog()).assertCountEquals(0)
        rule.onNodeWithTag("settings-home-tabs").assertDoesNotExist()
        val first = "settings-home-favorites-toggle"
        for (key in listOf(Key.DirectionLeft, Key.DirectionUp, Key.DirectionRight)) {
            press(key)
            focused(first)
        }
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        focused("settings-home-tabs")
        press(Key.DirectionLeft)
        focused(SettingsSection.INTERFACE.tag)
    }

    @Test
    fun tabsToggleIndependentlyAndRestoreFocus() {
        enter(SettingsSection.INTERFACE)
        press(Key.DirectionDown)
        focused("settings-home-tabs").performKeyInput { pressKey(Key.DirectionCenter) }
        val tabs = listOf("favorites", "movies", "series", "schedule", "history", "filters")
        tabs.forEachIndexed { index, tab ->
            val tag = "settings-home-$tab-toggle"
            focused(tag).assertIsSelected().performKeyInput { pressKey(Key.DirectionCenter) }
            focused(tag).assertIsNotSelected()
            rule.onNodeWithText("${5 - index} из 6", useUnmergedTree = true).assertExists()
            if (index < tabs.lastIndex) {
                focused(tag).performKeyInput { pressKey(Key.DirectionDown) }
            }
        }
        press(Key.DirectionDown)
        focused("settings-home-filters-toggle")
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        focused("settings-home-tabs")
        rule.onNodeWithTag("settings-tabs-dialog").assertDoesNotExist()
        rule.onNodeWithText("0 из 6").assertExists()
    }

    @Test
    fun channelDialogRestoresFocusAndSkipsDisabledView() {
        enter(SettingsSection.INTERFACE)
        press(Key.DirectionDown)
        focused("settings-home-tabs")
        rule.runOnIdle { state.value = state.value.copy(isHomeFavoritesRailEnabled = false) }
        press(Key.DirectionDown)
        focused("settings-home-menu-labels-toggle")
        press(Key.DirectionUp)
        focused("settings-home-tabs")
        downTo("settings-channel-picker")
        val picker = focused("settings-channel-picker")
        val position = picker.getUnclippedBoundsInRoot()
        press(Key.DirectionCenter)
        rule.onAllNodes(isDialog()).assertCountEquals(0)
        focused("settings-tv-channel-all-new").assertIsSelected()
        press(Key.DirectionUp)
        press(Key.DirectionLeft)
        press(Key.DirectionRight)
        focused("settings-tv-channel-all-new").performKeyInput { pressKey(Key.DirectionDown) }
        focused("settings-tv-channel-unwatched").performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(
            position,
            picker.assertIsDisplayed().assertIsFocused().getUnclippedBoundsInRoot(),
        )
        press(Key.DirectionCenter)
        focused("settings-tv-channel-unwatched").assertIsSelected()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        focused("settings-tv-channel-disabled").assertIsNotSelected()
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(
            position,
            picker.assertIsDisplayed().assertIsFocused().getUnclippedBoundsInRoot(),
        )
        assertEquals(AndroidTvChannelMode.UNWATCHED, state.value.channelMode)
        press(Key.DirectionLeft)
        focused(SettingsSection.INTERFACE.tag)
        press(Key.DirectionRight)
        focused("settings-channel-picker")
    }

    @Test
    fun resetCancellationKeepsFocusOnReset() {
        enter(SettingsSection.TORRSERVE)
        downTo("settings-torrserve-reset")
        press(Key.DirectionCenter)
        rule.onNodeWithText(rule.activity.getString(R.string.action_cancel))
            .assertIsDisplayed().assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        focused("settings-torrserve-reset")
    }

    @Test
    fun switchingSectionsRestoresExpandedLogin() {
        enter(SettingsSection.TORRSERVE)
        downTo("settings-torrserve-configure")
        press(Key.DirectionCenter)
        focused("settings-torrserve-login")
        press(Key.DirectionLeft)
        focused(SettingsSection.TORRSERVE.tag)
        press(Key.DirectionDown)
        focused(SettingsSection.SOURCE.tag)
        press(Key.DirectionCenter)
        focused("settings-account-auth-action")
        press(Key.DirectionLeft)
        press(Key.DirectionUp)
        focused(SettingsSection.TORRSERVE.tag)
        press(Key.DirectionRight)
        focused("settings-torrserve-login")
    }

    @Test
    fun serverActionsRememberColumn() {
        enter(SettingsSection.TORRSERVE)
        for (target in listOf(server, "settings-torrserve-search")) {
            press(Key.DirectionRight)
            focused(target)
            press(Key.DirectionDown)
            press(Key.DirectionUp)
            focused(target)
        }
    }

    @Test
    fun horizontalHintsIncludeServerActions() {
        enter(SettingsSection.TORRSERVE)
        rule.onNodeWithText("← →").assertIsDisplayed()
    }

    @Test
    fun serverCancelFromEitherSide() {
        enter(SettingsSection.TORRSERVE)
        downTo("settings-torrserve-save")
        press(Key.DirectionRight)
        for (direction in listOf(Key.DirectionDown, Key.DirectionUp)) {
            press(direction)
            press(if (direction == Key.DirectionDown) Key.DirectionUp else Key.DirectionDown)
            focused("settings-server-cancel")
        }
    }

    @Test
    fun mirrorCancelFromEitherSide() {
        enter(SettingsSection.SOURCE)
        downTo("settings-custom-mirror")
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        press(Key.DirectionUp)
        focused("settings-mirror-cancel")
        press(Key.DirectionUp)
        press(Key.DirectionDown)
        focused("settings-mirror-cancel")
    }

    @Test
    fun serverTopReturnsToRail() {
        enter(SettingsSection.TORRSERVE)
        press(Key.DirectionRight)
        press(Key.DirectionUp)
        focused(SettingsSection.TORRSERVE.tag)
    }

    @Test
    fun accountTopReturnsToRail() {
        enter(SettingsSection.SOURCE)
        press(Key.DirectionUp)
        focused(SettingsSection.SOURCE.tag)
    }

    @Test
    fun latePhoneResultKeepsRailFocus() {
        enter(SettingsSection.TORRSERVE)
        press(Key.DirectionLeft)
        rule.runOnIdle {
            state.value = state.value.copy(phoneAddressInput = PhoneAddressInput.Received)
        }
        focused(SettingsSection.TORRSERVE.tag)
    }

    @Test
    fun disabledSyncAndNewSpeedKeepNearestFocus() {
        enter(SettingsSection.PLAYBACK)
        downTo("settings-sync-position")
        rule.runOnIdle { state.value = state.value.copy(rememberPosition = false) }
        focused("settings-remember-position")
        press(Key.DirectionLeft)
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        rule.runOnIdle { state.value = state.value.copy(isTorrServeConnected = false) }
        downTo("settings-torrserve-reset")
        rule.runOnIdle { state.value = state.value.copy(isTorrServeConnected = true) }
        focused("settings-torrserve-reset")
        press(Key.DirectionUp)
        focused(speed)
    }

    @Test
    fun collapsedMirrorStopsAtCustomButton() {
        enter(SettingsSection.SOURCE)
        downTo("settings-custom-mirror")
        press(Key.DirectionDown)
        focused("settings-custom-mirror")
    }

    @Test
    fun phoneDialogMovesToSaveOnlyOnReceipt() {
        enter(SettingsSection.TORRSERVE)
        rule.runOnIdle {
            state.value = state.value.copy(phoneAddressInput = PhoneAddressInput.Starting)
        }
        focused("settings-phone-address-close")
        rule.runOnIdle {
            state.value = state.value.copy(phoneAddressInput = PhoneAddressInput.Received)
        }
        focused("settings-torrserve-save")
    }

    @Test
    fun lateMirrorResultKeepsRailFocus() {
        enter(SettingsSection.SOURCE)
        press(Key.DirectionLeft)
        rule.runOnIdle {
            state.value = state.value.copy(
                phoneAddressSection = SettingsSection.SOURCE,
                phoneAddressInput = PhoneAddressInput.Received,
            )
        }
        focused(SettingsSection.SOURCE.tag)
    }
}
