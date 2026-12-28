package com.kraat.lostfilmnewtv.ui.components

import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.kraat.lostfilmnewtv.hideTvSystemBars
import com.kraat.lostfilmnewtv.ui.details.DetailsOverflowActionsPanel
import com.kraat.lostfilmnewtv.ui.details.DetailsStageActionType
import com.kraat.lostfilmnewtv.ui.details.DetailsStageActionUiModel
import com.kraat.lostfilmnewtv.ui.details.DetailsUiText
import com.kraat.lostfilmnewtv.ui.details.PlaybackLoadingDialog
import com.kraat.lostfilmnewtv.ui.settings.ClearAppDataDialog
import com.kraat.lostfilmnewtv.ui.settings.ClearProgressDialog
import com.kraat.lostfilmnewtv.ui.settings.DiagnosticsExport
import com.kraat.lostfilmnewtv.ui.settings.PhoneAddressDialog
import com.kraat.lostfilmnewtv.ui.settings.PhoneAddressInput
import com.kraat.lostfilmnewtv.ui.settings.RemoteHelpDialog
import com.kraat.lostfilmnewtv.ui.settings.SettingsActions
import com.kraat.lostfilmnewtv.ui.settings.SettingsScreen
import com.kraat.lostfilmnewtv.ui.settings.SettingsSection
import com.kraat.lostfilmnewtv.ui.settings.SettingsUiState
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru-w853dp-h480dp-land-hdpi")
class TvDialogTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun themePickerKeepsActivityFullscreenAndClosesOnBack() {
        compose.runOnUiThread { compose.activity.window.hideTvSystemBars() }
        compose.setContent {
            LostFilmTheme {
                SettingsScreen(
                    state = SettingsUiState(currentSection = SettingsSection.INTERFACE),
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
        compose.onNodeWithTag("settings-theme-picker").performClick()
        val picker = compose.onNodeWithTag("settings-theme-dialog")
        picker.assertIsDisplayed()
        compose.onAllNodes(isDialog()).assertCountEquals(0)
        compose.runOnIdle {
            assertBarsHidden(compose.activity.window.decorView)
            compose.activity.onBackPressedDispatcher.onBackPressed()
        }
        picker.assertDoesNotExist()
        compose.runOnIdle { assertBarsHidden(compose.activity.window.decorView) }
    }

    @Test
    fun progressClearCanBeDismissedWithoutConfirmation() {
        show { ClearProgressDialog(onDismiss = it, onConfirm = { error("Unexpected clear") }) }
        compose.onNodeWithText("Отмена").assertIsDisplayed()
        checkWindowAndDismiss()
    }

    @Test
    fun helpHidesBarsAndClosesOnBack() {
        show { RemoteHelpDialog(it) }
        compose.onNodeWithTag("remote-help-close").assertIsDisplayed()
        checkWindowAndDismiss()
    }

    @Test
    fun resetCanBeDismissedWithoutConfirmation() {
        show { ClearAppDataDialog(onConfirm = { error("Unexpected reset") }, onDismiss = it) }
        compose.onNodeWithTag("clear-app-data-cancel").assertIsDisplayed()
        checkWindowAndDismiss()
    }

    @Test
    fun addressDialogHidesBars() {
        show { PhoneAddressDialog(PhoneAddressInput.Starting, SettingsSection.SOURCE, it) }
        compose.onNodeWithTag("settings-phone-address-close").assertIsDisplayed()
        checkWindowAndDismiss()
    }

    @Test
    fun diagnosticsHidesBarsWithoutExporting() {
        val reports = flowOf("test")
        compose.setContent { LostFilmTheme { DiagnosticsExport(reports) } }
        checkWindowAndDismiss()
    }

    @Test
    fun playbackLoadingHidesBarsAndCancelsOnBack() {
        show { PlaybackLoadingDialog(null, null, null, null, false, onCancel = it) }
        checkWindowAndDismiss()
    }

    @Test
    fun moreActionsHideBars() {
        val action = DetailsStageActionUiModel(
            actionId = "test",
            rowId = null,
            label = DetailsUiText.Literal("Действие"),
            subtitle = DetailsUiText.Literal(""),
            actionType = DetailsStageActionType.NONE,
        )
        show { DetailsOverflowActionsPanel(listOf(action), it, {}) }
        compose.onNodeWithText("Действие").assertIsDisplayed()
        checkWindowAndDismiss()
    }

    private fun show(content: @Composable (() -> Unit) -> Unit) {
        val visible = mutableStateOf(true)
        compose.setContent {
            LostFilmTheme {
                if (visible.value) content { visible.value = false }
            }
        }
    }

    private fun checkWindowAndDismiss() {
        val dialog = compose.runOnIdle { ShadowDialog.getLatestDialog() as ComponentDialog }
        compose.runOnIdle {
            assertTrue(dialog.isShowing)
            assertBarsHidden(checkNotNull(dialog.window).decorView)
            dialog.onBackPressedDispatcher.onBackPressed()
        }
        compose.runOnIdle { assertFalse(dialog.isShowing) }
    }

    @Suppress("DEPRECATION")
    private fun assertBarsHidden(decor: View) {
        val flags = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        assertEquals(flags, decor.systemUiVisibility and flags)
    }
}
