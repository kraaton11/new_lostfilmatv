package com.kraat.lostfilmnewtv.platform.torrserve

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SiloServerClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: SiloServerClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = SiloServerClient(OkHttpClient(), Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun normalize_addsSchemeAndStripsPath() {
        assertEquals("http://192.168.2.244:8091", normalizeSiloBaseUrl("192.168.2.244:8091"))
        assertEquals(
            "http://192.168.2.244:8091",
            normalizeSiloBaseUrl(" http://192.168.2.244:8091/ "),
        )
        assertEquals(
            "https://example.com:8443",
            normalizeSiloBaseUrl("https://example.com:8443/api"),
        )
        assertNull(normalizeSiloBaseUrl(""))
        assertNull(normalizeSiloBaseUrl("   "))
        assertNull(normalizeSiloBaseUrl("ftp://example.com"))
    }

    @Test
    fun isAvailable_pingOk() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{\"status\":\"ok\"}"))

        assertTrue(client.isAvailable(server.url("/").toString()))
        assertEquals("/api/system/ping", server.takeRequest().path)
    }

    @Test
    fun isAvailable_blankIsFalse() = runBlocking {
        assertTrue(!client.isAvailable(""))
        assertTrue(!client.isAvailable("  "))
    }

    @Test
    fun addMagnet_returnsStreamUrlAndSendsPoster() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(201)
                .setBody("""{"hash":"abc123","title":"[LF] Test"}"""),
        )

        val url = client.addMagnetAndGetStreamUrl(
            server.url("/").toString().trimEnd('/'),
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
                server.url("/").toString().trimEnd('/'),
                "magnet:?xt=urn:btih:abc123",
                "t",
                "",
            )
        }.exceptionOrNull()

        assertTrue(thrown is java.io.IOException)
    }
}
