package com.kraat.lostfilmnewtv.platform.torrserve

import java.io.IOException
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MatrixReadersTest {
    private val client = TorrentServerClient(OkHttpClient())
    private val hash = "a".repeat(40)

    private fun MockWebServer.endpoint() =
        ServerEndpoint(url("/").toString().trimEnd('/'), TorrServeClient.MATRIX)

    private fun reader(piece: Int) =
        MockResponse().setBody("""{"PiecesCount":1000,"Readers":[{"Reader":$piece}]}""")

    @Test
    fun temporaryFailureRequiresTwoFreshSamples() = runTest {
        MockWebServer().use { server ->
            server.enqueue(reader(970))
            server.enqueue(MockResponse().setResponseCode(503))
            server.enqueue(reader(975))
            server.enqueue(reader(980))
            val trace = TorrServeTrace()
            withContext(trace) { client.awaitLastPieces(server.endpoint(), hash) }
            assertTrue(trace.snapshot().any { "MatriX cache: HTTP 503" in it })
            assertEquals(4, server.requestCount)
        }
    }

    @Test
    fun missingPieceCountBreaksContinuity() = runTest {
        MockWebServer().use { server ->
            server.enqueue(reader(970))
            server.enqueue(MockResponse().setBody("{}"))
            server.enqueue(reader(975))
            server.enqueue(reader(980))
            client.awaitLastPieces(server.endpoint(), hash)
            assertEquals(4, server.requestCount)
        }
    }

    @Test
    fun secondReaderInterruptsTheSequenceWithoutEndingMonitoring() = runTest {
        MockWebServer().use { server ->
            val both = """{"PiecesCount":1000,"Readers":[{"Reader":971},{"Reader":999}]}"""
            server.enqueue(reader(970))
            server.enqueue(MockResponse().setBody(both))
            server.enqueue(reader(975))
            server.enqueue(reader(980))
            client.awaitLastPieces(server.endpoint(), hash)
            assertEquals(4, server.requestCount)
        }
    }

    @Test
    fun rejectedRequestsAreNotRetried() = runTest {
        MockWebServer().use { server ->
            repeat(6) { server.enqueue(MockResponse().setResponseCode(401)) }
            val error = runCatching {
                client.awaitLastPieces(server.endpoint(), hash)
            }.exceptionOrNull()
            assertEquals(401, (error as? TorrentHttpException)?.status)
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun persistentFailureStopsPolling() = runTest {
        MockWebServer().use { server ->
            repeat(7) { server.enqueue(MockResponse().setResponseCode(503)) }
            val error = runCatching {
                client.awaitLastPieces(server.endpoint(), hash)
            }.exceptionOrNull()
            assertTrue(error is IOException)
            assertEquals(6, server.requestCount)
        }
    }
}
