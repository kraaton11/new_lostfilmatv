package com.kraat.lostfilmnewtv.playback

import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeTrace
import java.io.ByteArrayOutputStream
import java.net.Socket
import java.net.URI
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistServerTest {
    private fun request(url: String, method: String = "GET"): String {
        val uri = URI(url)
        return Socket(uri.host, uri.port).use { socket ->
            socket.soTimeout = 4000
            socket.getOutputStream().write(
                "$method ${uri.path} HTTP/1.1\r\nRange: bytes=5-\r\n\r\n".toByteArray(),
            )
            socket.getInputStream().bufferedReader().readText()
        }
    }

    @Test
    fun diagnosticsRunOnceForSingleItemAndStopOnClose() = runBlocking {
        val started = CompletableDeferred<Int>()
        val stopped = CompletableDeferred<Unit>()
        val attempts = AtomicInteger()
        PlaylistServer(1, redirect("http://matrix/only"), diagnostics = { index ->
            attempts.incrementAndGet()
            started.complete(index)
            try {
                awaitCancellation()
            } finally {
                stopped.complete(Unit)
            }
        }) { null }.use { server ->
            server.start()
            request(server.urls.single(), "HEAD")
            assertFalse(started.isCompleted)
            repeat(2) { request(server.urls.single()) }
            assertEquals(0, withTimeout(4000) { started.await() })
        }
        withTimeout(4000) { stopped.await() }
        assertEquals(1, attempts.get())
    }

    @Test
    fun onlyFirstGetStartsMonitorAndNextEpisodeCancelsIt() = runBlocking {
        val started = CompletableDeferred<Int>()
        val stopped = CompletableDeferred<Unit>()
        val attempts = AtomicInteger()
        PlaylistServer(2, redirect("http://matrix/first"), monitor = { index ->
            attempts.incrementAndGet()
            started.complete(index)
            try {
                awaitCancellation()
            } finally {
                stopped.complete(Unit)
            }
        }) { redirect("http://matrix/next") }.use { server ->
            server.start()
            request(server.urls.first(), "HEAD")
            assertFalse(started.isCompleted)
            request(server.urls.first())
            assertEquals(0, withTimeout(4000) { started.await() })
            request(server.urls.first())
            request(server.urls.last())
            withTimeout(4000) { stopped.await() }
            assertEquals(1, attempts.get())
        }
    }

    @Test
    fun concurrentRequestsAndSeekSharePreparationWhileMetadataDoesNotStartIt() = runBlocking {
        val attempts = AtomicInteger()
        PlaylistServer(2) {
            attempts.incrementAndGet()
            delay(100)
            redirect("http://matrix/stream?index=$it")
        }.use { server ->
            server.start()
            val url = server.urls.first()
            assertTrue(request(url, "HEAD").contains("405"))
            assertTrue(request(url.replace(".mp4", ".srt")).contains("404"))
            assertEquals(0, attempts.get())
            val results = List(5) { async(Dispatchers.IO) { request(url) } }.awaitAll()
            assertTrue(results.all { it.contains("Location: http://matrix/stream?index=0") })
            assertTrue(request(url, "HEAD").contains("302"))
            assertTrue(request(url).contains("302"))
            assertEquals(1, attempts.get())
        }
    }

    @Test
    fun preparedFirstEpisodeIsReusedAndFollowingEpisodesStayLazy() {
        val requests = java.util.concurrent.ConcurrentLinkedQueue<Int>()
        PlaylistServer(2, first = redirect("http://matrix/first")) { index ->
            requests.add(index)
            redirect("http://matrix/next")
        }.use { server ->
            server.start()
            val first = server.urls.first()
            assertTrue(request(first, "HEAD").contains("Location: http://matrix/first"))
            repeat(2) { assertTrue(request(first).contains("Location: http://matrix/first")) }
            assertTrue(requests.isEmpty())
            assertTrue(request(server.urls.last()).contains("Location: http://matrix/next"))
            assertTrue(request(first).contains("Location: http://matrix/first"))
            assertEquals(listOf(1), requests.toList())
        }
    }

    @Test
    fun preparationFailureCanBeRetried() {
        var tries = 0
        val trace = TorrServeTrace()
        PlaylistServer(2, trace = trace) {
            if (++tries == 1) error("private-url")
            redirect("http://matrix/stream")
        }.use {
            it.start()
            assertTrue(request(it.urls.last()).contains("503"))
            assertTrue(request(it.urls.last()).contains("302"))
            val log = trace.snapshot().joinToString()
            assertTrue("Playlist item 2: preparation failed" in log)
            assertTrue("Playlist server: HTTP 503" in log)
            assertFalse("private-url" in log || "http://" in log)
        }
    }

    @Test
    fun resumeRangeRedirectsOpenStreamWithoutReadingVideo() = runBlocking {
        MockWebServer().use { matrix ->
            matrix.enqueue(MockResponse().setResponseCode(503))
            val url = matrix.url("/stream").toString()
            val stream = MatrixStream(OkHttpClient()).prepare(url, null)
            val output = ByteArrayOutputStream()
            stream(output, "bytes=155189248-", false)
            assertEquals(0, matrix.requestCount)
            assertTrue(output.toString().startsWith("HTTP/1.1 302"))
            assertTrue(output.toString().contains("Location: $url\r\n"))
            val trace = TorrServeTrace()
            PlaylistServer(1, stream, trace = trace) { null }.use { server ->
                server.start()
                request(server.urls.single())
                val log = trace.snapshot().joinToString()
                assertTrue("redirect 302, offset=5" in log)
                assertFalse(url in log)
            }
        }
    }

    @Test
    fun proxyFailureReportsStatusWithoutStreamOrCredentials() = runBlocking {
        MockWebServer().use { matrix ->
            matrix.enqueue(MockResponse().setResponseCode(401))
            matrix.enqueue(MockResponse().setResponseCode(403))
            val stream = MatrixStream(OkHttpClient()).prepare(
                matrix.url("/stream?private").toString(),
                "Basic secret",
            )
            val trace = TorrServeTrace()
            PlaylistServer(1, stream, trace = trace) { null }.use {
                it.start()
                assertTrue(request(it.urls.first()).contains("502"))
                val log = trace.snapshot().joinToString()
                assertTrue("proxy, offset=5" in log)
                assertTrue("Playlist proxy: HTTP 403, sent 502" in log)
                assertFalse("secret" in log || "private" in log || "http://" in log)
            }
        }
    }

    @Test
    fun protectedStreamForwardsOnlyRangeAndKeepsAuthorizationPrivate() = runBlocking {
        MockWebServer().use { matrix ->
            matrix.enqueue(MockResponse().setResponseCode(401))
            matrix.enqueue(
                MockResponse().setResponseCode(206).setBody("video")
                    .addHeader("Content-Range", "bytes 5-9/10")
                    .addHeader("Set-Cookie", "private"),
            )
            val stream = MatrixStream(OkHttpClient()).prepare(
                matrix.url("/stream").toString(),
                "Basic secret",
            )
            val output = ByteArrayOutputStream()
            stream(output, "bytes=5-", false)
            assertEquals(null, matrix.takeRequest().getHeader("Authorization"))
            val request = matrix.takeRequest()
            assertEquals("Basic secret", request.getHeader("Authorization"))
            assertEquals("bytes=5-", request.getHeader("Range"))
            assertFalse(output.toString().contains("secret"))
            assertFalse(output.toString().contains("private"))
            assertTrue(output.toString().contains("bytes 5-9/10"))
            assertTrue(output.toString().endsWith("video"))
        }
    }
}
