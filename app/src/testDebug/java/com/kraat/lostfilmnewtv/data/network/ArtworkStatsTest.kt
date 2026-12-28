package com.kraat.lostfilmnewtv.data.network

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.network.NetworkFetcher
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArtworkStatsTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val metrics = ArtworkStats()
    private val timings = AtomicInteger()
    private val server = MockWebServer()
    private val base = server.url("/").toString().trimEnd('/')
    private val disk by lazy { DiskCache.Builder().directory(folder.root).build() }
    private val loader by lazy {
        val client = OkHttpClient.Builder()
            .eventListenerFactory { HttpTiming { timings.incrementAndGet() } }
            .build()
        ImageLoader.Builder(context)
            .trackArtwork(metrics)
            .diskCache(disk)
            .components {
                add(
                    NetworkFetcher.Factory(
                        networkClient = { ArtworkNetworkClient(client.artworkClient(metrics)) },
                        cacheStrategy = { ArtworkCacheStrategy },
                    ),
                )
                artworkPortrait(LostFilmPortraitInterceptor { base }, metrics)
                add(ArtworkDiskKey)
            }
            .build()
    }
    private val png = Buffer().apply {
        Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, outputStream())
    }

    @After
    fun close() {
        loader.shutdown()
        disk.shutdown()
        server.shutdown()
    }

    private fun checkCounts(kind: ArtworkKind, vararg expected: Pair<Metric, Long>) {
        assertEquals(Metric.entries.associateWith { expected.toMap()[it] ?: 0L }, metrics.snapshot()[kind])
    }

    @Test
    fun redirectThenMemoryAndDisk() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/next").setBody("abc"))
        server.enqueue(MockResponse().setBody(png.clone()))
        val request = ImageRequest.Builder(context).data("$base/Posters/image.jpg")
            .apply { extras.set(IS_BACKDROP, true) }.build()
        repeat(3) {
            if (it == 2) loader.memoryCache?.clear()
            assertTrue(loader.execute(request) is SuccessResult)
        }
        assertEquals(1, timings.get())
        checkCounts(
            ArtworkKind.BACKDROP,
            Metric.START to 3L,
            Metric.RAM to 1L,
            Metric.DISK to 1L,
            Metric.NETWORK to 1L,
            Metric.HTTP to 2L,
            Metric.BYTES to png.size,
            Metric.UNREAD to 1L,
        )
    }

    @Test
    fun repeatedMissingPortraitAndThumbnail() = runBlocking {
        val request = ImageRequest.Builder(context).data("$base/Static/Images/123/Posters/icon.jpg")
            .apply { extras.set(EPISODE_POSTER_SEASON, 1) }
            .diskCachePolicy(CachePolicy.DISABLED).memoryCachePolicy(CachePolicy.DISABLED).build()
        repeat(2) {
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(MockResponse().setBody(png.clone()))
            assertTrue(loader.execute(request) is SuccessResult)
        }
        checkCounts(
            ArtworkKind.POSTER,
            Metric.START to 2L,
            Metric.NETWORK to 2L,
            Metric.HTTP to 6L,
            Metric.MISSING to 4L,
            Metric.REPEAT to 2L,
            Metric.FALLBACK to 4L,
            Metric.BYTES to png.size * 2,
        )
    }

    @Test
    fun parallelErrorsAreScopedToMirror() = runBlocking {
        val client = OkHttpClient.Builder().eventListenerFactory { metrics.http(ArtworkKind.OTHER) }.build()
        MockWebServer().use { second ->
            repeat(8) { server.enqueue(MockResponse().setResponseCode(404).setBody("oops")) }
            second.enqueue(MockResponse().setResponseCode(404).setBody("oops"))
            second.enqueue(MockResponse().setResponseCode(500).setBody("oops"))
            val urls = List(8) { server.url("/same") } + List(2) { second.url("/same") }
            urls.map { url ->
                async(Dispatchers.IO) {
                    val call = client.newCall(okhttp3.Request.Builder().url(url).build())
                    call.execute().use { it.body.bytes() }
                }
            }.awaitAll()
        }
        checkCounts(
            ArtworkKind.OTHER,
            Metric.HTTP to 10L,
            Metric.MISSING to 9L,
            Metric.REPEAT to 7L,
            Metric.FAILURE to 1L,
            Metric.BYTES to 40L,
        )
        assertTrue(metrics.payload().matches(Regex("[0-9, ]+")))
    }

    @Test
    fun cancelInFlight() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val request = ImageRequest.Builder(context).data("$base/file.jpg").build()
        val job = launch(Dispatchers.IO) { loader.execute(request) }
        assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
        job.cancelAndJoin()
        assertEquals(1L, metrics.snapshot().getValue(ArtworkKind.OTHER)[Metric.CANCEL])
    }
}
