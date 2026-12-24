package com.kraat.lostfilmnewtv.platform.torrserve

import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackDiagnosticsTest {
    @Test
    fun recoversFromFailureAndReportsOnlySelectedNumericCounters() = runTest {
        MockWebServer().use { server ->
            val trace = TorrServeTrace()
            val base = server.url("/").toString().trimEnd('/')
            val endpoint = ServerEndpoint(base, TorrServeClient.MATRIX)
            server.enqueue(MockResponse().setResponseCode(503))
            server.enqueue(
                MockResponse().setBody(
                    """[{"hash":"other","active_peers":99},
                       {"hash":"private","active_peers":3,"connected_seeders":2,"download_speed":123.4,
                        "loaded_size":500,"preloaded_bytes":400,"title":"secret"}]""",
                ),
            )
            server.enqueue(MockResponse().setBody("[]"))
            withContext(trace) {
                TorrentServerClient(OkHttpClient()).observePlayback(endpoint, "private", 1)
            }
            val log = trace.snapshot().joinToString()
            assertTrue("MatriX item 2: HTTP 503" in log)
            assertTrue("peers=3, seeds=2, bytesPerSecond=123" in log)
            assertTrue("cachedBytes=500, preloadedBytes=400" in log)
            assertFalse("private" in log || "secret" in log || "http://" in log)
            assertEquals(3, server.requestCount)
            assertEquals("""{"action":"list"}""", server.takeRequest().body.readUtf8())
        }
    }
}
