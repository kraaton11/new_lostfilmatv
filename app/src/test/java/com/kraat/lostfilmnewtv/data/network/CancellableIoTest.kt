package com.kraat.lostfilmnewtv.data.network

import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CancellableIoTest {
    @Test
    fun cancellationInterruptsBlockedResponse() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            val call = OkHttpClient().newCall(Request.Builder().url(server.url("/")).build())
            val job = launch(Dispatchers.IO) { call.readCancellable { it.body?.string() } }
            checkNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            withTimeout(2000) { job.cancelAndJoin() }
            assertTrue(call.isCanceled())
        }
    }

    @Test
    fun cancellationClosesSocketDuringRead() = runBlocking {
        ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5000
            val job = launch(Dispatchers.IO) {
                Socket("127.0.0.1", server.localPort).useCancellable {
                    it.soTimeout = 5000
                    it.getInputStream().read()
                }
            }
            server.accept().use { peer ->
                peer.soTimeout = 2000
                withTimeout(2000) { job.cancelAndJoin() }
                assertEquals(-1, peer.getInputStream().read())
            }
        }
    }
}
