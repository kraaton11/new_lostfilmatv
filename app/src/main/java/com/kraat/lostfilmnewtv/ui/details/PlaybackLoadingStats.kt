package com.kraat.lostfilmnewtv.ui.details

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.platform.torrserve.StreamProgress
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import java.util.Locale
import kotlin.time.TimeSource
import kotlinx.coroutines.delay

@Composable
internal fun TransferStats(stats: StreamProgress.Stats?, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Metric(
            DOWNLOAD,
            stats?.bytesPerSecond?.let {
                stringResource(R.string.playback_speed_value, formatBytes(it))
            },
            Modifier.fillMaxWidth(0.36f),
        )
        Metric(
            PEERS,
            stats?.peers?.let { pluralStringResource(R.plurals.playback_peers, it, it) },
            Modifier.weight(1f),
        )
        Metric(
            UPLOAD,
            stats?.seeds?.let { pluralStringResource(R.plurals.playback_seeds, it, it) },
            Modifier.weight(1f),
            Alignment.End,
        )
    }
}

@Composable
private fun Metric(
    icon: String,
    value: String?,
    modifier: Modifier,
    alignment: Alignment.Horizontal = Alignment.Start,
) {
    val colors = LocalLostFilmColors.current
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp, alignment),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LoadingIcon(icon, colors.playbackAccent)
        Text(
            value ?: "—",
            color = colors.textSecondary,
            autoSize = TextAutoSize.StepBased(13.sp, 21.sp),
            maxLines = 1,
        )
    }
}

@Composable
internal fun LoadingFooter(stats: StreamProgress.Stats?, modifier: Modifier) {
    val colors = LocalLostFilmColors.current
    val warning = stats?.lowSpeed == true
    val tint = if (warning) colors.playbackAccent else colors.textSecondary
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LoadingIcon(if (warning) WARNING else FILE, tint)
        Text(
            footerText(stats),
            Modifier.weight(1f),
            color = tint,
            autoSize = TextAutoSize.StepBased(13.sp, 18.sp),
            maxLines = 1,
        )
        LoadingIcon(CLOCK, colors.textSecondary)
        ElapsedTime()
    }
}

@Composable
private fun footerText(stats: StreamProgress.Stats?): String {
    val preload = stats?.preload
    return when {
        stats?.lowSpeed == true -> stringResource(R.string.matrix_slow)
        preload != null && preload.bytes < preload.target -> stringResource(
            R.string.matrix_preload,
            preload.percent,
            formatBytes(preload.bytes),
            formatBytes(preload.target),
        )
        else -> fileSizeText(stats)
    }
}

@Composable
private fun fileSizeText(stats: StreamProgress.Stats?): String = listOfNotNull(
    stats?.fileBytes?.let { stringResource(R.string.playback_file, formatBytes(it)) },
    stats?.cachedBytes?.let {
        val cached = if (it in MB until GB && it % MB == 0L) {
            "${it / MB} МБ"
        } else {
            formatBytes(it)
        }
        stringResource(R.string.playback_cached, cached)
    },
).joinToString(" · ").ifEmpty { "—" }

@Composable
private fun ElapsedTime() {
    var seconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        val start = TimeSource.Monotonic.markNow()
        while (true) {
            delay(1000)
            seconds = start.elapsedNow().inWholeSeconds.toInt()
        }
    }
    Text(
        String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60),
        color = LocalLostFilmColors.current.textSecondary,
        fontSize = 18.sp,
    )
}

@Composable
private fun LoadingIcon(data: String, color: Color) {
    val path = remember(data) { PathParser().parsePathString(data).toPath() }
    Canvas(Modifier.size(25.dp)) {
        scale(size.width / 24f, pivot = Offset.Zero) {
            drawPath(
                path,
                color,
                style = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

private const val TRAY = "M2 16v3q0 2 2 2h16q2 0 2-2v-3"
private const val DOWNLOAD = "M12 2v13m-6-6 6 6 6-6" + TRAY
private const val UPLOAD = "M12 16V3M6 9l6-6 6 6" + TRAY
private const val PEERS = "M15.5 7a3.5 3.5 0 1 1-7 0a3.5 3.5 0 1 1 7 0" +
    "M5 21v-2a7 6 0 0 1 14 0v2ZM5 6a3 3 0 0 0 0 6M3 15q-2 1-2 5h1" +
    "M19 6a3 3 0 0 1 0 6M21 15q2 1 2 5h-1"
private const val FILE = "M5 2h9l6 6v14H5ZM14 2v6h6"
private const val CLOCK = "M22 12a10 10 0 1 1-20 0a10 10 0 1 1 20 0M12 6v6l5 3"
private const val WARNING = "M12 2 1 21h22ZM12 9v5m0 3v0.2"

private const val KB = 1024L
private const val MB = KB * KB
private const val GB = MB * KB
private val russian = Locale.forLanguageTag("ru")

internal fun formatBytes(bytes: Long): String = when {
    bytes >= GB -> String.format(russian, "%.2f ГБ", bytes.toDouble() / GB)
    bytes >= MB -> String.format(russian, "%.1f МБ", bytes.toDouble() / MB)
    bytes >= KB -> "${bytes / KB} КБ"
    else -> "$bytes Б"
}
