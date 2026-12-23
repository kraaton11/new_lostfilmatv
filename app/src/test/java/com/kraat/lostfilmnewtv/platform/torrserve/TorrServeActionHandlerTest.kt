package com.kraat.lostfilmnewtv.platform.torrserve

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class AlwaysNullBuilder : TorrServeSourceBuilder {
    override fun build(rawUrl: String): String? = null
}

private class FakeBuilder(val result: String?) : TorrServeSourceBuilder {
    override fun build(rawUrl: String): String? = result
}

private class FakeAvailabilityChecker(private val available: Boolean) :
    TorrServeAvailabilityChecker {
    override suspend fun isAvailable(): Boolean = available
}

private class FakeClientResolver(private val client: TorrServeClient?) :
    TorrServeClientResolver {
    override suspend fun resolveClient(): TorrServeClient? = client
}

private class FakeClientsResolver(private val clients: List<TorrServeClient>) :
    TorrServeClientResolver {
    override suspend fun resolveClient(): TorrServeClient? = clients.firstOrNull()
    override suspend fun resolveClients(): List<TorrServeClient> = clients
}

private class FakeLauncher(private val success: Boolean) : TorrServeUrlLauncher {
    override suspend fun launch(
        context: Context,
        torrServeUrl: String,
        title: String,
        poster: String,
    ): Boolean = success
}

private class RecordingLauncher(private val videoLaunches: Boolean = true) : TorrServeUrlLauncher {
    var launchedUrl: String? = null
    var launchedClient: TorrServeClient? = null
    var videoUrl: String? = null

    override suspend fun launchVideo(context: Context, url: String, title: String): Boolean {
        videoUrl = url
        return videoLaunches
    }

    override suspend fun launch(
        context: Context,
        torrServeUrl: String,
        title: String,
        poster: String,
    ): Boolean = true

    override suspend fun launch(
        context: Context,
        torrServeUrl: String,
        title: String,
        poster: String,
        client: TorrServeClient,
    ): Boolean {
        launchedUrl = torrServeUrl
        launchedClient = client
        return true
    }
}

