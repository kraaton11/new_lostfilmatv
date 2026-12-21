package com.kraat.lostfilmnewtv.platform.torrserve

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TorrentServerClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: TorrentServerClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = TorrentServerClient(OkHttpClient(), Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        server.shutdown()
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
            val stream = client.addMagnetAndGetStreamUrl(endpoint, "magnet:test", "", "") {
                events.add(it)
            }
            val range = requests.single { it.getHeader("Range") != null }
            assertEquals("bytes=0-4194303", range.getHeader("Range"))
            assertEquals(stream, range.requestUrl.toString())
            assertTrue(events.count { it == StreamProgress.Peers(7) } >= 2)
            val buffer = events.filterIsInstance<StreamProgress.Buffer>()
            assertEquals(StreamProgress.Buffer(100), buffer.last())
        }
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
        val result = runCatching {
            client.addMagnetAndGetStreamUrl(endpoint, "magnet:test", "", "") {}
        }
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
                api.addMagnetAndGetStreamUrl(endpoint, "magnet:test", "", "")
                val body = server.takeRequest().body.readUtf8()
                assertTrue(body.contains("\"save_to_db\":$save"))
            }
        }
    }

    @Test
    fun authenticatedHttpsUsesCredentialsOnlyForMatrixRequests() = runBlocking {
        val auth = okhttp3.Credentials.basic("viewer", "password")
        val hash = "a".repeat(40)
        val transport = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = when (request.url.encodedPath) {
                "/api/system/ping" -> {
                    assertNull(request.header("Authorization"))
                    "{}"
                }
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
                    assertEquals("bytes=0-4194303", request.header("Range"))
                    "video"
                }
                else -> error("Unexpected request")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(body.toResponseBody()).build()
        }.build()
        val api = TorrentServerClient(transport, Dispatchers.Unconfined)
        val base = "https://matrix.example"
        val endpoint = requireNotNull(api.detect(base) { auth })
        val events = CopyOnWriteArrayList<StreamProgress>()
        val stream = api.addMagnetAndGetStreamUrl(endpoint, "magnet:test", "", "") {
            events.add(it)
        }
        assertTrue(events.contains(StreamProgress.Buffer(100)))
        assertEquals("$base/stream?link=$hash&index=1&play", stream)
    }

    @Test
    fun matrixUpgradeUsesHttpsForAddAndStream() = runBlocking {
        val secureBase = server.url("/").toString().trimEnd('/').replaceFirst("http:", "https:")
        server.enqueue(MockResponse().setResponseCode(404))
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
        val stream = api.addMagnetAndGetStreamUrl(endpoint, "magnet:test", "", "")
        assertEquals("$secureBase/stream?link=$hash&index=1&play", stream)
        assertEquals(listOf("GET $secureBase/echo", "POST $secureBase/torrents"), calls)
        assertEquals(2, server.requestCount)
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

        val url = client.addMagnetAndGetStreamUrl(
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
            client.addMagnetAndGetStreamUrl(
                ServerEndpoint(server.url("/").toString().trimEnd('/'), TorrServeClient.SILO),
                "magnet:?xt=urn:btih:abc123",
                "t",
                "",
            )
        }.exceptionOrNull()

        assertTrue(thrown is java.io.IOException)
    }
}
