package com.kraat.lostfilmnewtv.tvchannel

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.content.FileProvider
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val JPEG_QUALITY = 92
private const val BLUR_WIDTH = 12
private const val BACKGROUND_SCRIM = 0x73000000
private const val WIDTH = 360
private const val HEIGHT = 540
private const val CACHE_AGE_MS = 7L * 24 * 60 * 60 * 1000

internal suspend fun movieChannelPoster(context: Context, url: String): String =
    withContext(Dispatchers.IO) {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val launcher = home.resolveActivity(context.packageManager)?.packageName
            ?: return@withContext url
        try {
            val directory = context.cacheDir.resolve("channel_posters")
            directory.mkdirs()
            val file = directory.resolve("${UUID.nameUUIDFromBytes(url.toByteArray())}.jpg")
            if (!file.exists()) {
                val request = ImageRequest.Builder(context)
                    .data(url)
                    .allowHardware(false)
                    .size(WIDTH * 2, HEIGHT)
                    .build()
                val result = context.imageLoader.execute(request) as? SuccessResult
                    ?: return@withContext url
                val source = result.image.toBitmap()
                if (source.width <= source.height) return@withContext url
                val poster = renderMoviePoster(source)
                val temp = directory.resolve("${file.name}.tmp")
                val saved = temp.outputStream().use {
                    poster.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it)
                }
                if (!saved || !temp.renameTo(file)) return@withContext url
                val cutoff = System.currentTimeMillis() - CACHE_AGE_MS
                directory.listFiles()
                    ?.filter { it.lastModified() < cutoff }
                    ?.forEach { it.delete() }
            }
            file.setLastModified(System.currentTimeMillis())
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            context.grantUriPermission(launcher, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            uri.toString()
        } catch (_: IOException) {
            url
        } catch (_: SecurityException) {
            url
        }
    }

internal fun renderMoviePoster(source: Bitmap): Bitmap {
    val output = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    val ratio = source.width.toFloat() / source.height
    val background = Bitmap.createScaledBitmap(
        source,
        BLUR_WIDTH,
        (BLUR_WIDTH / ratio).toInt().coerceAtLeast(1),
        true,
    )
    val left = (WIDTH - HEIGHT * ratio) / 2
    canvas.drawBitmap(background, null, RectF(left, 0f, WIDTH - left, HEIGHT.toFloat()), paint)
    canvas.drawColor(BACKGROUND_SCRIM)
    val top = (HEIGHT - WIDTH / ratio) / 2
    canvas.drawBitmap(source, null, RectF(0f, top, WIDTH.toFloat(), HEIGHT - top), paint)
    return output
}
