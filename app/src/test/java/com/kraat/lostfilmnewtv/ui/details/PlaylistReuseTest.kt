package com.kraat.lostfilmnewtv.ui.details

import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.SeriesGuide
import com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.platform.torrserve.ServerEndpoint
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeActionHandler
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClient
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeLinkBuilder
import com.kraat.lostfilmnewtv.platform.torrserve.TorrentServerClient
import com.kraat.lostfilmnewtv.playback.MatrixStream
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions

class PlaylistReuseTest {
    @Test
    fun readyEpisodeSkipsRepositoryAndAddButMissingTorrentFallsBack() = runBlocking {
        val repository = mock(LostFilmRepository::class.java)
        val http = OkHttpClient()
        val sources = PlaylistSources(
            repository,
            mock(TorrServeActionHandler::class.java),
            mock(TorrServeLinkBuilder::class.java),
            TorrentServerClient(http) { false },
            MatrixStream(http),
            mock(LostFilmBaseUrl::class.java),
        )
        val item = SeriesGuideEpisode("2/6", null, 2, 6, "Погоня", "", false)
        val guide = SeriesGuide("Сериал", "", null, emptyList())
        val episode = PlaylistEpisode(item, PlaylistMetadata(guide, item))
        val hash = "a".repeat(40)
        val details = mock(ReleaseDetails::class.java)
        episode.preloaded = PreloadedEpisode(details, hash)
        val quality = PlaybackQualityPreference.Q1080
        MockWebServer().use { server ->
            val base = server.url("/").toString().trimEnd('/')
            val endpoint = ServerEndpoint(base, TorrServeClient.MATRIX)
            val status = """{"hash":"$hash","stat_string":"Torrent working",
                "preload_size":32,"preloaded_bytes":32}"""
            server.enqueue(MockResponse().setBody(status))
            var loaded: ReleaseDetails? = null
            val response = sources.prepareNext(episode, quality, endpoint, null) { release, id ->
                loaded = release
                assertEquals(hash, id)
            }
            val output = ByteArrayOutputStream()
            requireNotNull(response)(output, null, false)
            assertTrue(output.toString().contains("Location: $base/stream?link=$hash&index=1&play"))
            assertSame(details, loaded)
            verifyNoInteractions(repository)
            assertEquals(1, server.requestCount)
            server.enqueue(MockResponse().setResponseCode(404))
            sources.prepareNext(episode, quality, endpoint, null) { _, _ ->
                error("Unexpected hit")
            }
            verify(repository).loadDetails(item.detailsUrl)
            Unit
        }
    }
}
