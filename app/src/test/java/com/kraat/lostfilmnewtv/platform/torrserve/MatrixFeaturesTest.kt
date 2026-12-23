package com.kraat.lostfilmnewtv.platform.torrserve

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatrixFeaturesTest {
    private val hash = "a".repeat(40)
    private val http = OkHttpClient()

    private fun cache(piece: Int) = """{"PiecesCount":1000,"Readers":[{"Reader":$piece}]}"""

    @Test
    fun metadataSeekAndPausedReaderDoNotTriggerPreload() {
        val readers = MatrixReaders()
        fun check(piece: Int) =
            readers.approachingEnd(Json.parseToJsonElement(cache(piece)).jsonObject)
        assertFalse(check(999))
        assertFalse(check(0))
        assertFalse(check(970))
        assertFalse(check(970))
        assertFalse(check(969))
        assertFalse(check(971))
        assertTrue(check(975))
    }

    @Test
    fun advancingReaderTriggersTemporaryPreloadWithoutPlaying() = runTest {
        MockWebServer().use { server ->
            val base = server.url("/").toString().trimEnd('/')
            val endpoint = ServerEndpoint(base, TorrServeClient.MATRIX)
            val client = TorrentServerClient(http)
            server.enqueue(MockResponse().setBody(cache(975)))
            server.enqueue(MockResponse().setBody(cache(982)))
            server.enqueue(MockResponse().setBody("""{"hash":"$hash"}"""))
            server.enqueue(MockResponse().setHeadersDelay(9, TimeUnit.SECONDS))
            client.awaitLastPieces(endpoint, "b".repeat(40))
            assertEquals(hash, client.preloadNext(endpoint, "magnet:test", "title", ""))
            repeat(2) { assertEquals("/cache", server.takeRequest().path) }
            val add = server.takeRequest()
            assertEquals("/torrents", add.path)
            assertTrue(add.body.readUtf8().contains(""""save_to_db":false"""))
            assertEquals("/stream?link=$hash&index=1&preload", server.takeRequest().path)
        }
    }

    @Test
    fun stopRefreshingWhenServerLostPreloadedTorrent() = runTest {
        MockWebServer().use { server ->
            val base = server.url("/").toString().trimEnd('/')
            val endpoint = ServerEndpoint(base, TorrServeClient.MATRIX)
            repeat(18) { server.enqueue(MockResponse().setBody("{}")) }
            TorrentServerClient(http).keepPreload(endpoint, hash)
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun reuseChecksOnlyStatusAndRejectsExpiredOrIncompletePreload() = runBlocking {
        MockWebServer().use { server ->
            val base = server.url("/").toString().trimEnd('/')
            val endpoint = ServerEndpoint(base, TorrServeClient.MATRIX)
            assertNull(TorrentServerClient(http).preloadedStream(endpoint, hash))
            assertEquals(0, server.requestCount)
            val client = TorrentServerClient(http) { false }
            val ready = """{"hash":"$hash","stat_string":"Torrent working",
                "preload_size":32,"preloaded_bytes":34}"""
            server.enqueue(MockResponse().setBody(ready))
            assertEquals(
                "$base/stream?link=$hash&index=1&play",
                client.preloadedStream(endpoint, hash),
            )
            assertEquals(1, server.requestCount)
            val request = server.takeRequest()
            assertEquals("/torrents", request.path)
            assertEquals("""{"action":"get","hash":"$hash"}""", request.body.readUtf8())
            for (body in listOf(
                ready.replace(hash, "b".repeat(40)),
                ready.replace("working", "preload"),
                ready.replace("34", "30"),
                "{}",
            )) {
                server.enqueue(MockResponse().setBody(body))
                assertNull(client.preloadedStream(endpoint, hash))
            }
            server.enqueue(MockResponse().setResponseCode(404))
            assertNull(client.preloadedStream(endpoint, hash))
        }
    }

    @Test
    fun speedRequiresCompleteTestFile() = runBlocking {
        MockWebServer().use { server ->
            val base = server.url("/").toString().trimEnd('/')
            val endpoint = ServerEndpoint(base, TorrServeClient.MATRIX)
            server.enqueue(MockResponse().setBody(Buffer().write(ByteArray(8 * 1024 * 1024))))
            assertTrue(http.measureDownload(endpoint) > 0)
            assertEquals("/download/8", server.takeRequest().path)
            server.enqueue(MockResponse().setBody("error"))
            val error = runCatching { http.measureDownload(endpoint) }.exceptionOrNull()
            assertTrue(error is IOException)
        }
    }
}
