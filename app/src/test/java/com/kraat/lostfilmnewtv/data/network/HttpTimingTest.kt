package com.kraat.lostfilmnewtv.data.network

import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpTimingTest {
    @Test
    fun logsStatusAndElapsedTimeWithoutRequestOrResponseData() {
        val output = mutableListOf<String>()
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(404).setBody("private-response"))
            val request = Request.Builder()
                .url(server.url("/series/private-name/episode_2/?key=private-query"))
                .header("Authorization", "private-header")
                .build()
            client(output).newCall(request).execute().use { it.body.string() }
        }
        val line = output.single()
        assertTrue(line.contains("episode elapsedMs"))
        assertTrue(line.contains("http404="))
        assertTrue(line.contains("end="))
        assertFalse(line.contains("private"))
        assertFalse(line.contains("localhost"))
    }

    @Test
    fun failureDoesNotExposeTheExceptionMessage() {
        val output = mutableListOf<String>()
        val client = client(output).newBuilder()
            .addInterceptor { throw IOException("private-error") }
            .build()
        val request = Request.Builder().url("https://example.org/v_search.php?a=private-id").build()
        assertThrows(IOException::class.java) { client.newCall(request).execute() }
        assertEquals(1, output.size)
        assertTrue(output.single().contains("failed="))
        assertFalse(output.single().contains("private"))
    }

    private fun client(output: MutableList<String>) = OkHttpClient.Builder()
        .eventListenerFactory { HttpTiming { output.add(it) } }
        .build()
}
