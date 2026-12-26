package com.kraat.lostfilmnewtv.ui.details

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.platform.torrserve.StreamProgress
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeOpenResult
import com.kraat.lostfilmnewtv.ui.components.TvDialog
import com.kraat.lostfilmnewtv.ui.components.TvRetryButton
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.PanelBorderWidth
import java.util.Locale
import kotlin.time.TimeSource
import kotlinx.coroutines.delay

internal class PlaybackError(
    val reason: TorrServeOpenResult.ServerFailure,
    val onRetry: () -> Unit,
)

@Composable
internal fun PlaybackLoadingDialog(
    details: ReleaseDetails?,
    quality: String?,
    stats: StreamProgress.Stats?,
    percent: Int?,
    waitingForTail: Boolean,
    error: PlaybackError? = null,
    onCancel: () -> Unit,
) {
    TvDialog(
        onDismissRequest = onCancel,
        interceptBackHold = false,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        PlaybackLoadingPanel(
            PlaybackHeading(
                details?.titleRu.orEmpty(),
                details?.seasonNumber,
                details?.episodeNumber,
                details?.episodeTitleRu,
                quality,
            ),
            stats,
            percent,
            waitingForTail,
            error = error,
            onBack = onCancel,
        )
    }
}

internal data class PlaybackHeading(
    val title: String,
    val season: Int?,
    val episode: Int?,
    val subtitle: String?,
    val quality: String?,
)

@Composable
internal fun PlaybackLoadingPanel(
    heading: PlaybackHeading,
    stats: StreamProgress.Stats?,
    percent: Int?,
    waitingForTail: Boolean,
    stage: Int = loadingStage(stats, percent, waitingForTail),
    error: PlaybackError? = null,
    onBack: () -> Unit = {},
) {
    val colors = LocalLostFilmColors.current
    Surface(
        modifier = Modifier.widthIn(max = 568.dp).fillMaxWidth(0.92f),
        shape = RoundedCornerShape(22.dp),
        color = colors.backgroundSurface,
        border = BorderStroke(PanelBorderWidth, colors.panelBorder),
    ) {
        Column(
            Modifier.padding(horizontal = 26.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            VideoHeading(heading, stats?.fileBytes)
            if (error != null) {
                ServerNotice(error.reason, Modifier.height(128.dp))
                PlaybackErrorActions(error.onRetry, onBack)
                return@Column
            }
            LoadingStage(stage, percent, waitingForTail)
            TransferStats(stats)
            if (stats?.lowSpeed == true) {
                Text(stringResource(R.string.matrix_slow), color = colors.textSecondary)
            }
            stats?.preload?.let {
                Text(
                    stringResource(
                        R.string.matrix_preload,
                        it.percent,
                        formatBytes(it.bytes),
                        formatBytes(it.target),
                    ),
                    color = LocalLostFilmColors.current.textSecondary,
                    fontSize = 16.sp,
                )
            }
        }
    }
}

@Composable
private fun ServerNotice(reason: TorrServeOpenResult.ServerFailure, modifier: Modifier) {
    val colors = LocalLostFilmColors.current
    val (message, hint) = when (reason) {
        TorrServeOpenResult.Unavailable ->
            stringResource(R.string.details_torrserve_connect_failed) to
                R.string.playback_check_server
        TorrServeOpenResult.ServerTimeout ->
            stringResource(R.string.playback_server_timeout) to R.string.playback_check_source
        TorrServeOpenResult.BufferError ->
            stringResource(R.string.playback_buffer_error) to R.string.playback_check_peers
        is TorrServeOpenResult.PreparationError -> {
            val text = reason.httpStatus?.let {
                stringResource(R.string.playback_server_http_error, it)
            } ?: stringResource(R.string.playback_server_failed)
            text to R.string.playback_check_source
        }
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            message,
            Modifier.fillMaxWidth().weight(1f),
            color = colors.accent,
            autoSize = TextAutoSize.StepBased(15.sp, 23.sp),
            maxLines = 2,
            fontWeight = FontWeight.Bold,
        )
        Text(
            stringResource(hint),
            Modifier.fillMaxWidth().weight(1f),
            color = colors.textPrimary,
            autoSize = TextAutoSize.StepBased(13.sp, 18.sp),
            maxLines = 2,
        )
    }
}

