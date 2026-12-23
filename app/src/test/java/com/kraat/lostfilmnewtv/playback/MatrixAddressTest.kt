package com.kraat.lostfilmnewtv.playback

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.ActivityResult
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.platform.torrserve.TorrentServerClient
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MatrixAddressTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val name = "matrix_address_${System.nanoTime()}"
    private val store = PlaybackPreferencesStore(context, name)
    private val client = TorrentServerClient(OkHttpClient())
    private val path = "/stream/video.mkv?link=${"a".repeat(40)}&index=1&play"

    private fun result(url: String, code: Int = Activity.RESULT_OK) =
        ActivityResult(code, Intent(Intent.ACTION_VIEW, Uri.parse(url)))

    @Test
    fun extractsOnlyOriginOfValidMatrixStream() {
        val remote = "https://media.example.org:9443"
        assertEquals(remote, matrixStreamOrigin(result(remote + path)))
        assertNull(matrixStreamOrigin(result("https://user@media.example.org$path")))
        assertNull(matrixStreamOrigin(result("content://media$path")))
        assertNull(matrixStreamOrigin(result("$remote/echo")))
        assertNull(matrixStreamOrigin(result("$remote/stream/file?link=invalid&index=1")))
        assertNull(matrixStreamOrigin(result(remote + path, Activity.RESULT_CANCELED)))
        assertNull(matrixStreamOrigin(ActivityResult(Activity.RESULT_OK, null)))
    }

    @Test
    fun retriesAfterEmptyResultAndInvalidServerThenPersistsVerifiedAddress() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val base = server.url("/").toString().trimEnd('/')
            val stream = result(base + path)
            val empty = ActivityResult(Activity.RESULT_CANCELED, null)
            assertFalse(learnMatrixAddress(empty, store, client))
            assertEquals(0, server.requestCount)
            server.enqueue(MockResponse().setBody("not MatriX"))
            server.enqueue(MockResponse().setResponseCode(404))
            assertFalse(learnMatrixAddress(stream, store, client))
            assertTrue(store.needsMatrixAddress())
            assertEquals("/echo", server.takeRequest().path)
            assertEquals("/settings", server.takeRequest().path)
            server.enqueue(MockResponse().setBody("MatriX.152"))
            assertTrue(learnMatrixAddress(stream, store, client))
            assertNull(server.takeRequest().getHeader("Authorization"))
            val restored = PlaybackPreferencesStore(context, name)
            restored.awaitInitialRead()
            assertEquals(base, restored.readTorrServeBaseUrl())
            assertFalse(restored.needsMatrixAddress())
            assertFalse(learnMatrixAddress(stream, restored, client))
            assertEquals(3, server.requestCount)
        }
    }

    @Test
    fun lateResultCannotReplaceExplicitDefaultOrSilo() = runBlocking {
        assertTrue(store.needsMatrixAddress())
        store.writeTorrServeBaseUrl(DEFAULT_TORRSERVE_BASE_URL)
        assertFalse(store.needsMatrixAddress())
        assertFalse(store.saveMatrixAddressIfUnset("https://other.example"))
        assertEquals(DEFAULT_TORRSERVE_BASE_URL, store.readTorrServeBaseUrl())
        store.resetTorrServeBaseUrl().getOrThrow()
        assertTrue(store.needsMatrixAddress())
        store.writeSiloServerBaseUrl("http://silo.local").getOrThrow()
        assertFalse(store.needsMatrixAddress())
        assertFalse(store.saveMatrixAddressIfUnset("https://other.example"))
        assertEquals("http://silo.local", store.readTorrServeBaseUrl())
    }
}
