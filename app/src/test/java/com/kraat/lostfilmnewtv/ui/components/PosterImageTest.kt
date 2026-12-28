package com.kraat.lostfilmnewtv.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import coil3.ColorImage
import coil3.Image
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePainter
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import coil3.getExtra
import coil3.request.ErrorResult
import com.kraat.lostfilmnewtv.data.network.EPISODE_POSTER_SEASON
import com.kraat.lostfilmnewtv.data.network.PREFER_SERIES_PORTRAIT
import com.kraat.lostfilmnewtv.data.parser.LostFilmSeriesCatalogParser
import com.kraat.lostfilmnewtv.data.parser.lostFilmPortraitUrl
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoilApi::class)
@RunWith(RobolectricTestRunner::class)
class PosterImageTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    @Config(qualifiers = "ru-w1280dp-h720dp-land-mdpi")
    fun favoriteSeriesCardUpdatesPosterWhenOnlyTheCatalogSeasonChanges() {
        val base = "https://mirror.invalid"
        val json = """
            {"data":[{"title":"Друзья и соседи","link":"/series/Your_Friends_and_Neighbors",
            "img":"/Static/Images/956/Posters/image.jpg","status_season":"2"}]}
        """.trimIndent()
        val favorite = LostFilmSeriesCatalogParser {
            base
        }.parseSearchJson(json, 1, favoritesOnly = true).single()
        val item = mutableStateOf(favorite.copy(seasonNumber = null))
        val portrait = AtomicReference<String>()
        val images = AsyncImagePreviewHandler { request ->
            portrait.set(
                lostFilmPortraitUrl(
                    request.data.toString(),
                    base,
                    request.getExtra(PREFER_SERIES_PORTRAIT),
                    request.getExtra(EPISODE_POSTER_SEASON),
                ),
            )
            ColorImage(width = 180, height = 270)
        }
        rule.setContent {
            CompositionLocalProvider(
                LocalInspectionMode provides true,
                LocalAsyncImagePreviewHandler provides images,
            ) {
                LostFilmTheme { PosterCard(item.value, onClick = {}, preferSeriesPortrait = true) }
            }
        }
        rule.runOnIdle {
            assertEquals("$base/Static/Images/956/Posters/shmoster_s1.jpg", portrait.get())
            item.value = favorite
        }
        rule.runOnIdle {
            assertEquals("$base/Static/Images/956/Posters/shmoster_s2.jpg", portrait.get())
        }
    }

    @Test
    fun scalesDecodedPosterWithoutChangingSource() {
        val source = Bitmap.createBitmap(800, 400, Bitmap.Config.ARGB_8888)
        val thumbnail = landscapeThumbnail(source.asImage())
        assertEquals(12, thumbnail.width)
        assertEquals(6, thumbnail.height)
        assertEquals(800, source.width)
        assertFalse(source.isRecycled)
    }

    @Test
    fun rendersNonBitmapAtThumbnailSize() {
        val thumbnail = landscapeThumbnail(ColorImage(width = 800, height = 450))
        assertEquals(12, thumbnail.width)
        assertEquals(7, thumbnail.height)
    }

    @Test
    fun thumbnailFollowsCompositionAndLandscapeEligibility() {
        val draws = AtomicInteger()
        val wide = countingImage(320, 180) { draws.incrementAndGet() }
        val images = AsyncImagePreviewHandler { request ->
            when (request.data) {
                "portrait" -> countingImage(180, 320) { draws.incrementAndGet() }
                "square" -> countingImage(180, 180) { draws.incrementAndGet() }
                else -> wide
            }
        }
        val model = mutableStateOf("wide")
        val visible = mutableStateOf(true)
        val fill = mutableStateOf(true)
        val theme = mutableStateOf(AppTheme.CLASSIC)
        rule.setContent {
            CompositionLocalProvider(
                LocalInspectionMode provides true,
                LocalAsyncImagePreviewHandler provides images,
            ) {
                LostFilmTheme(theme.value) {
                    if (visible.value) {
                        PosterImage(
                            model.value,
                            theme.value.name,
                            Modifier.size(100.dp),
                            fillLandscapeBackground = fill.value,
                        )
                    }
                }
            }
        }
        rule.waitUntil(5_000) { draws.get() > 0 }
        for (next in AppTheme.entries) {
            rule.runOnIdle { theme.value = next }
        }
        rule.runOnIdle { visible.value = false }
        rule.runOnIdle { assertEquals(1, draws.get()) }
        rule.runOnIdle { visible.value = true }
        rule.waitForIdle()
        rule.waitUntil(5_000) { draws.get() >= 2 }
        rule.runOnIdle { model.value = "portrait" }
        rule.runOnIdle { model.value = "square" }
        rule.runOnIdle {
            fill.value = false
            model.value = "wide"
        }
        rule.runOnIdle { assertEquals(2, draws.get()) }
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test
    fun lateThumbnailCannotReplaceNewMirrorBackground() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val old = countingImage(320, 180) {
            started.countDown()
            try {
                check(release.await(15, TimeUnit.SECONDS))
            } finally {
                finished.countDown()
            }
        }
        val first = "https://www.lostfilm.tv/Static/Images/a.jpg"
        val model = mutableStateOf(first)
        val images = AsyncImagePreviewHandler { request ->
            if (request.data == first) old else ColorImage(Color.BLUE, width = 320, height = 180)
        }
        try {
            showPoster(images) { model.value }
            rule.waitUntil(5_000) { started.count == 0L }
            rule.runOnIdle { model.value = first.replace(".tv/", ".download/") }
            rule.waitUntil(5_000) { Color.blue(poster().getPixel(5, 5)) in 139..141 }
        } finally {
            release.countDown()
        }
        rule.waitUntil(5_000) { finished.count == 0L }
        assertTrue(Color.blue(poster().getPixel(5, 5)) in 139..141)
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test
    fun blankAndFailedPostersShowSamePlaceholder() {
        val model = mutableStateOf(" ")
        val calls = AtomicInteger()
        val images = AsyncImagePreviewHandler { _, request ->
            calls.incrementAndGet()
            AsyncImagePainter.State.Error(null, ErrorResult(null, request, IllegalStateException()))
        }
        showPoster(images) { model.value }
        val blank = poster()
        assertEquals(0, calls.get())
        rule.runOnIdle { model.value = "failed" }
        assertTrue(blank.sameAs(poster()))
        assertEquals(1, calls.get())
    }

    private fun showPoster(images: AsyncImagePreviewHandler, model: () -> String) {
        rule.setContent {
            CompositionLocalProvider(
                LocalInspectionMode provides true,
                LocalAsyncImagePreviewHandler provides images,
            ) {
                PosterImage(
                    model(),
                    null,
                    Modifier.size(
                        100.dp,
                    ).testTag("poster").background(androidx.compose.ui.graphics.Color.Black),
                )
            }
        }
    }

    private fun poster() = rule.onNodeWithTag("poster").captureToImage().asAndroidBitmap()

    private fun countingImage(width: Int, height: Int, onThumbnail: () -> Unit): Image =
        object : Image by ColorImage(width = width, height = height) {
            override fun draw(canvas: Canvas) {
                if (canvas.width == 12) onThumbnail()
                canvas.drawColor(Color.RED)
            }
        }
}
