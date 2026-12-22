package com.kraat.lostfilmnewtv.updates

import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkSignatureVerifierInstrumentedTest {

    @Test
    fun verifyDownloadedApk_acceptsInstalledApk() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val apk = File(context.applicationInfo.sourceDir)

        assertTrue(ApkSignatureVerifier.verifyDownloadedApk(context, apk))
    }
}
