package com.kraat.lostfilmnewtv

import android.security.NetworkSecurityPolicy
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClient
import com.kraat.lostfilmnewtv.ui.settings.OkHttpTorrServeEndpointChecker
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test

class MatrixLanTest {
    @Test
    fun matrixEchoOnLanWithCleartextDisabled() = runBlocking {
        val address = NetworkInterface.getNetworkInterfaces().toList()
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
        assumeNotNull(address)
        val host = requireNotNull(address).hostAddress
        assertFalse(NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted(host))
        ServerSocket(0, 2, address).use { server ->
            server.soTimeout = 5000
            val responses = async(Dispatchers.IO) {
                val paths = listOf("/api/system/ping" to "404 Missing", "/echo" to "200 OK")
                for ((path, status) in paths) {
                    server.accept().use { socket ->
                        socket.soTimeout = 2000
                        val reader = socket.getInputStream().bufferedReader()
                        assertEquals("GET $path", reader.readLine().substringBefore(" HTTP/"))
                        while (!reader.readLine().isNullOrEmpty()) Unit
                        val body = if (path == "/echo") "MatriX.152" else ""
                        val reply = "HTTP/1.1 $status\r\nConnection: close\r\n\r\n$body"
                        socket.getOutputStream().write(reply.encodeToByteArray())
                    }
                }
            }
            val checker = OkHttpTorrServeEndpointChecker(OkHttpClient(), { true })
            val result = checker.check("http://$host:${server.localPort}")
            responses.await()
            assertEquals(TorrServeClient.MATRIX, result.client)
            assertTrue(result.isEndpointReachable)
        }
    }
}
