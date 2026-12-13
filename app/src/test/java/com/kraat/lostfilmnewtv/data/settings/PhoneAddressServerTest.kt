package com.kraat.lostfilmnewtv.data.settings

import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.AppStrings
import java.io.IOException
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PhoneAddressServerTest {
    private val strings = AppStrings(ApplicationProvider.getApplicationContext())

    private val client = OkHttpClient()

    @Test
    fun receivesOneAddressOnlyFromTheCurrentForm() = runBlocking {
        val qr = CompletableDeferred<HttpUrl>()
        val receiver = PhoneAddressServer(strings, lanAddress = { "127.0.0.1" })
        val result = async(Dispatchers.IO) {
            receiver.receive({
                it.takeIf { value -> value.contains(':') }
            }) { qr.complete(it.toHttpUrl()) }
        }
        try {
            val url = qr.await()
            assertNull(url.query)
            val token = checkNotNull(url.fragment).removePrefix("t=")
            client.newCall(Request.Builder().url(url).build()).execute().use {
                assertEquals(200, it.code)
                assertEquals("no-store", it.header("Cache-Control"))
                val html = it.body!!.string()
                assertTrue(html.contains("Адрес TorrServe"))
                assertFalse(html.contains(token))
                assertTrue(html.contains("/form.js"))
            }
            assertEquals(401, submit(url, "nas.local:8090", "wrong"))
            val queryOnly = url.resolve(
                "/address",
            )!!.newBuilder().addQueryParameter("t", token).build()
            val queryRequest = Request.Builder().url(queryOnly)
                .post(FormBody.Builder().add("address", "nas.local:8090").build()).build()
            client.newCall(queryRequest).execute().use { assertEquals(401, it.code) }
            assertEquals(400, submit(url, "invalid", token))
            assertEquals(200, submit(url, "nas.local:8090", token))
            assertEquals("nas.local:8090", result.await())
        } finally {
            result.cancelAndJoin()
        }
    }

    @Test
    fun cancellingSessionStopsListening(): Unit = runBlocking {
        val qr = CompletableDeferred<HttpUrl>()
        val result = async(Dispatchers.IO) {
            PhoneAddressServer(strings, lanAddress = {
                "127.0.0.1"
            }).receive({ it }) { qr.complete(it.toHttpUrl()) }
        }
        val url = qr.await()
        result.cancelAndJoin()
        val request = Request.Builder().url(url).build()
        org.junit.Assert.assertThrows(IOException::class.java) {
            client.newCall(request).execute().close()
        }
    }

    private fun submit(url: HttpUrl, address: String, token: String): Int {
        val form = FormBody.Builder().add("t", token).add("address", address).build()
        val request = Request.Builder().url(url.resolve("/address")!!).post(form).build()
        return client.newCall(request).execute().use { it.code }
    }
}
