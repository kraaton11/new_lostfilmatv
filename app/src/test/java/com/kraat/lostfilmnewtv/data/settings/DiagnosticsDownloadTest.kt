package com.kraat.lostfilmnewtv.data.settings

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class DiagnosticsDownloadTest {
    private val client = OkHttpClient()

    @Test
    fun onlyCurrentLinkDownloadsReportUntilCancelled() = runBlocking {
        val ready = CompletableDeferred<String>()
        val report = "Отчёт\nline 2"
        val job = launch(Dispatchers.IO) {
            serveDiagnostics(report, "127.0.0.1") { ready.complete(it) }
        }
        val url = withTimeout(5000) { ready.await() }
        try {
            for (invalid in listOf(url.substringBeforeLast('/') + "/wrong", "$url?extra")) {
                get(invalid).use {
                    assertEquals(404, it.code)
                    assertFalse(it.body!!.string().contains(report))
                }
            }
            get(url).use {
                assertEquals(200, it.code)
                assertEquals("no-store", it.header("Cache-Control"))
                assertEquals(
                    "attachment; filename=lostfilm-diagnostics.txt",
                    it.header("Content-Disposition"),
                )
                assertEquals(report, it.body!!.string())
            }
        } finally {
            job.cancelAndJoin()
        }
        assertThrows(IOException::class.java) { get(url).close() }
        Unit
    }

    private fun get(url: String) = client.newCall(Request.Builder().url(url).build()).execute()
}
