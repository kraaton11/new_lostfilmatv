package com.kraat.lostfilmnewtv.tvchannel

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MovieChannelPosterTest {
    @Test
    fun wideImageKeepsBothEdgesAndOriginalProportions() {
        val source = Bitmap.createBitmap(240, 144, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.WHITE)
        val canvas = Canvas(source)
        val paint = Paint()
        paint.color = Color.RED
        canvas.drawRect(0f, 0f, 10f, 144f, paint)
        paint.color = Color.BLUE
        canvas.drawRect(230f, 0f, 240f, 144f, paint)

        val poster = renderMoviePoster(source)

        assertEquals(360, poster.width)
        assertEquals(540, poster.height)
        assertEquals(Color.RED, poster.getPixel(3, 270))
        assertEquals(Color.BLUE, poster.getPixel(356, 270))
        assertEquals(Color.WHITE, poster.getPixel(180, 164))
        assertEquals(Color.WHITE, poster.getPixel(180, 375))
        assertEquals(Color.rgb(140, 140, 140), poster.getPixel(180, 150))
    }
}
