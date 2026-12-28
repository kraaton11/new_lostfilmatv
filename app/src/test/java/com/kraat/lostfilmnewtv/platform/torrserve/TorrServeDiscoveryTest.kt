package com.kraat.lostfilmnewtv.platform.torrserve

import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import java.net.InetAddress
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.any
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.eq
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class TorrServeDiscoveryTest {
    private val manager = mock(NsdManager::class.java)
    private var listener: NsdManager.DiscoveryListener? = null

    private fun discovery(onStart: NsdManager.DiscoveryListener.() -> Unit) {
        doAnswer {
            val callback = it.getArgument<NsdManager.DiscoveryListener>(2)
            listener = callback
            callback.onStart()
            null
        }.`when`(manager).discoverServices(
            eq("_torrserver._tcp"),
            eq(NsdManager.PROTOCOL_DNS_SD),
            any(NsdManager.DiscoveryListener::class.java),
        )
    }

    @Suppress("DEPRECATION")
    private fun service(ip: String, portNumber: Int) = NsdServiceInfo().apply {
        serviceName = "Media $ip"
        host = InetAddress.getByName(ip)
        port = portNumber
    }

    @Suppress("DEPRECATION")
    private fun resolveServices() {
        doAnswer {
            val service = it.getArgument<NsdServiceInfo>(0)
            val callback = it.getArgument<NsdManager.ResolveListener>(1)
            if (service.port == 0) {
                callback.onResolveFailed(service, NsdManager.FAILURE_INTERNAL_ERROR)
            } else {
                callback.onServiceResolved(service)
            }
            null
        }.`when`(manager).resolveService(any(), any())
    }

    @Test
    fun resolvesLocalAddressesUsingAdvertisedPortAndIgnoresUntrustedTxt() = runTest {
        discovery {
            onServiceFound(service("192.168.1.1", 0))
            onServiceFound(service("203.0.113.1", 8090))
            onServiceFound(service("192.168.1.2", 65536))
            val custom = service("192.168.1.3", 9090)
            custom.setAttribute("url", "https://example.org")
            onServiceFound(custom)
            onServiceFound(service("fd00::1", 8090))
            onDiscoveryStopped("_torrserver._tcp")
        }
        resolveServices()
        assertEquals(
            listOf("http://192.168.1.3:9090", "http://[fd00::1]:8090"),
            discoverTorrServe(manager).toList().flatMap { it.addresses },
        )
    }

    @Test
    fun stopsListeningAfterFirstResult() = runTest {
        discovery { onServiceFound(service("10.0.0.2", 8090)) }
        resolveServices()
        val result = discoverTorrServe(manager).firstOrNull()
        assertEquals(listOf("http://10.0.0.2:8090"), result?.addresses)
        verify(manager).stopServiceDiscovery(listener)
    }

    @Test
    fun timeoutStopsDiscoveryEvenWhenResolutionHangs() = runTest {
        discovery { onServiceFound(service("10.0.0.2", 8090)) }
        assertNull(withTimeoutOrNull(500) { discoverTorrServe(manager).firstOrNull() })
        verify(manager).stopServiceDiscovery(listener)
    }

    @Test
    @Config(sdk = [36])
    fun modernAndroidSupportsMultipleAddressesAndHttpsOnly() = runTest {
        val secure = NsdServiceInfo().apply {
            port = 8443
            hostAddresses = listOf("127.0.0.1", "fe80::1", "192.168.1.5", "fd00::1")
                .map(InetAddress::getByName)
            setAttribute("https", "8443")
        }
        discovery { onServiceFound(secure) }
        resolveServices()
        val server = discoverTorrServe(manager).toList().single()
        assertEquals(listOf("https://192.168.1.5:8443", "https://[fd00::1]:8443"), server.addresses)
        verify(manager).stopServiceDiscovery(listener)
    }

    @Test
    fun filtersUnverifiedAndDuplicateEndpointsWithoutSendingCredentials() = runBlocking {
        MockWebServer().use { good ->
            MockWebServer().use { bad ->
                good.enqueue(MockResponse().setBody("MatriX.152"))
                val expectedPaths = listOf("/echo", "/settings")
                repeat(expectedPaths.size) { bad.enqueue(MockResponse().setResponseCode(401)) }
                val working = good.url("/").toString().trimEnd('/')
                val rejected = bad.url("/").toString().trimEnd('/')
                val client = TorrentServerClient(OkHttpClient())
                val service = DiscoveredServer(listOf(rejected, working))
                val found = flowOf(service, service).workingServers(client)
                assertEquals(listOf(working), found)
                assertEquals(1, good.requestCount)
                assertNull(good.takeRequest().getHeader("Authorization"))
                assertEquals(expectedPaths.size, bad.requestCount)
                for (path in expectedPaths) {
                    val request = bad.takeRequest()
                    assertEquals(path, request.path)
                    assertNull(request.getHeader("Authorization"))
                }
            }
        }
    }

    @Test
    fun unavailableNsdDoesNotFailStartup() = runTest {
        discovery { throw SecurityException() }
        assertNull(discoverTorrServe(manager).firstOrNull())
    }
}
