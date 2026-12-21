package com.kraat.lostfilmnewtv.playback

import java.io.ByteArrayOutputStream
import java.net.Socket
import java.net.URI
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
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
        PlaylistServer(1) {
            if (++tries == 1) error("Unavailable")
            redirect("http://matrix/stream")
        }.use {
            it.start()
            assertTrue(request(it.urls.first()).contains("503"))
            assertTrue(request(it.urls.first()).contains("302"))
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
