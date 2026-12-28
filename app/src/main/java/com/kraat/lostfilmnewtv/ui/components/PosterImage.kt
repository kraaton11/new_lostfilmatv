package com.kraat.lostfilmnewtv.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.unit.dp
import coil3.BitmapImage
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.toBitmap
import com.kraat.lostfilmnewtv.ui.theme.logoBitmap
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun PosterImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alpha: Float = 1f,
    fillLandscapeBackground: Boolean = true,
) {
    val effectiveModel = when (model) {
        is String -> model.takeIf { it.isNotBlank() }
        is ImageRequest -> {
            val data = model.data
            if (data is String && data.isBlank()) null else model
        }
        null -> null
        else -> model
    }

    if (effectiveModel == null) {
        PosterPlaceholder(modifier)
        return
    }

    var state by remember(effectiveModel) {
        mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty)
    }
    val success = state as? AsyncImagePainter.State.Success
    val size = success?.painter?.intrinsicSize
    val scale = remember(contentScale) {
        if (contentScale == ContentScale.Fit) return@remember ContentScale.Fit
        object : ContentScale {
            override fun computeScaleFactor(srcSize: Size, dstSize: Size): ScaleFactor {
                val selected = if (srcSize.width >=
                    srcSize.height
                ) {
                    ContentScale.Fit
                } else {
                    contentScale
                }
                return selected.computeScaleFactor(srcSize, dstSize)
            }
        }
    }

    Box(modifier, contentAlignment = Alignment.Center) {
        if (fillLandscapeBackground && size != null && size.width > size.height) {
            val image = success.result.image
            key(image) {
                val background by produceState<Bitmap?>(null) {
                    value = withContext(Dispatchers.Default) { landscapeThumbnail(image) }
                }
                background?.let { bitmap ->
                    Image(
                        bitmap = remember(bitmap) { bitmap.asImageBitmap() },
                        contentDescription = null,
                        modifier = Modifier.matchParentSize(),
                        contentScale = ContentScale.Crop,
                        alpha = alpha * 0.55f,
                    )
                }
            }
        }
        AsyncImage(
            model = effectiveModel,
            contentDescription = contentDescription,
            modifier = Modifier.fillMaxSize(),
            contentScale = scale,
            alpha = if (state is AsyncImagePainter.State.Error) 0f else alpha,
            onState = { state = it },
        )
        if (state is AsyncImagePainter.State.Error) {
            PosterPlaceholder(Modifier.matchParentSize())
        }
    }
}

@Composable
private fun PosterPlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Image(
            bitmap = logoBitmap(),
            contentDescription = null,
            modifier = Modifier.size(48.dp).alpha(0.3f),
        )
    }
}

private const val LANDSCAPE_THUMBNAIL_WIDTH = 12

// Android's scaler also accepts hardware bitmaps. Never draw those on a software Canvas.
internal fun landscapeThumbnail(image: coil3.Image): Bitmap {
    val width = LANDSCAPE_THUMBNAIL_WIDTH
    val height = (width * image.height.toFloat() / image.width).roundToInt().coerceAtLeast(1)
    return if (image is BitmapImage) {
        Bitmap.createScaledBitmap(image.bitmap, width, height, true)
    } else {
        image.toBitmap(width, height)
    }
}
