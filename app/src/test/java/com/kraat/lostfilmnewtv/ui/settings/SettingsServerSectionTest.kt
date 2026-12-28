package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode
import com.kraat.lostfilmnewtv.ui.settings.SettingsUiState
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import com.kraat.lostfilmnewtv.updates.UpdateCheckMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru")
class SettingsServerSectionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun setServerSection(
        host: String = "https://www.lostfilm.today",
        status: String? = null,
        activeHost: String = "https://www.lostfilm.today",
        onChanged: (String) -> Unit = {},
        onSave: () -> Unit = {},
        onReset: () -> Unit = {},
        onCheck: () -> Unit = {},
        onSelect: (String) -> Unit = {},
        onToggleAutomatic: () -> Unit = {},
    ) {
        composeRule.setContent {
            LostFilmTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        currentSection = SettingsSection.SOURCE,
                        playbackQuality = PlaybackQualityPreference.Q720,
                        updateMode = UpdateCheckMode.MANUAL,
                        channelMode = AndroidTvChannelMode.UNWATCHED,
                        installedVersionText = "0.1.0",
                        latestVersionText = null,
                        statusText = null,
                        isCheckingForUpdates = false,
                        installUrl = null,
                        lostFilmHost = host,
                        appliedLostFilmHost = activeHost,
                        lostFilmHostStatusText = status,
                    ),
                    activeLostFilmHost = activeHost,
                    actions = SettingsActions(
                        onQualitySelected = {},
                        onUpdateModeSelected = {},
                        onChannelModeSelected = {},
                        onCheckForUpdatesClick = {},
                        onInstallUpdateClick = {},
                        onLostFilmHostChanged = onChanged,
                        onSaveLostFilmHostClick = onSave,
                        onResetLostFilmHostClick = onReset,
                        onCheckLostFilmHostClick = onCheck,
                        onSelectLostFilmMirror = onSelect,
                        onToggleLostFilmAutomaticMirror = onToggleAutomatic,
                    ),
                )
            }
        }
        composeRule.onNodeWithTag("settings-custom-mirror").performScrollTo().performClick()
    }

    @Test
    fun serverSection_isSelectableAndShowsHostField() {
        setServerSection()

        composeRule.onNodeWithTag("settings-section-source").assertIsSelected()
        composeRule.onNodeWithTag("settings-lostfilm-host", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("settings-lostfilm-host-save").assertExists()
        composeRule.onNodeWithTag("settings-lostfilm-host-reset").assertExists()
    }

    @Test
    fun mirrorPickerShowsAllHostsAndReturnsFocus() {
        val selected = mutableListOf<String>()
        setServerSection(onSelect = { selected += it })
        val picker = composeRule.onNodeWithTag("settings-mirror-picker")
        picker.performScrollTo().requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        val hosts = listOf("today", "download", "tv", "one", "uno")
        hosts.forEachIndexed { index, suffix ->
            composeRule.onNodeWithTag("settings-lostfilm-mirror-www.lostfilm.$suffix")
                .assertIsFocused().performKeyInput {
                    pressKey(
                        if (index ==
                            hosts.lastIndex
                        ) {
                            Key.DirectionCenter
                        } else {
                            Key.DirectionDown
                        },
                    )
                }
        }
        picker.assertIsFocused()
        assertEquals(listOf("https://www.lostfilm.uno"), selected)
    }

    @Test
    fun serverSection_routesCheckMirrorSelectionAndAutomaticToggle() {
        val actions = mutableListOf<String>()
        setServerSection(
            onCheck = { actions += "check" },
            onSelect = { actions += it },
            onToggleAutomatic = { actions += "toggle" },
        )

        composeRule.onNodeWithTag("settings-lostfilm-host-check").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings-mirror-picker").performScrollTo().performClick()
        composeRule.onNodeWithTag(
            "settings-lostfilm-mirror-www.lostfilm.download",
        ).performScrollTo().performClick()
        composeRule.onNodeWithTag(
            "settings-lostfilm-automatic-mirror",
        ).performScrollTo().performClick()

        assertEquals(listOf("check", "https://www.lostfilm.download", "toggle"), actions)
    }

    @Test
    fun sourceSummary_showsActiveHostAndAccount() {
        setServerSection(host = "https://www.lostfilm.today")

        composeRule.onNodeWithTag("settings-section-source-summary", useUnmergedTree = true)
            .assertTextEquals("lostfilm.today · Без входа")
    }

    @Test
    fun sourceSummary_reflectsActiveHostAfterSave() {
        setServerSection(
            host = "https://www.lostfilm.download",
            status = "Адрес сохранен",
            activeHost = "https://www.lostfilm.download",
        )

        composeRule.onNodeWithTag("settings-section-source-summary", useUnmergedTree = true)
            .assertTextEquals("lostfilm.download · Без входа")
    }

    @Test
    fun draftHost_showsUnsavedStatus_andLabelsWhichAddressWasChecked() {
        setServerSection(host = "mirror.example.com", status = "Сервер доступен")

        composeRule.onNodeWithText("Адрес изменён. Сохраните, чтобы применить.").assertExists()
        composeRule.onNodeWithText("mirror.example.com · Сервер доступен").assertExists()
        composeRule.onNodeWithTag("settings-section-source-summary", useUnmergedTree = true)
            .assertTextEquals("Черновик · Без входа")
    }

    @Test
    fun normalizedHostEquivalentToAppliedHost_hasNoUnsavedStatus() {
        setServerSection(host = "  www.lostfilm.today/  ")

        composeRule.onNodeWithText(
            "Адрес изменён. Сохраните, чтобы применить.",
        ).assertDoesNotExist()
    }

    @Test
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    fun hostField_receivesText_throughCallback() {
        val typed = mutableListOf<String>()
        setServerSection(onChanged = { typed += it })

        composeRule.onNodeWithTag("settings-lostfilm-host", useUnmergedTree = true)
            .requestFocus()
            .performKeyInput { pressKey(Key.DirectionCenter) }
            .performTextInput("https://mirror.example.com")

        assertTrue(typed.isNotEmpty())
        assertTrue(
            "callback should receive typed text, got: ${typed.last()}",
            typed.last().contains("https://mirror.example.com"),
        )
    }
}
