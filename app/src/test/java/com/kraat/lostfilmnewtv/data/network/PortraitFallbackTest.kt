package com.kraat.lostfilmnewtv.data.network

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.size.Size
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PortraitFallbackTest {
    @Test
    fun favoriteSeriesTriesBothFullSizePostersBeforeThumbnail() = runTest {
        val base = "https://mirror.invalid"
        val directory = "$base/Static/Images/956/Posters"
        val calls = mutableListOf<String>()
        val request = ImageRequest.Builder(ApplicationProvider.getApplicationContext<Context>())
            .data("$directory/image.jpg")
            .apply {
                extras.set(PREFER_SERIES_PORTRAIT, true)
                extras.set(EPISODE_POSTER_SEASON, 2)
            }
            .build()

        LostFilmPortraitInterceptor { base }.intercept(MissingImage(request, calls))

        assertEquals(
            listOf(
                "$directory/shmoster_s2.jpg",
                "$directory/shmoster_s1.jpg",
                "$directory/t_shmoster_s2.jpg",
                "$directory/image.jpg",
            ),
            calls,
        )
    }

    @Test
    fun missingPortraitTriesThumbnailThenOriginalOnActiveMirror() = runTest {
        val base = "https://mirror.invalid"
        val directory = "$base/Static/Images/123/Posters"
        val context = ApplicationProvider.getApplicationContext<Context>()
        for ((filename, season) in listOf("image.jpg" to 1, "icon.jpg" to 3)) {
            val calls = mutableListOf<String>()
            val request = ImageRequest.Builder(context)
                .data("$directory/$filename")
                .apply {
                    if (season == 1) {
                        extras.set(PREFER_SERIES_PORTRAIT, true)
                    } else {
                        extras.set(EPISODE_POSTER_SEASON, season)
                    }
                }
                .build()
            LostFilmPortraitInterceptor { base }.intercept(MissingImage(request, calls))
            assertEquals(
                listOf(
                    "$directory/shmoster_s$season.jpg",
                    "$directory/t_shmoster_s$season.jpg",
                    "$directory/$filename",
                ),
                calls,
            )
        }
    }

    private class MissingImage(
        override val request: ImageRequest,
        val calls: MutableList<String>,
    ) : Interceptor.Chain {
        override val size = Size(120, 180)

        override fun withRequest(request: ImageRequest) = MissingImage(request, calls)

        override fun withSize(size: Size) = error("Unexpected resize")

        override suspend fun proceed(): ErrorResult {
            calls.add(request.data.toString())
            return ErrorResult(null, request, IOException())
        }
    }
}
