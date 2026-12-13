package com.kraat.lostfilmnewtv.data.network

import java.io.IOException
import java.net.InetAddress
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BoundedResponseTest {
    @Test
    fun acceptsExactLimitAndPreservesOkHttpDecoding() {
        val bytes = ByteArray(RESPONSE_LIMIT.toInt())
        assertEquals(bytes.size, bytes.toResponseBody().requireBounded().bytes().size)
        assertEquals("text", "\uFEFFtext".toResponseBody().requireBounded().string())
    }

    @Test
    fun rejectsOversizedBodyEvenWithoutTrustworthyContentLength() {
        val bytes = ByteArray(RESPONSE_LIMIT.toInt() + 1)
        for (size in listOf(-1L, 1L, bytes.size.toLong())) {
            Buffer().write(bytes).asResponseBody(contentLength = size).use { body ->
                assertThrows(IOException::class.java) { body.requireBounded() }
            }
        }
    }

    @Test
    fun localServersAllowUniqueLocalIpv6WithoutBroadeningInboundAccess() {
        for (ip in listOf("127.0.0.1", "192.168.1.2", "169.254.1.2", "::1", "fe80::1")) {
            assertTrue(LanAddressPolicy.acceptsServer(InetAddress.getByName(ip)))
        }
        for (ip in listOf("fc00::1", "fdff::1")) {
            assertTrue(LanAddressPolicy.acceptsServer(InetAddress.getByName(ip)))
            assertFalse(LanAddressPolicy.acceptsPeer(InetAddress.getByName(ip)))
        }
        for (ip in listOf("203.0.113.1", "2001:db8::1", "ff02::1")) {
            assertFalse(LanAddressPolicy.acceptsServer(InetAddress.getByName(ip)))
        }
    }
}
