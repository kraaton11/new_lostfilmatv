package com.kraat.lostfilmnewtv.ui.details

import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.platform.torrserve.ServerEndpoint
import com.kraat.lostfilmnewtv.platform.torrserve.StreamProgress
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClient
import com.kraat.lostfilmnewtv.platform.torrserve.TorrentFile
import com.kraat.lostfilmnewtv.platform.torrserve.TorrentServerClient
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

class PlaylistMediaTest {
    private val server = MockWebServer()
    private val client = TorrentServerClient(OkHttpClient())
    private val prefs = mock(PlaybackPreferencesStore::class.java)
    private val endpoint = ServerEndpoint(
        server.url("/").toString().dropLast(1),
        TorrServeClient.MATRIX,
    )
    private val file = TorrentFile("abc", 2)

    @After
    fun closeServer() = server.close()

    private fun session(start: Int, restart: Boolean) = PlaylistMedia(
        client,
        endpoint,
        prefs,
        PlaybackRequest(
            mock(ReleaseDetails::class.java),
            "",
            PlaybackQualityPreference.Q720,
            start,
            restart,
        ),
    )

    @Test
    fun stalledProbeDoesNotBlockResumeOrNextEpisode() = runBlocking {
        val waiting = CountDownLatch(1)
        val release = CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/ffp/status" -> MockResponse().setBody("""{"available":true}""")
                "/ffp/abc/2" -> {
                    waiting.countDown()
                    release.await(10, TimeUnit.SECONDS)
                    MockResponse().setResponseCode(503)
                }
                else -> MockResponse().setBody("""{"format":{"duration":"60"}}""")
            }
        }
        val media = session(31000, false)
        try {
            media.Item(0).select(file)
            check(waiting.await(5, TimeUnit.SECONDS))
            assertEquals(31000, media.startFrom())
            media.Item(1).select(TorrentFile("def", 1))
            withTimeout(5000L) {
                while (media.duration(1, 0) == 0L) delay(10)
            }
            assertEquals(60000L, media.duration(1, 0))
            assertEquals(0L, media.duration(0, 0))
        } finally {
            release.countDown()
            media.close()
        }
    }

    @Test
    fun slowDownloadAndServerWriteUseTheSelectedEpisode() = runBlocking {
        `when`(prefs.syncPosition).thenReturn(true)
        `when`(prefs.readRememberPosition()).thenReturn(true)
        server.enqueue(MockResponse().setBody("""{"available":true}"""))
        val format = """{"format":{"duration":"4593.728","bit_rate":"8149656"}}"""
        server.enqueue(MockResponse().setBody(format))
        server.enqueue(MockResponse())
        val media = session(0, false)
        try {
            val item = media.Item(1)
            item.select(file)
            withTimeout(5000L) {
                while (media.duration(1, 44000) == 0L) delay(10)
            }
            assertEquals(0L, media.duration(0, 44000))
            val slow = StreamProgress.Stats(peers = 1, bytesPerSecond = 500000L)
            assertEquals(slow, item.report(slow))
            assertEquals(slow, item.report(slow))
            assertEquals(slow.copy(lowSpeed = true), item.report(slow))
            media.save(1, 44000)
            assertEquals(3, server.requestCount)
            assertEquals("/ffp/status", server.takeRequest().path)
            assertEquals("/ffp/abc/2", server.takeRequest().path)
            val write = server.takeRequest()
            assertEquals("/viewed", write.path)
            assertEquals(
                """{"action":"set","hash":"abc","file_index":2,"timecode":44.0}""",
                write.body.readUtf8(),
            )
        } finally {
            media.close()
        }
    }

    @Test
    fun serverResumeIsOptInAndRespectsLocalAndRestart() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.path == "/viewed") {
                    MockResponse().setBody("""[{"hash":"abc","file_index":2,"timecode":50}]""")
                } else {
                    MockResponse().setResponseCode(404)
                }
        }
        `when`(prefs.readRememberPosition()).thenReturn(true)
        suspend fun start(local: Int = 0, restart: Boolean = false): Int {
            val media = session(local, restart)
            return try {
                media.Item(0).select(file)
                media.startFrom()
            } finally {
                media.close()
            }
        }
        assertEquals(0, start())
        `when`(prefs.syncPosition).thenReturn(true)
        assertEquals(45000, start())
        assertEquals(31000, start(31000))
        assertEquals(0, start(restart = true))
        `when`(prefs.readRememberPosition()).thenReturn(false)
        assertEquals(0, start())
    }
}
