package com.kraat.lostfilmnewtv.platform.torrserve

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.data.network.OkHttpLostFilmHttpClient
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TorrServeTorrentDownloaderTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun returnsNonHttpsLinksWithoutDownloading() {
        val client = OkHttpClient.Builder()
            .addInterceptor { error("Unexpected download") }
            .build()
        val downloader = TorrServeTorrentDownloader(client) { BASE_URL }

        for (url in listOf("magnet:?xt=urn:btih:123", "http://example.test/release.torrent")) {
            assertEquals(url, runBlocking { downloader.prepare(context, url) })
        }
    }

    @Test
    fun downloadsTorrentAndReturnsReadableContentUri() {
        val downloader = downloader(TORRENT_BODY, "application/x-bittorrent") { request ->
            assertEquals(TORRENT_URL, request.url.toString())
            assertEquals(OkHttpLostFilmHttpClient.USER_AGENT_PUBLIC, request.header("User-Agent"))
            assertEquals(
                "application/x-bittorrent,application/octet-stream,*/*",
                request.header("Accept"),
            )
            assertEquals("$BASE_URL/", request.header("Referer"))
            assertEquals("no-cache", request.header("Cache-Control"))
        }

        assertSavedTorrent(downloader, TORRENT_BODY)

        val genericBody = "d4:infod4:name1:zee"
        assertSavedTorrent(downloader(genericBody, "application/octet-stream"), genericBody)
    }

    @Test
    fun rejectsHttpErrorWithoutCachingResponse() {
        assertRejected(downloader(TORRENT_BODY, "application/x-bittorrent", code = 403), "HTTP 403")
    }

    @Test
    fun rejectsEmptyBodyEvenWithTorrentMimeType() {
        assertRejected(downloader("", "application/x-bittorrent"), "Response is not a torrent file")
    }

    @Test
    fun rejectsHtmlEvenWhenBodyStartsLikeBencode() {
        val downloader = downloader("denied<html></html>", "text/html")
        assertRejected(downloader, "Response is not a torrent file")
    }

    private fun assertSavedTorrent(downloader: TorrServeTorrentDownloader, expectedBody: String) {
        val uri = Uri.parse(checkNotNull(runBlocking { downloader.prepare(context, TORRENT_URL) }))

        assertEquals("content", uri.scheme)
        assertEquals("${context.packageName}.fileprovider", uri.authority)
        assertEquals("torrents", uri.pathSegments.first())
        val stream = checkNotNull(context.contentResolver.openInputStream(uri))
        val bytes = stream.use { it.readBytes() }
        assertArrayEquals(expectedBody.toByteArray(), bytes)
    }

    private fun assertRejected(downloader: TorrServeTorrentDownloader, message: String) {
        val failure = assertThrows(IOException::class.java) {
            runBlocking { downloader.prepare(context, TORRENT_URL) }
        }

        assertEquals(message, failure.message)
        assertFalse(File(context.cacheDir, "torrents").exists())
    }

    private fun downloader(
        body: String,
        contentType: String,
        code: Int = 200,
        checkRequest: (Request) -> Unit = {},
    ): TorrServeTorrentDownloader {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                checkRequest(request)
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("Test response")
                    .body(body.toResponseBody(contentType.toMediaType()))
                    .build()
            }
            .build()
        return TorrServeTorrentDownloader(client) { BASE_URL }
    }

    private companion object {
        const val BASE_URL = "https://lostfilm.example"
        const val TORRENT_URL = "https://downloads.example/release.torrent"
        const val TORRENT_BODY = "d4:infodee"
    }
}
