package com.kraat.lostfilmnewtv.navigation

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.ui.components.TvTransientError
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import com.kraat.lostfilmnewtv.updates.ApkLaunchResult
import com.kraat.lostfilmnewtv.updates.AppUpdateRefreshResult
import com.kraat.lostfilmnewtv.updates.SavedAppUpdate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HomeUpdateErrorTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun onlyFailedUpdatesProduceMessages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val saved = SavedAppUpdate("2", "https://example.org/app.apk")
        assertNull(AppUpdateRefreshResult.UpdateSaved(saved).updateError())
        assertNull(AppUpdateRefreshResult.UpToDate("1").updateError())
        assertNull(ApkLaunchResult.OPENED.launchError(context))
        for (result in ApkLaunchResult.entries.filterNot { it == ApkLaunchResult.OPENED }) {
            assertEquals(context.getString(result.message), result.launchError(context)?.text)
        }
    }

    @Test
    fun repeatedFailureStartsFreshTimeoutAndSuccessClearsIt() {
        val first = AppUpdateRefreshResult.FailedKeptPrevious("1", "offline")
        val next = AppUpdateRefreshResult.FailedEmpty("1", "offline")
        val event = mutableStateOf(first.updateError())
        compose.setContent {
            LostFilmTheme { TvTransientError(event.value) { event.value = null } }
        }
        val clock = compose.mainClock
        clock.autoAdvance = false
        val message = compose.onNodeWithText("offline")
        message.assertIsDisplayed()
        clock.advanceTimeBy(2500)
        clock.autoAdvance = true
        compose.runOnIdle { event.value = next.updateError() }
        compose.waitForIdle()
        clock.autoAdvance = false
        clock.advanceTimeBy(4800)
        message.assertIsDisplayed()
        clock.advanceTimeBy(400)
        message.assertDoesNotExist()
        clock.autoAdvance = true
        compose.runOnIdle { event.value = first.updateError() }
        message.assertIsDisplayed()
        compose.runOnIdle { event.value = AppUpdateRefreshResult.UpToDate("1").updateError() }
        message.assertDoesNotExist()
    }
}
