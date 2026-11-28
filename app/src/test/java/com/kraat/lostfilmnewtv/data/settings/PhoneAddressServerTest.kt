package com.kraat.lostfilmnewtv.data.settings

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class PhoneAddressServerTest {
    private val client = OkHttpClient()

    @Test
    fun receivesOneAddressOnlyFromTheCurrentForm() = runBlocking {
        val qr = CompletableDeferred<HttpUrl>()
        val receiver = PhoneAddressServer(lanAddress = { "127.0.0.1" })
        val result = async(Dispatchers.IO) {
            receiver.receive({ it.takeIf { value -> value.contains(':') } }) { qr.complete(it.toHttpUrl()) }
        }
        try {
            val url = qr.await()
            client.newCall(Request.Builder().url(url).build()).execute().use {
                assertEquals(200, it.code)
                assertEquals("no-store", it.header("Cache-Control"))
                assertTrue(it.body!!.string().contains("Адрес TorrServe"))
            }
            assertEquals(401, submit(url, "nas.local:8090", "wrong"))
            assertEquals(400, submit(url, "invalid", url.queryParameter("t")!!))
            assertEquals(200, submit(url, "nas.local:8090", url.queryParameter("t")!!))
            assertEquals("nas.local:8090", result.await())
        } finally {
            result.cancelAndJoin()
        }
    }

    @Test
    fun cancellingSessionStopsListening(): Unit = runBlocking {
        val qr = CompletableDeferred<HttpUrl>()
        val result = async(Dispatchers.IO) {
            PhoneAddressServer(lanAddress = { "127.0.0.1" }).receive({ it }) { qr.complete(it.toHttpUrl()) }
        }
        val url = qr.await()
        result.cancelAndJoin()
        val request = Request.Builder().url(url).build()
        org.junit.Assert.assertThrows(IOException::class.java) { client.newCall(request).execute().close() }
    }

    private fun submit(url: HttpUrl, address: String, token: String): Int {
        val form = FormBody.Builder().add("t", token).add("address", address).build()
        val request = Request.Builder().url(url.resolve("/address")!!).post(form).build()
        return client.newCall(request).execute().use { it.code }
    }
}
