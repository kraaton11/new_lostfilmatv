package com.kraat.lostfilmnewtv.platform.torrserve

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TorrentServerClientTest {
    @Test
    fun matrixPreloadIsDistinctFromTotalDownloaded() {
        val data = Json.parseToJsonElement(
            """{"hash":"abc","loaded_size":100,"preload_size":40,"preloaded_bytes":32}""",
        ).jsonObject
        val stats = data.streamStats(true)
        assertEquals(100L, stats.cachedBytes)
        assertEquals(MatrixPreload(32, 40), stats.preload)
        assertEquals(80, stats.preload?.percent)
        assertNull(data.streamStats(false).preload)
        assertEquals(100, MatrixPreload(41, 40).percent)
        val empty = Json.parseToJsonElement("""{"preload_size":0}""").jsonObject
        assertNull(empty.streamStats(true).preload)
    }

    private lateinit var server: MockWebServer
    private lateinit var client: TorrentServerClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = TorrentServerClient(OkHttpClient(), Dispatchers.Unconfined, siloEnabled = true)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun detectsMatrixWithoutProbingSiloWhenBothRespond() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when (request.path) {
                "/echo" -> MockResponse().setBody("MatriX.152")
                "/api/system/ping" -> MockResponse().setBody("""{"status":"ok"}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val endpoint = client.detect(server.url("/").toString())
        assertEquals(TorrServeClient.MATRIX, endpoint?.client)
        assertEquals(1, server.requestCount)
        assertEquals("/echo", server.takeRequest().path)
    }

    @Test
    fun blockedEchoFallsBackToReadOnlySettingsBeforeSilo() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(403))
        server.enqueue(
            MockResponse().setBody(
                """{"CacheSize":67108864,"ReaderReadAHead":95,"PreloadCache":50,"Name":"hidden"}""",
            ),
        )
        val trace = TorrServeTrace()
        val endpoint = withContext(trace) {
            client.detect(server.url("/").toString()) { "test-only" }
        }
        assertEquals(TorrServeClient.MATRIX, endpoint?.client)
        assertEquals(2, server.requestCount)
        assertEquals("/echo", server.takeRequest().path)
        val settings = server.takeRequest()
        assertEquals("/settings", settings.path)
        assertEquals("POST", settings.method)
        assertEquals("""{"action":"get"}""", settings.body.readUtf8())
        assertEquals("test-only", settings.getHeader("Authorization"))
        val log = trace.snapshot().joinToString()
        assertTrue(log.contains("MatriX /settings: OK"))
        assertFalse(log.contains("hidden") || log.contains("test-only") || log.contains("67108864"))
    }

    @Test
    fun defaultDetectionStopsAfterMatrixProbes() = runBlocking {
        repeat(2) { server.enqueue(MockResponse().setResponseCode(404)) }
        server.enqueue(MockResponse().setBody("""{"status":"ok"}"""))
        assertNull(TorrentServerClient(OkHttpClient()).detect(server.url("/").toString()))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun unrelatedSettingsCannotImpersonateMatrix() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(
            MockResponse().setBody("""{"CacheSize":0,"ReaderReadAHead":1,"PreloadCache":"5"}"""),
        )
        server.enqueue(MockResponse().setBody("""{"status":"ok"}"""))
        val endpoint = client.detect(server.url("/").toString())
        assertEquals(TorrServeClient.SILO, endpoint?.client)
        assertEquals(3, server.requestCount)
        assertEquals("/echo", server.takeRequest().path)
        assertEquals("/settings", server.takeRequest().path)
        val ping = server.takeRequest()
        assertEquals("/api/system/ping", ping.path)
        assertNull(ping.getHeader("Authorization"))
    }

    @Test
    fun rejectedProbeDoesNotExposeCredentialsOrOverwritePlayback() = runBlocking {
        val playback = TorrServeTrace.startPlayback()
        val base = server.url("/").toString()
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setBody("""{"status":"ok","version":"1.2.3"}"""))
        withContext(playback) {
            assertEquals(TorrServeClient.SILO, client.detect(base)?.client)
        }
        server.enqueue(MockResponse().setResponseCode(401))
        withContext(TorrServeTrace.startCheck()) {
            client.probeMatrix(base.trimEnd('/'), "hidden")
        }
        val report = TorrServeTrace.report().joinToString()
        assertTrue(report.contains("version: 1.2.3"))
        assertTrue(report.contains("response: "))
        assertTrue(report.contains("HTTP 401"))
        assertTrue(report.contains("auth: rejected"))
        assertFalse(report.contains("hidden"))
        TorrServeTrace.startPlayback()
        playback.event("stale")
        assertFalse(TorrServeTrace.report().any { "stale" in it || "1.2.3" in it })
    }

    @Test
    fun traceRejectsArbitraryServerTextAndReportsConnectionFailure() = runBlocking {
        val trace = TorrServeTrace()
        server.enqueue(MockResponse().setBody("MatriX.123 hidden"))
        withContext(trace) {
            client.probeMatrix(server.url("/").toString().trimEnd('/'))
        }
        trace.failure("Buffer", java.net.ConnectException("hidden"))
        val lines = trace.snapshot().joinToString()
        assertTrue(lines.contains("version: unknown"))
        assertTrue(lines.contains("Buffer: connection failed"))
        assertFalse(lines.contains("hidden"))
    }

    @Test
    fun statsUseStreamFileInsteadOfEntireSeason() {
        val stats = Json.parseToJsonElement(
            """
            {
                "hash":"a", "active_peers":7, "connected_seeders":3, "download_speed":1234.5,
                "loaded_size":1024, "torrent_size":9999999999,
                "file_stats":[{"id":2,"length":8},{"id":1,"length":3330336479}]
            }
            """.trimIndent(),
        ).jsonObject.streamStats(matrix = true)
        assertEquals(StreamProgress.Stats(7, 3, 1234, 1024, 3330336479), stats)
    }

    @Test
    fun statsDistinguishMissingFieldsFromMatrixZeros() {
        val response = Json.parseToJsonElement(
            """{"hash":"a","stat_string":"Torrent getting info"}""",
        ).jsonObject
        assertEquals(
            StreamProgress.Stats(0, 0, 0, 0, gettingInfo = true),
            response.streamStats(matrix = true),
        )
        assertEquals(StreamProgress.Stats(null), response.streamStats(matrix = false))
    }

    @Test
    fun buffersActualStreamWhilePollingPeers() = runBlocking {
        val hash = "a".repeat(40)
        for (type in TorrServeClient.entries) {
            val endpoint = ServerEndpoint(server.url("/").toString().trimEnd('/'), type)
            val events = CopyOnWriteArrayList<StreamProgress>()
            val requests = CopyOnWriteArrayList<RecordedRequest>()
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    requests.add(request)
                    return when {
                        requests.size == 1 -> MockResponse().setBody("""{"hash":"$hash"}""")
                        request.path!!.contains("/stream") -> MockResponse()
                            .setResponseCode(206).setBody("video")
                            .setBodyDelay(1200, TimeUnit.MILLISECONDS)
                        else -> MockResponse().setBody("""{"active_peers":7,"total_peers":23}""")
                    }
                }
            }
            val stream = client.addTorrentAndGetStreamUrl(endpoint, "magnet:test", "", "") {
                events.add(it)
            }
            val ranges = requests.filter { it.getHeader("Range") != null }
            val expected = mutableListOf("bytes=0-4194303")
            if (type == TorrServeClient.MATRIX) expected.add("bytes=-65536")
            assertEquals(expected.sorted(), ranges.map { it.getHeader("Range")!! }.sorted())
            ranges.forEach { assertEquals(stream, it.requestUrl.toString()) }
            assertTrue(events.count { it == StreamProgress.Stats(7) } >= 2)
            val buffer = events.filterIsInstance<StreamProgress.Buffer>()
            assertEquals(StreamProgress.Buffer(100), buffer.last())
        }
    }

    @Test
    fun matrixStartsBothRangesAndWaitsForTailBeforeReportingReady() = runBlocking {
        val tailRequested = CountDownLatch(1)
        val releaseTail = CountDownLatch(1)
        val prefixRead = CountDownLatch(1)
        val events = CopyOnWriteArrayList<StreamProgress>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.getHeader("Range") == "bytes=-65536") {
                    tailRequested.countDown()
                    releaseTail.await(5, TimeUnit.SECONDS)
                } else {
                    check(tailRequested.await(5, TimeUnit.SECONDS))
                }
                return MockResponse().setResponseCode(206).setBody("video")
            }
        }
        val preparation = async(Dispatchers.IO) {
            StreamBuffer(OkHttpClient()) {
                events.add(it)
                if (it == StreamProgress.WaitingForTail) prefixRead.countDown()
            }.prepare(server.url("/stream"), null, includeTail = true) {}
        }
        try {
            assertTrue(prefixRead.await(4, TimeUnit.SECONDS))
            assertTrue(StreamProgress.Buffer(100) !in events)
            assertTrue(preparation.isActive)
        } finally {
            releaseTail.countDown()
        }
        preparation.await()
        assertTrue(StreamProgress.WaitingForTail in events)
        assertEquals(StreamProgress.Buffer(100), events.last())
    }

    @Test
    fun unsupportedSuffixRangeStillAllowsPlayback() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.getHeader("Range") == "bytes=-65536") {
                    MockResponse().setResponseCode(416)
                } else {
                    MockResponse().setResponseCode(206).setBody("video")
                }
        }
        StreamBuffer(OkHttpClient()) {}.prepare(server.url("/stream"), null, includeTail = true) {}
        assertEquals(2, server.requestCount)
    }

    @Test
    fun failedStreamDoesNotLaunchPlayerDespiteActivePeers() = runBlocking {
        val endpoint = ServerEndpoint(server.url("/").toString().trimEnd('/'), TorrServeClient.SILO)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path == "/api/torrents" -> MockResponse().setBody("""{"hash":"abc"}""")
                request.path!!.contains("/stream") -> MockResponse().setResponseCode(503)
                else -> MockResponse().setBody("""{"active_peers":7}""")
            }
        }
        val trace = TorrServeTrace()
        val result = runCatching {
            withContext(trace) {
                client.addTorrentAndGetStreamUrl(endpoint, "magnet:test", "", "") {}
            }
        }
        assertTrue(trace.snapshot().any { it.contains("Buffer: HTTP 503") })
        assertTrue(result.exceptionOrNull() is StreamBufferException)
    }

    @Test
    fun eachAddUsesCurrentSavePreference() = runBlocking {
        var enabled = true
        val api = TorrentServerClient(OkHttpClient(), Dispatchers.Unconfined) { enabled }
        for (type in TorrServeClient.entries) {
            val endpoint = ServerEndpoint(server.url("/").toString().trimEnd('/'), type)
            for (save in listOf(true, false)) {
                enabled = save
                server.enqueue(MockResponse().setBody("""{"hash":"${"a".repeat(40)}"}"""))
                api.addTorrentAndGetStreamUrl(endpoint, "magnet:test", "", "")
                val body = server.takeRequest().body.readUtf8()
                assertTrue(body.contains("\"save_to_db\":$save"))
            }
        }
    }

    @Test
    fun authenticatedHttpsUsesCredentialsOnlyForMatrixRequests() = runBlocking {
        val auth = okhttp3.Credentials.basic("viewer", "password")
        val hash = "a".repeat(40)
        val ranges = CopyOnWriteArrayList<String>()
        val transport = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = when (request.url.encodedPath) {
                "/echo" -> {
                    assertEquals(auth, request.header("Authorization"))
                    "MatriX.152"
                }
                "/torrents" -> {
                    assertEquals(auth, request.header("Authorization"))
                    """{"hash":"$hash"}"""
                }
                "/stream" -> {
                    assertEquals(auth, request.header("Authorization"))
                    ranges.add(requireNotNull(request.header("Range")))
                    "video"
                }
                else -> error("Unexpected request")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(body.toResponseBody()).build()
        }.build()
        val api = TorrentServerClient(transport, Dispatchers.Unconfined)
        val base = "https://matrix.example"
        val trace = TorrServeTrace()
        val events = CopyOnWriteArrayList<StreamProgress>()
        val stream = withContext(trace) {
            val endpoint = requireNotNull(api.detect(base) { auth })
            api.addTorrentAndGetStreamUrl(endpoint, "magnet:test", "", "") {
                events.add(it)
            }
        }
        val report = trace.snapshot().joinToString()
        assertTrue(report.contains("MatriX ($base): OK"))
        assertTrue(report.contains("version: 152, auth: accepted"))
        assertTrue(report.contains("Add torrent: started"))
        assertTrue(report.contains("Add torrent: OK"))
        assertTrue(report.contains("MatriX: file selected, index=1"))
        assertTrue(report.contains("Buffer: prefix ready"))
        assertTrue(report.contains("Buffer: tail request finished"))
        assertTrue(report.contains("Buffer: OK"))
        assertFalse(report.contains(auth) || report.contains(hash) || report.contains("magnet:"))
        assertEquals(listOf("bytes=-65536", "bytes=0-4194303"), ranges.sorted())
        assertTrue(events.contains(StreamProgress.Buffer(100)))
        assertEquals("$base/stream?link=$hash&index=1&play", stream)
    }

    @Test
    fun matrixUpgradeUsesHttpsForAddAndStream() = runBlocking {
        val secureBase = server.url("/").toString().trimEnd('/').replaceFirst("http:", "https:")
        server.enqueue(
            MockResponse().setResponseCode(307).setHeader("Location", "$secureBase/echo"),
        )
        val hash = "b".repeat(40)
        val calls = mutableListOf<String>()
        val transport = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            calls.add("${request.method} ${request.url}")
            val body = if (request.method == "GET") "MatriX.152" else """{"hash":"$hash"}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(body.toResponseBody()).build()
        }.build()
        val api = TorrentServerClient(transport, Dispatchers.Unconfined)
        val endpoint = requireNotNull(api.detect(server.url("/").toString()))
        val stream = api.addTorrentAndGetStreamUrl(endpoint, "magnet:test", "", "")
        assertEquals("$secureBase/stream?link=$hash&index=1&play", stream)
        assertEquals(listOf("GET $secureBase/echo", "POST $secureBase/torrents"), calls)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun matrixRejectsRedirectsToOtherHostsPortsAndPaths() = runBlocking {
        val base = server.url("/").toString().trimEnd('/')
        val target = base.replaceFirst("http:", "https:")
        for (url in listOf(
            "https://other.invalid/echo",
            "$target/other",
            "https://localhost/echo",
            "$base/echo",
        )) {
            server.enqueue(MockResponse().setResponseCode(307).setHeader("Location", url))
            assertEquals(307, client.probeMatrix(base).status)
        }
    }

    @Test
    fun normalize_addsSchemeAndStripsPath() {
        assertEquals("http://192.168.2.244:8091", normalizeServerBaseUrl("192.168.2.244:8091"))
        assertEquals(
            "http://192.168.2.244:8091",
            normalizeServerBaseUrl(" http://192.168.2.244:8091/ "),
        )
        assertEquals(
            "https://example.com:8443",
            normalizeServerBaseUrl("https://example.com:8443/api"),
        )
        assertNull(normalizeServerBaseUrl(""))
        assertNull(normalizeServerBaseUrl("   "))
        assertNull(normalizeServerBaseUrl("ftp://example.com"))
    }

    @Test
    fun isAvailable_pingOk() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{\"status\":\"ok\"}"))

        assertTrue(client.isSiloAvailable(server.url("/").toString()))
        assertEquals("/api/system/ping", server.takeRequest().path)
    }

    @Test
    fun isAvailable_blankIsFalse() = runBlocking {
        assertTrue(!client.isSiloAvailable(""))
        assertTrue(!client.isSiloAvailable("  "))
    }

    @Test
    fun addMagnet_returnsStreamUrlAndSendsPoster() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(201)
                .setBody("""{"hash":"abc123","title":"[LF] Test"}"""),
        )

        val url = client.addTorrentAndGetStreamUrl(
            ServerEndpoint(server.url("/").toString().trimEnd('/'), TorrServeClient.SILO),
            "magnet:?xt=urn:btih:abc123",
            "[LF] Test",
            "https://img.example/poster.jpg",
        )

        assertEquals("${server.url("/").toString().trimEnd('/')}/api/stream/abc123/0", url)
        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("/api/torrents", recorded.path)
        val body = recorded.body.readUtf8()
        assertTrue(body.contains("magnet:?xt=urn:btih:abc123"))
        assertTrue(body.contains("https://img.example/poster.jpg"))
        assertTrue(body.contains("[LF] Test"))
    }

    @Test
    fun addMagnet_serverErrorThrows() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(400).setBody("{\"error\":\"unsupported\"}"))

        val thrown = runCatching {
            client.addTorrentAndGetStreamUrl(
                ServerEndpoint(server.url("/").toString().trimEnd('/'), TorrServeClient.SILO),
                "magnet:?xt=urn:btih:abc123",
                "t",
                "",
            )
        }.exceptionOrNull()

        assertTrue(thrown is java.io.IOException)
    }
}
