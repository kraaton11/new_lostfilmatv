package com.kraat.lostfilmnewtv.platform.torrserve

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamBufferTest {
    @Test
    fun slowMatrixPrefixCanStartWithTwoMiB() = runBlocking {
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    if (request.getHeader("Range") == "bytes=-65536") {
                        MockResponse().setResponseCode(206).setBody("tail")
                    } else {
                        MockResponse().setResponseCode(206)
                            .setBody(Buffer().write(ByteArray(4 * 1024 * 1024)))
                            .throttleBody(2L * 1024 * 1024, 7, TimeUnit.SECONDS)
                    }
            }
            val trace = TorrServeTrace()
            val events = mutableListOf<StreamProgress>()
            withContext(Dispatchers.IO + trace) {
                StreamBuffer(OkHttpClient(), events::add)
                    .prepare(server.url("/stream"), null, true) {}
            }
            assertEquals(StreamProgress.Buffer(100), events.last())
            assertFalse(StreamProgress.Buffer(51) in events)
            assertTrue(trace.snapshot().any { "Buffer: first prefix byte" in it })
            assertTrue(trace.snapshot().any { "Buffer: early start, minimumMiB=2" in it })
        }
    }

    @Test
    fun stalledTailDoesNotBlockPlayablePrefix() = runBlocking {
        val (events, trace) = prepareWithStalledTail(206)
        assertEquals(StreamProgress.Buffer(100), events.last())
        val report = trace.snapshot().joinToString()
        assertTrue(report.contains("Buffer: prefix ready"))
        assertTrue(report.contains("Buffer: tail wait limit"))
        assertFalse(report.contains("private"))
    }

    @Test(expected = StreamBufferException::class)
    fun prefixFailureCancelsStalledTail() {
        runBlocking { prepareWithStalledTail(503) }
    }

    private suspend fun prepareWithStalledTail(
        status: Int,
    ): Pair<List<StreamProgress>, TorrServeTrace> = MockWebServer().use { server ->
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.getHeader("Range") == "bytes=-65536") {
                    MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)
                } else {
                    MockResponse().setResponseCode(status).setBody("video")
                }
        }
        val trace = TorrServeTrace()
        val events = mutableListOf<StreamProgress>()
        withContext(Dispatchers.IO + trace) {
            withTimeout(5000) {
                StreamBuffer(OkHttpClient(), events::add)
                    .prepare(server.url("/stream?link=private"), null, true) {}
            }
        }
        events to trace
    }
}