private class RecordingDownloader(private val torrentBytes: ByteArray? = null) :
    TorrServeTorrentDownloader(OkHttpClient(), { com.kraat.lostfilmnewtv.data.parser.BASE_URL }) {
    var prepareCalls = 0
    var downloadCalls = 0

    override suspend fun prepare(context: Context, rawUrl: String): String? {
        prepareCalls++
        return "content://com.kraat.lostfilmnewtv.fileprovider/torrents/test.torrent"
    }

    override suspend fun download(rawUrl: String): ByteArray? {
        downloadCalls++
        return torrentBytes
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TorrServeActionHandlerTest {

    @Test
    fun returnsLaunchError_whenBuilderReturnsNull() = runBlocking {
        val builder = AlwaysNullBuilder()
        val probe = FakeAvailabilityChecker(true)
        val launcher = FakeLauncher(true)
        val testDispatcher = Dispatchers.Unconfined

        val handler =
            TorrServeActionHandler(builder, probe, launcher, testDispatcher, testDispatcher)
        val context = Robolectric.buildActivity(android.app.Activity::class.java).get()

        val result = handler.open(context, "http://test.com", "Test Title", "")

        assertEquals(TorrServeOpenResult.LaunchError, result)
    }

    @Test
    fun returnsUnavailable_whenProbeFails() = runBlocking {
        val builder = FakeBuilder("http://torrserve.com/stream")
        val probe = FakeAvailabilityChecker(false)
        val launcher = FakeLauncher(true)
        val testDispatcher = Dispatchers.Unconfined

        val handler =
            TorrServeActionHandler(builder, probe, launcher, testDispatcher, testDispatcher)
        val context = Robolectric.buildActivity(android.app.Activity::class.java).get()

        val result = handler.open(context, "http://test.com", "Test Title", "")

        assertEquals(TorrServeOpenResult.Unavailable, result)
    }

    @Test
    fun returnsSuccess_whenAllStagesPass() = runBlocking {
        val builder = FakeBuilder("http://torrserve.com/stream")
        val probe = FakeAvailabilityChecker(true)
        val launcher = FakeLauncher(true)
        val testDispatcher = Dispatchers.Unconfined

        val handler =
            TorrServeActionHandler(builder, probe, launcher, testDispatcher, testDispatcher)
        val context = Robolectric.buildActivity(android.app.Activity::class.java).get()

        val result = handler.open(context, "http://test.com", "Test Title", "")

        assertEquals(TorrServeOpenResult.Success, result)
    }

    @Test
    fun passesDownloadedTorrentUri_whenMatrixClientIsResolved() = runBlocking {
        val url = "https://www.lostfilm.tv/V/?c=1&s=abc"
        val downloader = RecordingDownloader()
        val launcher = RecordingLauncher()
        val handler = TorrServeActionHandler(
            builder = FakeBuilder(url),
            probe = FakeAvailabilityChecker(true),
            launcher = launcher,
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined,
            torrentDownloader = downloader,
            clientResolver = FakeClientResolver(TorrServeClient.MATRIX),
            serverClient = TorrentServerClient(OkHttpClient()),
            serverBaseUrl = { "" },
        )
        val context = Robolectric.buildActivity(android.app.Activity::class.java).get()

        val result = handler.open(context, "https://www.lostfilm.tv/V/?c=1&s=abc", "Test Title", "")

        assertEquals(TorrServeOpenResult.Success, result)
        assertEquals(1, downloader.prepareCalls)
        assertEquals(TorrServeClient.MATRIX, launcher.launchedClient)
        assertEquals(
            "content://com.kraat.lostfilmnewtv.fileprovider/torrents/test.torrent",
            launcher.launchedUrl,
        )
    }

    @Test
    fun passesMagnetLink_whenSiloClientIsResolved() = runBlocking {
        val url = "https://www.lostfilm.tv/V/?c=1&s=abc"
        val downloader = RecordingDownloader(SampleTorrent.bytes())
        val launcher = RecordingLauncher()
        val handler = TorrServeActionHandler(
            builder = FakeBuilder(url),
            probe = FakeAvailabilityChecker(false),
            launcher = launcher,
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined,
            torrentDownloader = downloader,
            clientResolver = FakeClientResolver(TorrServeClient.SILO),
        )
        val context = Robolectric.buildActivity(android.app.Activity::class.java).get()

        val result = handler.open(context, url, "Test Title", "")

        assertEquals(TorrServeOpenResult.Success, result)
        assertEquals(0, downloader.prepareCalls)
        assertEquals(1, downloader.downloadCalls)
        assertEquals(TorrServeClient.SILO, launcher.launchedClient)
        assertEquals(SampleTorrent.magnet(), launcher.launchedUrl)
    }

    @Test
    fun returnsLaunchErrorWithoutLaunching_whenMagnetCannotBeBuiltForSilo() = runBlocking {
        val url = "https://www.lostfilm.tv/V/?c=1&s=abc"
        val downloader = RecordingDownloader(torrentBytes = null)
        val launcher = RecordingLauncher()
        val handler = TorrServeActionHandler(
            builder = FakeBuilder(url),
            probe = FakeAvailabilityChecker(false),
            launcher = launcher,
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined,
            torrentDownloader = downloader,
            clientResolver = FakeClientResolver(TorrServeClient.SILO),
        )
        val context = Robolectric.buildActivity(android.app.Activity::class.java).get()

        val result = handler.open(context, url, "Test Title", "")

        // SiLO отклоняет https/content:// — исходную ссылку ему не отдаём и не врём про успех.
        assertEquals(TorrServeOpenResult.LaunchError, result)
        assertNull(launcher.launchedUrl)
        assertEquals(1, downloader.downloadCalls)
    }

    @Test
    fun fallsBackToNextClient_whenFirstLaunchFails() = runBlocking {
        val url = "https://www.lostfilm.tv/V/?c=1&s=abc"
        val downloader = RecordingDownloader(SampleTorrent.bytes())
        val launcher = object : TorrServeUrlLauncher {
            val attempts = mutableListOf<TorrServeClient>()

            override suspend fun launch(
                context: Context,
                torrServeUrl: String,
                title: String,
                poster: String,
            ): Boolean = true

            override suspend fun launch(
                context: Context,
                torrServeUrl: String,
                title: String,
                poster: String,
                client: TorrServeClient,
            ): Boolean {
                attempts += client
                return client == TorrServeClient.SILO
            }
        }
        val handler = TorrServeActionHandler(
            builder = FakeBuilder(url),
            probe = FakeAvailabilityChecker(false),
            launcher = launcher,
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined,
            torrentDownloader = downloader,
            clientResolver = FakeClientsResolver(
                listOf(TorrServeClient.MATRIX, TorrServeClient.SILO),
            ),
        )
        val context = Robolectric.buildActivity(android.app.Activity::class.java).get()

        val result = handler.open(context, url, "Test Title", "")

        assertEquals(TorrServeOpenResult.Success, result)
        assertEquals(
            listOf(TorrServeClient.MATRIX, TorrServeClient.SILO),
            launcher.attempts,
        )
    }

    @Test
    fun returnsUnavailable_whenNoClientIsInstalled() = runBlocking {
        val launcher = RecordingLauncher()
        val handler = TorrServeActionHandler(
            builder = FakeBuilder("https://www.lostfilm.tv/V/?c=1&s=abc"),
            probe = FakeAvailabilityChecker(false),
            launcher = launcher,
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined,
            clientResolver = FakeClientResolver(null),
            serverClient = TorrentServerClient(OkHttpClient()),
            serverBaseUrl = { "" },
        )
        val context = Robolectric.buildActivity(android.app.Activity::class.java).get()

        val result = handler.open(context, "https://www.lostfilm.tv/V/?c=1&s=abc", "Test Title", "")

        assertEquals(TorrServeOpenResult.Unavailable, result)
        assertNull(launcher.launchedUrl)
    }

    @Test
    fun configuredServerUsesSiloWhenBothClientsAreInstalled() =
        verifyServerPlayback(TorrServeClient.PREFERRED_ORDER)

    @Test
    fun configuredServerPlaysWithoutAnyTorrentClient() = verifyServerPlayback(emptyList())

    @Test
    fun configuredServerPlaysWithOnlyMatrixInstalled() =
        verifyServerPlayback(listOf(TorrServeClient.MATRIX))

    @Test
    fun acceptedMagnetIsNotAddedAgainWhenVideoLaunchFails() =
        verifyServerPlayback(listOf(TorrServeClient.SILO), videoLaunches = false)

    private fun verifyServerPlayback(
        clients: List<TorrServeClient>,
        videoLaunches: Boolean = true,
    ) = runBlocking {
        MockWebServer().use { server ->
            repeat(2) { server.enqueue(MockResponse().setResponseCode(404)) }
            server.enqueue(MockResponse().setBody("""{"status":"ok"}"""))
            server.enqueue(MockResponse().setBody("""{"hash":"abc"}"""))
            server.start()
            val launcher = RecordingLauncher(videoLaunches)
            val handler = TorrServeActionHandler(
                builder = FakeBuilder("https://example.org/test.torrent"),
                probe = FakeAvailabilityChecker(clients.isNotEmpty()),
                launcher = launcher,
                mainDispatcher = Dispatchers.Unconfined,
                torrentDownloader = RecordingDownloader(SampleTorrent.bytes()),
                clientResolver = FakeClientsResolver(clients),
                serverClient = TorrentServerClient(OkHttpClient()),
                serverBaseUrl = { server.url("/").toString() },
            )
            val context = Robolectric.buildActivity(android.app.Activity::class.java).get()
            val expected = if (videoLaunches) {
                TorrServeOpenResult.Success
            } else {
                TorrServeOpenResult.LaunchError
            }
            assertEquals(expected, handler.open(context, "test", "Title", ""))
            assertNull(launcher.launchedClient)
            assertEquals(server.url("/api/stream/abc/0").toString(), launcher.videoUrl)
            repeat(3) { server.takeRequest() }
            check(server.takeRequest().body.readUtf8().contains("\"link\":\"magnet:?xt="))
        }
    }

    @Test
    fun matrixRetriesRejectedLinkWithTorrentFile() = runBlocking {
        MockWebServer().use { server ->
            val bytes = SampleTorrent.bytes()
            val hash = SampleTorrent.infoHash()
            server.enqueue(MockResponse().setResponseCode(400))
            server.enqueue(MockResponse().setBody("""{"hash":"$hash"}"""))
            val downloader = RecordingDownloader(bytes)
            val client = TorrentServerClient(OkHttpClient(), downloader = downloader)
            val endpoint = ServerEndpoint(
                server.url("/").toString().trimEnd('/'),
                TorrServeClient.MATRIX,
            )
            val stream = client.addTorrentAndGetStreamUrl(
                endpoint,
                "https://example.org/test.torrent",
                "Title",
                "",
            )
            assertEquals(server.url("/stream?link=$hash&index=1&play").toString(), stream)
            assertEquals("/torrents", server.takeRequest().path)
            val upload = server.takeRequest()
            assertEquals("/torrent/upload", upload.path)
            assertTrue(upload.getHeader("Content-Type")!!.startsWith("multipart/form-data"))
            assertTrue(upload.body.indexOf(okio.ByteString.of(*bytes)) >= 0)
            assertTrue(upload.body.readUtf8().contains("name=\"save\""))
        }
    }

    @Test
    fun matrixPreloadUploadOmitsSaveAndRejectsUnrelatedHash() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(400))
            server.enqueue(MockResponse().setBody("""{"hash":"${"a".repeat(40)}"}"""))
            val downloader = RecordingDownloader(SampleTorrent.bytes())
            val client = TorrentServerClient(OkHttpClient(), downloader = downloader)
            val endpoint = ServerEndpoint(
                server.url("/").toString().trimEnd('/'),
                TorrServeClient.MATRIX,
            )
            assertNull(client.preloadNext(endpoint, "https://example.org/test.torrent", "", ""))
            assertEquals("/torrents", server.takeRequest().path)
            val upload = server.takeRequest()
            assertEquals("/torrent/upload", upload.path)
            assertTrue(!upload.body.readUtf8().contains("name=\"save\""))
        }
    }

    @Test
    fun matrixStreamsDirectlyWithoutInstalledClient() = runBlocking {
        val auth = okhttp3.Credentials.basic("viewer", "test-password")
        MockWebServer().use { server ->
            val hash = "a".repeat(40)
            server.enqueue(MockResponse().setBody("MatriX.152"))
            server.enqueue(MockResponse().setBody("""{"hash":"$hash"}"""))
            val url = "https://example.org/test.torrent?a=1&b=x%2By"
            val downloader = RecordingDownloader()
            val launcher = RecordingLauncher()
            val handler = TorrServeActionHandler(
                builder = FakeBuilder(url),
                probe = FakeAvailabilityChecker(false),
                launcher = launcher,
                mainDispatcher = Dispatchers.Unconfined,
                torrentDownloader = downloader,
                serverClient = TorrentServerClient(OkHttpClient()),
                matrixAuthorization = { auth },
                serverBaseUrl = { server.url("/").toString() },
            )
            val context = Robolectric.buildActivity(android.app.Activity::class.java).get()
            assertEquals(TorrServeOpenResult.Success, handler.open(context, "test", "Title", ""))
            assertEquals(0, downloader.downloadCalls)
            assertNull(launcher.launchedClient)
            assertEquals(
                server.url("/stream?link=$hash&index=1&play").toString(),
                launcher.videoUrl,
            )
            assertEquals(2, server.requestCount)
            val echo = server.takeRequest()
            assertEquals("/echo", echo.path)
            assertEquals(auth, echo.getHeader("Authorization"))
            val add = server.takeRequest()
            assertEquals("/torrents", add.path)
            assertEquals(auth, add.getHeader("Authorization"))
            assertEquals("POST", add.method)
            val body = add.body.readUtf8()
            check(body.contains("\"action\":\"add\"") && body.contains("\"link\":\"$url\""))
        }
    }

    @Test
    fun usesLocalClientWhenServerIsUnavailableOrRejectsMagnet() = runBlocking {
        for (serverAvailable in listOf(false, true)) {
            MockWebServer().use { server ->
                repeat(2) { server.enqueue(MockResponse().setResponseCode(404)) }
                server.enqueue(
                    MockResponse().setBody(if (serverAvailable) """{"status":"ok"}""" else "{}"),
                )
                if (serverAvailable) server.enqueue(MockResponse().setResponseCode(400))
                val launcher = RecordingLauncher()
                val handler = TorrServeActionHandler(
                    builder = FakeBuilder("https://example.org/test.torrent"),
                    probe = FakeAvailabilityChecker(true),
                    launcher = launcher,
                    mainDispatcher = Dispatchers.Unconfined,
                    torrentDownloader = RecordingDownloader(SampleTorrent.bytes()),
                    clientResolver = FakeClientsResolver(listOf(TorrServeClient.MATRIX)),
                    serverClient = TorrentServerClient(OkHttpClient()),
                    serverBaseUrl = { server.url("/").toString() },
                )
                val context = Robolectric.buildActivity(android.app.Activity::class.java).get()

                val trace = TorrServeTrace()
                val result = withContext(trace) { handler.open(context, "test", "Title", "") }
                val report = trace.snapshot().joinToString()
                assertTrue(report.contains("Local client MATRIX: launched"))
                if (serverAvailable) assertTrue(report.contains("Add torrent: HTTP 400"))
                assertEquals(TorrServeOpenResult.Success, result)
                assertEquals(TorrServeClient.MATRIX, launcher.launchedClient)
                assertNull(launcher.videoUrl)
                assertEquals(if (serverAvailable) 4 else 3, server.requestCount)
            }
        }
    }
}
