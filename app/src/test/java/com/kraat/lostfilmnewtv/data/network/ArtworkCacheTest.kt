package com.kraat.lostfilmnewtv.data.network

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.network.CacheStrategy
import coil3.network.NetworkClient
import coil3.network.NetworkFetcher
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.network.NetworkResponseBody
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import kotlinx.coroutines.runBlocking
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArtworkCacheTest : NetworkClient {
    @get:Rule
    val directory = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val primary = LostFilmBaseUrl.DEFAULT
    private val secondary = LostFilmBaseUrl.selectableMirrors[1]
    private val poster = "/Static/Images/123/Posters/shmoster_s1.jpg"
    private val backdrop = "/Static/Images/123/Background.jpg"
    private val transfers = mutableListOf<Pair<String, Int>>()
    private val missing = mutableSetOf<String>()
    private var padded = false
    private val colors = mutableMapOf<String, Int>()

    override suspend fun <T> executeRequest(
        request: NetworkRequest,
        block: suspend (NetworkResponse) -> T,
    ): T {
        val url = request.url
        val body = Buffer()
        val absent = url in missing
        if (absent) body.writeUtf8("missing")
        if (!absent) {
            val background = url.endsWith("Background.jpg")
            val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(colors[url] ?: if (background) Color.BLUE else Color.RED)
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, body.outputStream()))
            if (padded) {
                val bytes = (if (background) 512 else 96) * 1024
                body.write(ByteArray(bytes - body.size.toInt()))
            }
        }
        transfers.add(url to body.size.toInt())
        return block(
            NetworkResponse(code = if (absent) 404 else 200, body = NetworkResponseBody(body)),
        )
    }

    private suspend fun session(
        base: String,
        legacy: Boolean = false,
        limit: Long? = null,
        block: suspend ImageLoader.() -> Unit,
    ) {
        val disk = DiskCache.Builder()
            .directory(directory.root)
            .maxSizePercent(0.05)
            .apply { if (limit != null) maxSizeBytes(limit) }
            .build()
        val loader = ImageLoader.Builder(context)
            .diskCache(disk)
            .components {
                add(
                    NetworkFetcher.Factory(
                        networkClient = { this@ArtworkCacheTest },
                        cacheStrategy = {
                            if (legacy) CacheStrategy.DEFAULT else ArtworkCacheStrategy
                        },
                    ),
                )
                add(LostFilmPortraitInterceptor { base })
                if (!legacy) add(ArtworkDiskKey)
            }
            .build()
        try {
            loader.block()
        } finally {
            loader.shutdown()
            disk.shutdown()
        }
    }

    private suspend fun ImageLoader.show(url: String, color: Int, season: Int = 0): DataSource {
        val request = ImageRequest.Builder(context)
            .data(url)
            .allowHardware(false)
            .apply { extras.set(EPISODE_POSTER_SEASON, season) }
            .build()
        val result = execute(request)
        if (result is ErrorResult) throw result.throwable
        result as SuccessResult
        assertEquals(color, result.image.toBitmap().getPixel(0, 0))
        return result.dataSource
    }

    private suspend fun ImageLoader.pair(base: String) =
        listOf(show(base + poster, Color.RED), show(base + backdrop, Color.BLUE))

    @Test
    fun reuseAcrossNavigationRestartAndMirrors() = runBlocking {
        val disk = List(2) { DataSource.DISK }
        session(primary) {
            assertEquals(List(2) { DataSource.NETWORK }, pair(primary))
            assertEquals(List(2) { DataSource.MEMORY_CACHE }, pair(primary))
            memoryCache!!.clear()
            assertEquals(disk, pair(primary))
        }
        session(primary) { assertEquals(disk, pair(primary)) }
        assertEquals(2, transfers.size)
        session(secondary) {
            val sources = pair(secondary)
            println("METRIC ${transfers.map { it.second }} $sources")
            assertEquals(0, transfers.size - 2)
            assertEquals(disk, sources)
        }
    }

    @Test
    fun separateOriginsPathsAndVersions() = runBlocking {
        val variants = listOf(
            "https://custom.invalid$poster",
            primary.replace("https:", "http:") + poster,
            "$primary:8443$poster",
            "$primary/other.jpg",
            "$secondary/other.jpg",
            "$secondary$poster?v=1",
            "$secondary$poster?v=2",
            "$secondary$poster?v=%32",
            secondary + poster.replace("s1", "s2"),
        )
        session(primary, legacy = true) {
            assertEquals(DataSource.NETWORK, show(primary + poster, Color.RED))
        }
        session(secondary) {
            variants.forEachIndexed { index, url ->
                val color = Color.rgb(0, index + 1, 255)
                colors[url] = color
                assertEquals(DataSource.NETWORK, show(url, color))
            }
            assertEquals(DataSource.DISK, show(secondary + poster, Color.RED))
        }
        session(primary) {
            for (url in variants) assertEquals(DataSource.DISK, show(url, colors.getValue(url)))
            assertEquals(DataSource.DISK, show(primary + poster, Color.RED))
            memoryCache!!.clear()
            diskCache!!.clear()
            assertEquals(DataSource.NETWORK, show(primary + poster, Color.RED))
            memoryCache!!.clear()
            assertEquals(DataSource.DISK, show(primary + poster, Color.RED))
        }
        assertEquals(
            listOf(primary + poster) + variants + (primary + poster),
            transfers.map {
                it.first
            },
        )
    }

    @Test
    fun missingPortraitFallsBackWithoutPoisoningAnotherMirror() = runBlocking {
        val icon = poster.substringBeforeLast('/') + "/icon.jpg"
        for (season in 1..3) {
            val full = poster.replace("s1", "s$season")
            val thumb = full.replace("shmoster", "t_shmoster")
            val fallback = if (season == 2) icon else thumb
            missing.add(primary + full)
            if (season == 2) missing.add(primary + thumb)
            colors[primary + fallback] = Color.GREEN
            session(primary, legacy = season == 3) {
                assertEquals(DataSource.NETWORK, show(primary + icon, Color.GREEN, season))
                if (season ==
                    3
                ) {
                    check(diskCache!!.openSnapshot(primary + full)?.use { true } == true)
                }
            }
            assertEquals(primary + fallback, transfers.last().first)
            session(primary, legacy = season == 3) {
                assertEquals(DataSource.DISK, show(primary + icon, Color.GREEN, season))
            }
            session(secondary) {
                assertEquals(DataSource.NETWORK, show(secondary + icon, Color.RED, season))
                assertEquals(secondary + full, transfers.last().first)
            }
            session(primary) {
                assertEquals(DataSource.DISK, show(primary + icon, Color.RED, season))
            }
        }
    }

    @Test
    fun compareFeedCatalogFavoritesAndFeedAfterMirrorChange() = runBlocking {
        padded = true
        val runs = listOf(
            true to null,
            false to null,
            true to 16L * 1024 * 1024,
            false to 16L * 1024 * 1024,
        )
        for ((legacy, limit) in runs) {
            transfers.clear()
            for ((step, section) in listOf(0, 1, 2, 0).withIndex()) {
                val base = if (step == 3) secondary else primary
                session(base, legacy, limit) {
                    val disk = checkNotNull(diskCache)
                    if (step == 0) disk.clear()
                    if (step == 3) {
                        for (id in 1..12) {
                            val path = "$primary/Static/Images/$id"
                            checkNotNull(disk.openSnapshot("$path/Posters/shmoster_s1.jpg")).close()
                            if (id % 4 ==
                                0
                            ) {
                                checkNotNull(disk.openSnapshot("$path/Background.jpg")).close()
                            }
                        }
                    }
                    val source = if (step == 3 && !legacy) DataSource.DISK else DataSource.NETWORK
                    for (index in 1..12) {
                        val path = "/Static/Images/${section * 12 + index}"
                        assertEquals(source, show("$base$path/Posters/shmoster_s1.jpg", Color.RED))
                        if (index % 4 == 0) {
                            assertEquals(source, show("$base$path/Background.jpg", Color.BLUE))
                        }
                    }
                }
            }
            session(secondary, legacy, limit) {
                val disk = checkNotNull(diskCache)
                println(
                    "METRIC legacy=$legacy limit=${disk.maxSize} size=${disk.size} " +
                        "requests=${transfers.size} bytes=${transfers.sumOf { it.second }}",
                )
            }
            assertEquals(if (legacy) 60 else 45, transfers.size)
        }
    }

    @Test
    fun evictedFileDownloadsOnlyOnce() = runBlocking {
        padded = true
        val limit = 128L * 1024
        session(primary, limit = limit) {
            assertEquals(DataSource.NETWORK, show(primary + poster, Color.RED))
            assertEquals(DataSource.NETWORK, show(primary + poster + "?v=2", Color.RED))
        }
        session(primary, limit = limit) {
            val disk = checkNotNull(diskCache)
            check(disk.openSnapshot(primary + poster) == null)
            assertEquals(DataSource.NETWORK, show(primary + poster, Color.RED))
            memoryCache!!.clear()
            assertEquals(DataSource.DISK, show(primary + poster, Color.RED))
        }
        assertEquals(3, transfers.size)
    }
}