@Composable
private fun PlaybackErrorActions(onRetry: () -> Unit, onBack: () -> Unit) {
    val focus = remember { FocusRequester() }
    Row(
        Modifier.fillMaxWidth().height(62.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val focusable = Modifier.focusProperties { canFocus = true }
        TvRetryButton(onRetry, focusable.focusRequester(focus))
        TvRetryButton(onBack, focusable, label = stringResource(R.string.action_back))
    }
    LaunchedEffect(Unit) { requestFocusWhenReady(focus) }
}

@Composable
private fun VideoHeading(heading: PlaybackHeading, fileBytes: Long?) {
    val quality = heading.quality
    val colors = LocalLostFilmColors.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                heading.title,
                Modifier.weight(1f),
                color = colors.textPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!quality.isNullOrBlank()) {
                Text(
                    quality,
                    Modifier.widthIn(max = 130.dp)
                        .background(colors.accent.copy(alpha = 0.12f), LostFilmShapes.Small)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    color = colors.accent,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val season = heading.season
        val episode = heading.episode
        val number = if (season != null && episode != null) {
            stringResource(R.string.poster_season_episode, season, episode)
        } else {
            null
        }
        val subtitle = listOfNotNull(number, heading.subtitle?.takeIf { it.isNotBlank() })
            .joinToString("  ·  ")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                subtitle,
                Modifier.weight(1f),
                color = colors.textSecondary,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (fileBytes != null) {
                Text(formatBytes(fileBytes), color = colors.textSecondary, fontSize = 15.sp)
            }
        }
    }
}

@Composable
private fun LoadingStage(stage: Int, percent: Int?, waitingForTail: Boolean) {
    val colors = LocalLostFilmColors.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(stage),
                Modifier.weight(1f),
                color = colors.accent,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (percent != null && percent in 1..99 && !waitingForTail) {
                Text(
                    "$percent%",
                    Modifier.padding(end = 16.dp),
                    color = colors.accent,
                    fontSize = 16.sp,
                )
            }
            ElapsedTime()
        }
        val track = colors.accent.copy(alpha = 0.16f)
        if (showIndeterminateProgress(percent, waitingForTail)) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = colors.accent,
                trackColor = track,
            )
        } else {
            LinearProgressIndicator(
                progress = { (percent?.toFloat() ?: 0f) / COMPLETE_PERCENT },
                modifier = Modifier.fillMaxWidth(),
                color = colors.accent,
                trackColor = track,
            )
        }
    }
}

internal fun loadingStage(
    stats: StreamProgress.Stats?,
    percent: Int?,
    waitingForTail: Boolean,
): Int = when {
    percent == null -> R.string.playback_preparing
    percent == COMPLETE_PERCENT -> R.string.playback_opening
    waitingForTail -> R.string.playback_tail
    percent > 0 -> R.string.playback_buffering
    stats?.peers == 0 -> R.string.playback_searching
    stats?.gettingInfo == true -> R.string.playback_metadata
    stats?.peers == null -> R.string.playback_waiting
    else -> R.string.playback_buffering
}

private fun showIndeterminateProgress(percent: Int?, waitingForTail: Boolean): Boolean =
    percent == null || percent == 0 || waitingForTail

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
        fontSize = 16.sp,
    )
}

@Composable
private fun TransferStats(stats: StreamProgress.Stats?) {
    val colors = LocalLostFilmColors.current
    val speed = stats?.bytesPerSecond?.let {
        stringResource(R.string.playback_speed_value, formatBytes(it))
    }
    Row(
        Modifier.fillMaxWidth().background(colors.panelSurface, LostFilmShapes.Medium)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Metric(R.string.playback_speed, speed, Modifier.weight(1.5f))
        val cached = stats?.cachedBytes?.let(::formatBytes)
        Metric(R.string.playback_cached, cached, Modifier.weight(1.3f))
        Metric(R.string.playback_peers, stats?.peers?.toString(), Modifier.weight(1f))
        Metric(R.string.playback_seeds, stats?.seeds?.toString(), Modifier.weight(0.8f))
    }
}

@Composable
private fun Metric(label: Int, value: String?, modifier: Modifier) {
    val colors = LocalLostFilmColors.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(label), color = colors.textSecondary, fontSize = 14.sp)
        Text(
            value ?: "—",
            color = colors.textPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

private const val COMPLETE_PERCENT = 100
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
