package com.kraat.lostfilmnewtv.ui.components

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import com.kraat.lostfilmnewtv.ui.theme.logoBitmap
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
class LogoBitmapTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun menuAndPlaceholdersShareOneBitmap() {
        lateinit var menu: ImageBitmap
        lateinit var placeholder: ImageBitmap
        rule.setContent {
            LostFilmTheme {
                menu = logoBitmap()
                placeholder = logoBitmap()
            }
        }
        rule.runOnIdle { assertSame(menu, placeholder) }
    }
}
