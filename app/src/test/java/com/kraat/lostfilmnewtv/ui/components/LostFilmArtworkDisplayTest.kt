package com.kraat.lostfilmnewtv.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru")
class LostFilmArtworkDisplayTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun resolvesExistingPosterOnNewMirrorAfterSettingChanges() {
        val mirror = LostFilmBaseUrl()
        val path = "/Static/Images/362/Posters/image_s9.jpg"
        mirror.set("https://www.lostfilm.tv")
        composeRule.setContent {
            CompositionLocalProvider(
                LocalLostFilmBaseUrl provides mirror.url.collectAsState().value,
            ) {
                Text(resolveArtworkForDisplay(path).orEmpty())
            }
        }
        composeRule.onNodeWithText("https://www.lostfilm.tv$path").assertExists()

        composeRule.runOnIdle { mirror.set("https://www.lostfilm.download") }

        composeRule.onNodeWithText("https://www.lostfilm.download$path").assertExists()
    }
}
