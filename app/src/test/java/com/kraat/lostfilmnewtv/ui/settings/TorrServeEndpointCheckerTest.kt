package com.kraat.lostfilmnewtv.ui.settings

import com.kraat.lostfilmnewtv.data.network.LanAddressPolicy
import com.kraat.lostfilmnewtv.di.NetworkModule
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeAvailabilityChecker
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClient
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClientResolver
import com.kraat.lostfilmnewtv.platform.torrserve.TorrentServerClient
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import kotlinx.coroutines.test.runTest
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TorrServeEndpointCheckerTest {
    private class Clients(vararg val installed: TorrServeClient) :
        TorrServeAvailabilityChecker,
        TorrServeClientResolver {
        override suspend fun isAvailable() = installed.isNotEmpty()
        override suspend fun resolveClient() = installed.firstOrNull()
        override suspend fun resolveClients() = installed.toList()
    }

    @Test
    fun onlySuccessfulHttpsUpgradeReportsRedirect() = runTest {
        MockWebServer().use { server ->
            val base = server.url("/").toString()
            val target = base.replaceFirst("http:", "https:") + "echo"
            for (code in listOf(200, 403)) {
                server.enqueue(MockResponse().setResponseCode(307).setHeader("Location", target))
                if (code == 403) server.enqueue(MockResponse().setResponseCode(404))
                val transport = OkHttpClient.Builder().addInterceptor { chain ->
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                        .code(code).message("Test").body("MatriX.152".toResponseBody()).build()
                }.build()
                val result = OkHttpTorrServeEndpointChecker(transport, Clients()).check(base)
                assertEquals(code == 200, result.upgradedToHttps)
                assertEquals(code == 200, result.isEndpointReachable)
            }
        }
    }

    @Test
    fun settingsProbeKeepsHttpsUpgradeWhenEchoIsBlocked() = runTest {
        MockWebServer().use { server ->
            val base = server.url("/").toString()
            val target = base.replaceFirst("http:", "https:")
            server.enqueue(
                MockResponse().setResponseCode(307).setHeader("Location", "${target}echo"),
            )
            val paths = mutableListOf<String>()
            val transport = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                paths.add("${request.method} ${request.url}")
                val echo = request.url.encodedPath == "/echo"
                val body = """{"CacheSize":0,"ReaderReadAHead":60,"PreloadCache":10}"""
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                    .code(if (echo) 403 else 200).message("Test")
                    .body(body.toResponseBody()).build()
            }.build()
            val result = OkHttpTorrServeEndpointChecker(transport, Clients()).check(base)
            assertTrue(result.isEndpointReachable)
            assertTrue(result.upgradedToHttps)
            assertFalse(result.isAuthorizationRejected)
            assertEquals(TorrServeClient.MATRIX, result.client)
            assertEquals(listOf("GET ${target}echo", "POST ${target}settings"), paths)
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun rejectsUnrelatedHttpServicesBeforeRecognizingSilo() = runTest {
        MockWebServer().use { server ->
            repeat(5) { server.enqueue(MockResponse().setBody("unrelated")) }
            server.enqueue(MockResponse().setBody("""{"status":"ok"}"""))
            val http = OkHttpClient()
            val checker = OkHttpTorrServeEndpointChecker(
                http,
                Clients(TorrServeClient.SILO),
                server = TorrentServerClient(http, siloEnabled = true),
            )
            val address = server.url("/").toString()
            assertFalse(checker.check(address).isEndpointReachable)
            assertTrue(checker.check(address).isEndpointReachable)
            val paths = listOf("/echo", "/settings", "/api/system/ping")
            assertEquals(paths.size * 2, server.requestCount)
            for (path in paths + paths) {
                val request = server.takeRequest()
                assertEquals(path, request.path)
                assertEquals(null, request.getHeader("Authorization"))
            }
        }
    }

    @Test
    fun standaloneMatrixNeedsNoInstalledClient() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("MatriX.152"))
            val result = OkHttpTorrServeEndpointChecker(OkHttpClient(), Clients())
                .check(server.url("/").toString())
            assertFalse(result.isAppInstalled)
            assertTrue(result.isEndpointReachable)
            assertEquals(TorrServeClient.MATRIX, result.client)
        }
    }

    @Test
    fun bothClientsPreferMatrixWithoutSiloPing() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("MatriX"))
            server.enqueue(MockResponse().setBody("""{"status":"ok"}"""))
            val clients = Clients(TorrServeClient.MATRIX, TorrServeClient.SILO)
            val result = OkHttpTorrServeEndpointChecker(OkHttpClient(), clients)
                .check(server.url("/").toString())
            assertTrue(result.isEndpointReachable)
            assertEquals(TorrServeClient.MATRIX, result.client)
            assertEquals(1, server.requestCount)
            assertEquals("/echo", server.takeRequest().path)
        }
    }

    @Test
    fun publicHttpOnlyAllowsMatrixProbeAndAddWithoutAuthorization() {
        val publicIp = InetAddress.getByName("203.0.113.10")
        val localIp = InetAddress.getByName("192.168.1.10")
        val remote = listOf(publicIp)
        assertEquals(publicIp, LanAddressPolicy.selectServer(remote, "/echo", null, null))
        assertEquals(publicIp, LanAddressPolicy.selectServer(remote, "/torrents", null, "payload"))
        assertEquals(
            null,
            LanAddressPolicy.selectServer(remote, "/torrents", "Basic abc", "payload"),
        )
        assertEquals(null, LanAddressPolicy.selectServer(remote, "/api/torrents", null, "payload"))
        assertEquals(null, LanAddressPolicy.selectServer(remote, "/echo", "Basic abc", null))
        assertEquals(null, LanAddressPolicy.selectServer(remote, "/echo", null, "payload"))
        assertEquals(null, LanAddressPolicy.selectServer(remote, "/api/system/ping", null, null))
        assertEquals(null, LanAddressPolicy.selectServer(remote, "/settings", null, "payload"))
        assertEquals(localIp, LanAddressPolicy.selectServer(remote + localIp, "/echo", null, null))
    }

    @Test
    fun check_rejectsPublicCleartextCredentialsBeforeSendingRequest() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("unexpected public response"))
            val client = OkHttpClient.Builder()
                .proxySelector(object : ProxySelector() {
                    override fun select(uri: URI): List<Proxy> = listOf(
                        Proxy(Proxy.Type.HTTP, InetSocketAddress(server.hostName, server.port)),
                    )

                    override fun connectFailed(uri: URI, sa: SocketAddress, ioe: IOException) = Unit
                })
                .dns { listOf(InetAddress.getByAddress(byteArrayOf(8, 8, 8, 8))) }
                .build()
            val checker = OkHttpTorrServeEndpointChecker(client, Clients(TorrServeClient.MATRIX))

            val result = checker.check("http://remote.example", "viewer", "test-password")

            assertFalse(result.isEndpointReachable)
            assertEquals(0, server.requestCount)
        }
    }

    @Test
    fun standaloneSiloNeedsNoInstalledClient() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(401))
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(MockResponse().setBody("""{"status":"ok"}"""))
            val http = OkHttpClient()
            val result = OkHttpTorrServeEndpointChecker(
                http,
                Clients(),
                server = TorrentServerClient(http, siloEnabled = true),
            ).check(server.url("/").toString(), "viewer", "test-password")
            assertFalse(result.isAppInstalled)
            assertTrue(result.isEndpointReachable)
            assertEquals(TorrServeClient.SILO, result.client)
            assertFalse(result.isAuthorizationRejected)
            assertEquals(3, server.requestCount)
            assertEquals("/echo", server.takeRequest().path)
            assertEquals("/settings", server.takeRequest().path)
            val ping = server.takeRequest()
            assertEquals("/api/system/ping", ping.path)
            assertEquals(null, ping.getHeader("Authorization"))
        }
    }

    @Test
    fun check_sendsBasicAuthAndReportsServerResponse() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(MockResponse().setResponseCode(401))
            server.enqueue(MockResponse().setBody("MatriX"))
            val checker =
                OkHttpTorrServeEndpointChecker(
                    NetworkModule.provideOkHttpClient(),
                    Clients(TorrServeClient.MATRIX),
                )
            val baseUrl = server.url("/").toString()

            val unauthorized = checker.check(baseUrl)
            assertTrue(unauthorized.isAuthorizationRejected)
            assertFalse(unauthorized.isEndpointReachable)
            val echo = server.takeRequest()
            assertEquals("/echo", echo.path)
            assertEquals(null, echo.getHeader("Authorization"))
            assertEquals("/settings", server.takeRequest().path)
            assertEquals(2, server.requestCount)

            val connected = checker.check(baseUrl, "viewer", "test-password")
            assertTrue(connected.isEndpointReachable)
            assertEquals(3, server.requestCount)
            val request = server.takeRequest()
            assertEquals("/echo", request.path)
            assertEquals(
                Credentials.basic("viewer", "test-password"),
                request.getHeader("Authorization"),
            )
        }
    }
}
