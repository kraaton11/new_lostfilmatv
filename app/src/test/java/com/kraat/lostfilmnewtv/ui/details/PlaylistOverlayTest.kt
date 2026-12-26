package com.kraat.lostfilmnewtv.ui.details

import android.content.Context
import android.view.WindowManager
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode
import com.kraat.lostfilmnewtv.platform.torrserve.StreamProgress
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowWindowManagerImpl

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class PlaylistOverlayTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun permissionProgressRemoteFocusAndDismissal() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val windows = Shadow.extract<ShadowWindowManagerImpl>(
            context.getSystemService(WindowManager::class.java),
        )
        fun panels() = windows.views.filterIsInstance<ComposeView>()
        val overlay = PlaylistOverlay(context, AppTheme.CLASSIC, "Сериал")
        val episode = SeriesGuideEpisode("1/4", null, 1, 4, "Эпизод", "", false)
        val state = EpisodeLoading(
            episode,
            quality = "720p",
            connecting = true,
            stats = StreamProgress.Stats(
                12,
                seeds = 5,
                bytesPerSecond = 8808038,
                cachedBytes = 2097152,
            ),
        )
        ShadowSettings.setCanDrawOverlays(false)
        overlay.render(state)
        assertTrue(panels().isEmpty())
        ShadowSettings.setCanDrawOverlays(true)
        try {
            overlay.render(state)
            val panel = panels().single()
            val owner = checkNotNull(panel.findViewTreeLifecycleOwner())
            val params = panel.layoutParams as WindowManager.LayoutParams
            assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, params.type)
            assertEquals(WindowManager.LayoutParams.MATCH_PARENT, params.width)
            assertEquals(WindowManager.LayoutParams.WRAP_CONTENT, params.height)
            assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
            assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
            overlay.render(state.copy(percent = 60))
            listOf(
                "Сериал",
                "720p",
                "60%",
                "12 пиров",
                "5 сидов",
                "8,4 МБ/с",
                "В кеше 2 МБ",
            ).forEach {
                compose.onNodeWithText(it).assertExists()
            }
            compose.onNodeWithText("Сезон 1 · Серия 4").assertExists()
            overlay.render(null)
            assertTrue(panels().isEmpty())
            assertEquals(Lifecycle.State.DESTROYED, owner.lifecycle.currentState)
            overlay.render(state)
            ShadowSettings.setCanDrawOverlays(false)
            overlay.render(state)
            assertTrue(panels().isEmpty())
        } finally {
            overlay.hide()
            ShadowSettings.setCanDrawOverlays(false)
        }
    }
}
