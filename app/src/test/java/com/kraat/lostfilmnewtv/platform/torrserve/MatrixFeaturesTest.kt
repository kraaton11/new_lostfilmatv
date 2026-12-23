package com.kraat.lostfilmnewtv.platform.torrserve

import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MatrixFeaturesTest {
    private val http = OkHttpClient()

    @Test
    fun speedRequiresCompleteTestFile() = runBlocking {
        MockWebServer().use { server ->
            val base = server.url("/").toString().trimEnd('/')
            val endpoint = ServerEndpoint(base, TorrServeClient.MATRIX)
            server.enqueue(MockResponse().setBody(Buffer().write(ByteArray(8 * 1024 * 1024))))
            assertTrue(http.measureDownload(endpoint) > 0)
            assertEquals("/download/8", server.takeRequest().path)
            server.enqueue(MockResponse().setBody("error"))
            val error = runCatching { http.measureDownload(endpoint) }.exceptionOrNull()
            assertTrue(error is IOException)
        }
    }
}
