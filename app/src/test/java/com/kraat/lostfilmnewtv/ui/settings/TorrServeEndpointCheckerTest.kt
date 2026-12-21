package com.kraat.lostfilmnewtv.ui.settings

import com.kraat.lostfilmnewtv.data.network.LanAddressPolicy
import com.kraat.lostfilmnewtv.di.NetworkModule
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeAvailabilityChecker
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClient
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClientResolver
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
                server.enqueue(MockResponse().setResponseCode(404))
                server.enqueue(MockResponse().setResponseCode(307).setHeader("Location", target))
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
    fun rejectsUnrelatedHttpServicesBeforeRecognizingSilo() = runTest {
        MockWebServer().use { server ->
            repeat(2) { server.enqueue(MockResponse().setBody("unrelated")) }
            server.enqueue(MockResponse().setBody("""{"status":"ok"}"""))
            val checker =
                OkHttpTorrServeEndpointChecker(OkHttpClient(), Clients(TorrServeClient.SILO))
            val address = server.url("/").toString()
            assertFalse(checker.check(address).isEndpointReachable)
            assertTrue(checker.check(address).isEndpointReachable)
            for (path in listOf("/api/system/ping", "/echo", "/api/system/ping")) {
                val request = server.takeRequest()
                assertEquals(path, request.path)
                assertEquals(null, request.getHeader("Authorization"))
            }
        }
    }

    @Test
    fun standaloneMatrixNeedsNoInstalledClient() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(MockResponse().setBody("MatriX.152"))
            val result = OkHttpTorrServeEndpointChecker(OkHttpClient(), Clients())
                .check(server.url("/").toString())
            assertFalse(result.isAppInstalled)
            assertTrue(result.isEndpointReachable)
            assertEquals(TorrServeClient.MATRIX, result.client)
        }
    }

    @Test
    fun bothClientsUseMatrixWhenSiloPingFailsOnSamePort() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(MockResponse().setBody("MatriX"))
            val clients = Clients(TorrServeClient.MATRIX, TorrServeClient.SILO)
            val result = OkHttpTorrServeEndpointChecker(OkHttpClient(), clients)
                .check(server.url("/").toString())
            assertTrue(result.isEndpointReachable)
            assertEquals(TorrServeClient.MATRIX, result.client)
            assertEquals("/api/system/ping", server.takeRequest().path)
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
            server.enqueue(MockResponse().setBody("""{"status":"ok"}"""))
            val result = OkHttpTorrServeEndpointChecker(OkHttpClient(), Clients())
                .check(server.url("/").toString())
            assertFalse(result.isAppInstalled)
            assertTrue(result.isEndpointReachable)
            assertEquals(TorrServeClient.SILO, result.client)
            assertEquals("/api/system/ping", server.takeRequest().path)
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun check_sendsBasicAuthAndReportsServerResponse() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(MockResponse().setResponseCode(401))
            server.enqueue(MockResponse().setResponseCode(404))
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
            assertEquals("/api/system/ping", server.takeRequest().path)
            assertEquals(null, server.takeRequest().getHeader("Authorization"))

            val connected = checker.check(baseUrl, "viewer", "test-password")
            assertTrue(connected.isEndpointReachable)
            assertEquals("/api/system/ping", server.takeRequest().path)
            val request = server.takeRequest()
            assertEquals("/echo", request.path)
            assertEquals(
                Credentials.basic("viewer", "test-password"),
                request.getHeader("Authorization"),
            )
        }
    }
}
