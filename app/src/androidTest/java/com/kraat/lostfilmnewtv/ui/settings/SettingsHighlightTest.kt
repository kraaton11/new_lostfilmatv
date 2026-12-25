package com.kraat.lostfilmnewtv.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class SettingsHighlightTest(private val theme: AppTheme) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun themes(): List<AppTheme> = AppTheme.entries
    }

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun highlightFollowsFocusEvenWhenSelectedModeDoesNotChange() {
        rule.setContent {
            LostFilmTheme(theme) {
                SettingsScreen(
                    state = SettingsUiState(
                        currentSection = SettingsSection.UPDATES,
                        appTheme = theme,
                    ),
                    actions = SettingsActions(
                        onQualitySelected = {},
                        onChannelModeSelected = {},
                        onUpdateModeSelected = {},
                        onCheckForUpdatesClick = {},
                        onInstallUpdateClick = {},
                    ),
                )
            }
        }
        val quiet = "settings-update-mode-quiet"
        val manual = "settings-update-mode-manual"
        rule.onNodeWithTag(SettingsSection.UPDATES.tag).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionRight) }
        assertHighlight(quiet, manual)
        rule.onNodeWithTag(quiet).performKeyInput { pressKey(Key.DirectionDown) }
        assertHighlight(manual, quiet)
    }

    private fun assertHighlight(active: String, idle: String) {
        rule.onNodeWithTag(active).assertIsDisplayed().assertIsFocused()
        rule.mainClock.advanceTimeBy(700)
        rule.waitForIdle()
        val focused = medianLuminance(active)
        val other = medianLuminance(idle)
        val contrast = (maxOf(focused, other) + 0.05f) / (minOf(focused, other) + 0.05f)
        val correctDirection = if (theme == AppTheme.PORCELAIN) focused < other else focused > other
        assertTrue("$theme $active contrast = $contrast", correctDirection && contrast > 3f)
    }

    // Медиана отсеивает текст, значки и скруглённые углы кнопки.
    private fun medianLuminance(tag: String): Float {
        val pixels = rule.onNodeWithTag(tag).assertIsDisplayed().captureToImage().toPixelMap()
        val samples = buildList {
            for (y in 0 until pixels.height step 6) {
                for (x in 0 until pixels.width step 6) add(pixels[x, y].luminance())
            }
        }.sorted()
        return samples[samples.size / 2]
    }
}
