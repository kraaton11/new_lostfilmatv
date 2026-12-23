package com.kraat.lostfilmnewtv.platform.torrserve

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatrixMediaTest {
    @Test
    fun formatUsesSecondsAndBits() {
        val data = Json.parseToJsonElement(
            """{"format":{"duration":"60.125","bit_rate":"8000000"}}""",
        )
        assertEquals(MediaInfo(60125, 8000000), mediaInfo(data))
        assertEquals(MediaInfo(), mediaInfo(Json.parseToJsonElement("null")))
    }

    @Test
    fun warningRequiresSustainedShortage() {
        val speed = SpeedWindow()
        assertFalse(speed.low(500000, 8000000))
        assertFalse(speed.low(500000, 8000000))
        assertTrue(speed.low(500000, 8000000))
        assertFalse(speed.low(2000000, 8000000))
        assertFalse(speed.low(null, 8000000))
        assertFalse(speed.low(1000, null))
    }

    @Test
    fun resumeMatchesBothHashAndFile() {
        val rows = Json.parseToJsonElement(
            """[{"hash":"abc","file_index":2,"timecode":42.25}]""",
        )
        assertEquals(37250, resumeTime(rows, TorrentFile("abc", 2)))
        assertNull(resumeTime(rows, TorrentFile("abc", 1)))
        assertNull(resumeTime(rows, TorrentFile("def", 2)))
    }

    @Test
    fun probeSelectedFileAndHandleUnavailableServer() = runBlocking {
        MockWebServer().use { server ->
            val base = server.url("/").toString().dropLast(1)
            val endpoint = ServerEndpoint(base, TorrServeClient.MATRIX)
            val client = TorrentServerClient(OkHttpClient())
            val file = TorrentFile("abc", 3)
            server.enqueue(MockResponse().setBody("""{"available":true}"""))
            server.enqueue(MockResponse().setBody("""{"format":{"duration":"3200.5"}}"""))
            assertEquals(3200500, client.probeMedia(endpoint, file).durationMs)
            assertEquals("/ffp/status", server.takeRequest().path)
            assertEquals("/ffp/abc/3", server.takeRequest().path)
            server.enqueue(MockResponse().setResponseCode(404))
            assertEquals(MediaInfo(), client.probeMedia(endpoint, file))
            assertEquals(3, server.requestCount)
        }
    }

    @Test
    fun syncUsesSecondsAndHandlesMissingPosition() = runBlocking {
        MockWebServer().use { server ->
            val base = server.url("/").toString().dropLast(1)
            val endpoint = ServerEndpoint(base, TorrServeClient.MATRIX)
            val client = TorrentServerClient(OkHttpClient())
            val file = TorrentFile("abc", 3)
            server.enqueue(MockResponse())
            client.viewed(endpoint, file, 42750)
            val write = server.takeRequest()
            assertEquals("/viewed", write.path)
            assertEquals(
                """{"action":"set","hash":"abc","file_index":3,"timecode":42.75}""",
                write.body.readUtf8(),
            )
            val rows = """[{"hash":"abc","file_index":3,"timecode":42.75}]"""
            server.enqueue(MockResponse().setBody(rows))
            assertEquals(37750, client.viewed(endpoint, file))
            assertEquals("""{"action":"list","hash":"abc"}""", server.takeRequest().body.readUtf8())
            server.enqueue(MockResponse().setBody("[]"))
            assertNull(client.viewed(endpoint, file))
            server.enqueue(MockResponse().setBody("bad"))
            assertNull(client.viewed(endpoint, file))
        }
    }
}
