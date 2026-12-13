package com.kraat.lostfilmnewtv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rUS")
class DefaultLanguageTest {
    @Test
    fun englishTvUsesRussianInterface() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Настройки", context.getString(R.string.settings_title))
        assertEquals("Воспроизведение", context.getString(R.string.settings_section_playback))
        assertEquals("Войти", context.getString(R.string.action_sign_in))
    }
}
