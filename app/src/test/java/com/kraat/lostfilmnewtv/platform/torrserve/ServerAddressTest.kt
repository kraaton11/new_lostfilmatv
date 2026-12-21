package com.kraat.lostfilmnewtv.platform.torrserve

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerAddressTest {
    @Test
    fun localAddressesDefaultToHttpWithoutWarning() {
        val hosts = listOf(
            "localhost", "nas.local", "nas.home.arpa", "127.0.0.1", "192.168.2.244",
            "10.1.2.3", "172.16.0.1", "172.31.255.254", "169.254.2.3",
            "[::1]", "[fd12::1]", "[fe80::1]",
        )
        for (host in hosts) {
            val expected = ServerAddress("http://$host:8090", false)
            assertEquals(host, expected, parseServerAddress("$host:8090"))
            assertEquals(host, expected, parseServerAddress("http://$host:8090"))
        }
        assertEquals("http://localhost:443", normalizeServerBaseUrl("localhost:443"))
    }

    @Test
    fun remoteHostsDefaultToHttpsAndAllowExplicitHttpWithWarning() {
        val hosts = listOf(
            "example.com",
            "203.0.113.10",
            "172.15.0.1",
            "172.32.0.1",
            "localhost.example.com",
            "nas.local.example.org",
            "[2001:db8::1]",
        )
        for (host in hosts) {
            val secure = ServerAddress("https://$host:8090", false)
            assertEquals(host, secure, parseServerAddress(" $host:8090/ "))
            assertEquals(host, secure, parseServerAddress(secure.baseUrl))
            val cleartext = ServerAddress("http://$host:8090", true)
            assertEquals(host, cleartext, parseServerAddress(cleartext.baseUrl))
        }
    }

    @Test
    fun addressPreviewOmitsSecretsAndRejectsMalformedInput() {
        assertEquals(
            ServerAddress("http://example.org", true),
            parseServerAddress("HTTP://name:test@example.org/path?q=value#fragment"),
        )
        for (raw in listOf("", " ", "http://", "ftp://example.org", "http://[::")) {
            assertNull(raw, parseServerAddress(raw))
        }
    }
}
