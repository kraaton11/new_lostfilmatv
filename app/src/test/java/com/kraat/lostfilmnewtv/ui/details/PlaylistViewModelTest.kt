package com.kraat.lostfilmnewtv.ui.details

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import androidx.activity.result.ActivityResult
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeActionHandler
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClient
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeLinkBuilder
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeOpenResult
import com.kraat.lostfilmnewtv.platform.torrserve.TorrentServerClient
import com.kraat.lostfilmnewtv.playback.MatrixStream
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import com.kraat.lostfilmnewtv.playback.ViewingProgress
import com.kraat.lostfilmnewtv.playback.WatchedMarkingMode
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlaylistViewModelTest {
    @Test
    fun rejectedFirstTorrentEndsAttemptInsteadOfRequestingOrdinaryPlayback() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("MatriX.153"))
            server.enqueue(MockResponse().setResponseCode(400))
            val result = open(server) { error("Unexpected player launch") }
            assertEquals(2, server.requestCount)
            assertEquals(TorrServeOpenResult.PreparationError(400), result)
            assertEquals("/echo", server.takeRequest().path)
            assertEquals("/torrents", server.takeRequest().path)
        }
    }

    @Test
    fun failedPlayerLaunchEndsAttemptAfterStreamPreparation() = runBlocking {
        MockWebServer().use { server ->
            server.dispatcher = matrixResponses()
            var attempted = false
            val result = open(server) {
                attempted = true
                throw ActivityNotFoundException()
            }
            assertTrue(attempted)
            assertEquals(TorrServeOpenResult.LaunchError, result)
        }
    }

    @Test
    fun confirmedVimuReturnMarksOpenedEpisodeOnce() = runBlocking {
        MockWebServer().use { server ->
            server.dispatcher = matrixResponses()
            val marks = mutableListOf<Pair<String, String>>()
            lateinit var player: PlaylistViewModel
            val result = open(
                server,
                episode = true,
                mark = { url, id -> marks.add(url to id) },
                capture = { player = it },
            ) {}
            assertEquals(TorrServeOpenResult.Success, result)
            repeat(2) {
                player.returned(ActivityResult(1, Intent().putExtra("duration", 100000))) {
                    error("ViMu")
                }
            }
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertEquals(listOf("/series/example/season_1/episode_2/" to "123"), marks)
        }
    }

    private fun matrixResponses() = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse =
            when (request.requestUrl?.encodedPath) {
                "/echo" -> MockResponse().setBody("MatriX.153")
                "/torrents" -> MockResponse().setBody("""{"hash":"${"a".repeat(40)}"}""")
                "/stream" -> MockResponse().setResponseCode(206).setBody("video")
                else -> MockResponse().setResponseCode(404)
            }
    }

    private suspend fun open(
        server: MockWebServer,
        episode: Boolean = false,
        mark: suspend (String, String) -> Unit = { _, _ -> },
        capture: (PlaylistViewModel) -> Unit = {},
        launch: (Intent) -> Unit,
    ): TorrServeOpenResult? {
        val context = ApplicationProvider.getApplicationContext<Context>()
        registerPlayer(context)
        val http = OkHttpClient()
        val matrix = TorrentServerClient(http)
        val repository = mock(LostFilmRepository::class.java)
        val prefs = mock(PlaybackPreferencesStore::class.java)
        val url = "https://example.org/video.torrent"
        val handler = mock(TorrServeActionHandler::class.java)
        `when`(handler.serverLink(TorrServeClient.MATRIX, url)).thenReturn(url)
        val sources = PlaylistSources(
            repository,
            handler,
            TorrServeLinkBuilder(),
            matrix,
            MatrixStream(http),
            LostFilmBaseUrl(),
        )
        val model = PlaylistViewModel(
            context,
            prefs,
            repository,
            matrix,
            sources,
            mock(ViewingProgress::class.java),
        )
        val request = PlaybackRequest(
            ReleaseDetails(
                detailsUrl = if (episode) {
                    "/series/example/season_1/episode_2/"
                } else {
                    "/movies/example"
                },
                kind = if (episode) ReleaseKind.SERIES else ReleaseKind.MOVIE,
                playEpisodeId = if (episode) "123" else null,
                titleRu = "Фильм",
                seasonNumber = null,
                episodeNumber = null,
                releaseDateRu = "",
                posterUrl = "",
                fetchedAt = 0,
            ),
            url,
            PlaybackQualityPreference.Q1080,
            0,
            false,
        )
        `when`(prefs.readTorrServeBaseUrl()).thenReturn(server.url("/").toString())
        capture(model)
        `when`(prefs.readWatchedMarkingMode()).thenReturn(WatchedMarkingMode.AUTO)
        return model.open(request, {}, mark, launch)
    }

    private fun registerPlayer(context: Context) {
        val player = "net.gtvbox.videoplayer"
        val video = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse("http://127.0.0.1/stream"), "video/*")
        val playlist = Intent(Intent.ACTION_VIEW).setPackage(player)
            .setDataAndType(Uri.parse("http://127.0.0.1/"), "application/vnd.gtvbox.filelist")
        for (intent in listOf(video, playlist)) {
            val resolved = ResolveInfo().apply {
                activityInfo = ActivityInfo().apply {
                    packageName = player
                    name = "Player"
                }
            }
            shadowOf(context.packageManager).addResolveInfoForIntent(intent, resolved)
            assertEquals(player, intent.resolveActivity(context.packageManager)?.packageName)
        }
    }
}
