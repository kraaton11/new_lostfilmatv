package com.kraat.lostfilmnewtv.data.auth

import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.AppStrings
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PhoneLoginServerTest {
    private val strings = AppStrings(ApplicationProvider.getApplicationContext())

    @Test
    fun qrTokenIsOnlyInFragmentAndProtectedEndpointsRequireItInTheBody() {
        val captcha = byteArrayOf(0xff.toByte(), 0xd8.toByte())
        val server = PhoneLoginServer(
            strings = strings,
            login = { email, password, _ ->
                assertEquals("tv@example.test", email)
                assertEquals("p&ss", password)
                PasswordLoginResult.Authenticated
            },
            captcha = { captcha },
            lanAddress = { "127.0.0.1" },
        )
        val http = OkHttpClient()
        try {
            val staleToken = server.start().toHttpUrl().fragment?.removePrefix("t=")
            val qrUrl = server.start().toHttpUrl()
            assertNull(qrUrl.query)
            val token = checkNotNull(qrUrl.fragment).removePrefix("t=")
            assertTrue(token.matches(Regex("[a-f0-9]{32}")))

            http.newCall(Request.Builder().url(qrUrl).build()).execute().use {
                assertEquals(200, it.code)
                val policy = checkNotNull(it.header("Content-Security-Policy"))
                assertTrue(policy.contains("frame-ancestors 'none'"))
                assertTrue(policy.contains("connect-src 'self'"))
                val html = it.body!!.string()
                assertTrue(html.contains("Вход в LostFilm"))
                assertTrue(html.contains("Готово! Вернитесь к телевизору."))
                assertTrue(html.contains("Пароль передаётся на телевизор по HTTP."))
                assertTrue(!html.contains("{{"))
                assertTrue(!html.contains(token))
            }

            val captchaUrl = qrUrl.resolve("/captcha")!!
            val loginUrl = qrUrl.resolve("/login")!!
            val tokenInQuery = captchaUrl.newBuilder().addQueryParameter("t", token).build()
            val unexpectedBody = FormBody.Builder().add("unused", "ignored").build()
            http.newCall(
                Request.Builder().url(tokenInQuery).post(unexpectedBody).build(),
            ).execute().use {
                assertEquals(401, it.code)
            }

            val stale = FormBody.Builder().add("t", checkNotNull(staleToken)).build()
            http.newCall(Request.Builder().url(captchaUrl).post(stale).build()).execute().use {
                assertEquals(401, it.code)
            }

            val current = FormBody.Builder().add("t", token).build()
            http.newCall(Request.Builder().url(captchaUrl).post(current).build()).execute().use {
                val bytes = it.body!!.bytes()
                assertEquals(bytes.decodeToString(), 200, it.code)
                assertArrayEquals(captcha, bytes)
            }

            val oversized = FormBody.Builder().add("t", token).add("pass", "a".repeat(4096)).build()
            http.newCall(Request.Builder().url(loginUrl).post(oversized).build()).execute().use {
                assertEquals(400, it.code)
            }

            val login = FormBody.Builder()
                .add("t", token)
                .add("mail", "tv@example.test")
                .add("pass", "p&ss")
                .build()
            http.newCall(Request.Builder().url(loginUrl).post(login).build()).execute().use {
                assertEquals(200, it.code)
                assertEquals("""{"status":"ok"}""", it.body!!.string())
            }
            http.newCall(Request.Builder().url(loginUrl).post(login).build()).execute().use {
                assertEquals(401, it.code)
            }
            http.newCall(Request.Builder().url(captchaUrl).post(current).build()).execute().use {
                assertEquals(401, it.code)
            }
        } finally {
            server.stop()
        }
    }

    @Test
    fun sessionLimitsAttemptsAndExpires() {
        val now = java.util.concurrent.atomic.AtomicLong(0L)
        val calls = java.util.concurrent.atomic.AtomicInteger()
        val server = PhoneLoginServer(
            strings = strings,
            login = { _, _, _ ->
                calls.incrementAndGet()
                PasswordLoginResult.InvalidCredentials
            },
            captcha = { byteArrayOf() },
            lanAddress = { "127.0.0.1" },
            clock = now::get,
        )
        try {
            val url = server.start().toHttpUrl()
            val form = FormBody.Builder()
                .add("t", checkNotNull(url.fragment).removePrefix("t="))
                .add("mail", "tv@example.test")
                .add("pass", "fixture")
                .build()
            val request = Request.Builder().url(
                checkNotNull(url.resolve("/login")),
            ).post(form).build()
            val http = OkHttpClient()
            repeat(15) {
                http.newCall(request).execute().use { assertEquals(200, it.code) }
            }
            http.newCall(request).execute().use { assertEquals(403, it.code) }
            assertEquals(15, calls.get())
            now.set(PhoneLoginServer.LOGIN_TTL_MS + 1)
            http.newCall(request).execute().use { assertEquals(410, it.code) }
            assertEquals(15, calls.get())
        } finally {
            server.stop()
        }
    }
}
