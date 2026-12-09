package com.kraat.lostfilmnewtv.ui.settings

import com.kraat.lostfilmnewtv.di.NetworkModule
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
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TorrServeEndpointCheckerTest {
    @Test
    fun check_rejectsPublicCleartextDestinationBeforeSendingRequest() = runTest {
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
            val checker = OkHttpTorrServeEndpointChecker(client, { false })

            val result = checker.check("http://remote.example")

            assertFalse(result.isEndpointReachable)
            assertEquals(0, server.requestCount)
        }
    }

    @Test
    fun check_sendsBasicAuthAndReportsServerResponse() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(401))
            server.enqueue(MockResponse().setBody("MatriX"))
            val checker =
                OkHttpTorrServeEndpointChecker(NetworkModule.provideOkHttpClient(), { false })
            val baseUrl = server.url("/").toString()

            val unauthorized = checker.check(baseUrl)
            assertTrue(unauthorized.isAuthorizationRejected)
            assertFalse(unauthorized.isEndpointReachable)
            assertEquals(null, server.takeRequest().getHeader("Authorization"))

            val connected = checker.check(baseUrl, "viewer", "test-password")
            assertTrue(connected.isEndpointReachable)
            val request = server.takeRequest()
            assertEquals("/echo", request.path)
            assertEquals(
                Credentials.basic("viewer", "test-password"),
                request.getHeader("Authorization"),
            )
        }
    }
}
