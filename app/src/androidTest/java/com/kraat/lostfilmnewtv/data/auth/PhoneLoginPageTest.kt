package com.kraat.lostfilmnewtv.data.auth

import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneLoginPageTest {
    @Test
    fun rendersLocalizedPageWithAndroidRegexEngine() {
        val strings = AppStrings(ApplicationProvider.getApplicationContext())

        val html = strings.phoneLoginPage()

        assertTrue(html.contains("<title>${strings[R.string.phone_login_title]}</title>"))
        assertFalse(html.contains("{{"))
    }
}
