package com.kraat.lostfilmnewtv.ui.details

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.network.EPISODE_POSTER_SEASON
import com.kraat.lostfilmnewtv.data.network.IS_BACKDROP
import com.kraat.lostfilmnewtv.platform.torrserve.StreamProgress
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeOpenResult
import com.kraat.lostfilmnewtv.ui.components.PosterImage
import com.kraat.lostfilmnewtv.ui.components.TvDialog
import com.kraat.lostfilmnewtv.ui.components.TvRetryButton
import com.kraat.lostfilmnewtv.ui.components.resolveArtworkForDisplay
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.theme.ClassicColors
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes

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
        val poster = resolveArtworkForDisplay(details?.posterUrl)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            LoadingBackdrop(resolveArtworkForDisplay(details?.backdropUrl) ?: poster)
            PlaybackLoadingPanel(
                PlaybackHeading(
                    details?.titleRu.orEmpty(),
                    details?.seasonNumber,
                    details?.episodeNumber,
                    details?.episodeTitleRu,
                    quality,
                    poster,
                ),
                stats,
                percent,
                waitingForTail,
                error = error,
                onBack = onCancel,
            )
        }
    }
}

@Composable
private fun LoadingBackdrop(url: String?) {
    val colors = LocalLostFilmColors.current
    val context = LocalContext.current
    val model = remember(context, url, colors) {
        when {
            colors.isAmoled -> null
            colors.usesVelvetBackdrop -> R.drawable.red_velvet_backdrop
            url == null -> null
            else -> ImageRequest.Builder(context).data(url).size(1280, 720)
                .apply { extras.set(IS_BACKDROP, true) }
                .build()
        }
    }
    Box(Modifier.fillMaxSize().background(colors.backgroundPrimary)) {
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(5.dp),
            )
            Box(Modifier.fillMaxSize().background(colors.scrim.copy(alpha = 0.54f)))
        }
    }
}

internal data class PlaybackHeading(
    val title: String,
    val season: Int?,
    val episode: Int?,
    val subtitle: String?,
    val quality: String?,
    val posterUrl: String?,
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
    val edge = colors.accentSecondary.copy(alpha = 0.6f)
    BoxWithConstraints(Modifier.fillMaxWidth(0.68f).aspectRatio(2f)) {
        // Keep the same proportions on TVs with different logical densities.
        val panelDensity =
            Density(constraints.maxWidth / PANEL_WIDTH, LocalDensity.current.fontScale)
        CompositionLocalProvider(LocalDensity provides panelDensity) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = LostFilmShapes.ExtraLarge,
                color = colors.backgroundSurface.copy(alpha = 0.85f),
                border = BorderStroke(1.5.dp, edge),
            ) {
                Column(Modifier.padding(horizontal = 25.dp)) {
                    Row(
                        Modifier.weight(1f).padding(top = 24.dp, bottom = 15.dp),
                        horizontalArrangement = Arrangement.spacedBy(22.dp),
                    ) {
                        LoadingPoster(heading, Modifier.fillMaxWidth(0.286f).fillMaxHeight())
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            VideoHeading(heading, Modifier.weight(0.44f))
                            if (error == null) {
                                LoadingStage(stage, percent, waitingForTail, Modifier.weight(0.32f))
                                TransferStats(stats, Modifier.weight(0.24f).padding(bottom = 8.dp))
                            } else {
                                ServerNotice(error.reason, Modifier.weight(0.56f))
                            }
                        }
                    }
                    HorizontalDivider(color = edge)
                    if (error == null) {
                        LoadingFooter(stats, Modifier.height(50.dp))
                    } else {
                        PlaybackErrorActions(error.onRetry, onBack)
                    }
                }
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
            color = colors.playbackAccent,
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
private fun LoadingPoster(heading: PlaybackHeading, modifier: Modifier) {
    val context = LocalContext.current
    val model = remember(context, heading.posterUrl, heading.season) {
        heading.posterUrl?.takeIf { it.isNotBlank() }?.let {
            ImageRequest.Builder(context).data(it).apply {
                heading.season?.let { season -> extras.set(EPISODE_POSTER_SEASON, season) }
            }.build()
        }
    }
    PosterImage(
        model = model,
        contentDescription = null,
        modifier = modifier.clip(LostFilmShapes.Medium)
            .background(LocalLostFilmColors.current.panelSurfaceStrong),
    )
}

@Composable
private fun VideoHeading(heading: PlaybackHeading, modifier: Modifier) {
    val colors = LocalLostFilmColors.current
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().weight(1.65f),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                heading.title,
                Modifier.weight(1f),
                color = colors.textPrimary,
                autoSize = TextAutoSize.StepBased(23.sp, 41.sp),
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!heading.quality.isNullOrBlank()) {
                Text(
                    heading.quality,
                    Modifier.widthIn(max = 130.dp)
                        .background(colors.playbackAccent.copy(alpha = 0.13f), LostFilmShapes.Small)
                        .border(1.dp, colors.playbackAccent, LostFilmShapes.Small)
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                    color = colors.playbackAccent,
                    autoSize = TextAutoSize.StepBased(14.sp, 21.sp),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (heading.season != null && heading.episode != null) {
            Text(
                stringResource(R.string.playback_episode, heading.season, heading.episode),
                Modifier.weight(1f),
                color = colors.textSecondary,
                autoSize = TextAutoSize.StepBased(14.sp, 23.sp),
                maxLines = 1,
            )
        }
        if (!heading.subtitle.isNullOrBlank()) {
            Text(
                heading.subtitle,
                Modifier.weight(1f),
                color = colors.textSecondary,
                autoSize = TextAutoSize.StepBased(15.sp, 22.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LoadingStage(stage: Int, percent: Int?, waitingForTail: Boolean, modifier: Modifier) {
    val colors = LocalLostFilmColors.current
    Column(modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(stage),
                Modifier.weight(1f),
                color = colors.textPrimary,
                autoSize = TextAutoSize.StepBased(16.sp, 25.sp),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            if (percent != null && percent in 1..99 && !waitingForTail) {
                Text(
                    "$percent%",
                    color = colors.playbackAccent,
                    autoSize = TextAutoSize.StepBased(16.sp, 32.sp),
                    maxLines = 1,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
        val track = colors.accentSecondary.copy(alpha = 0.48f)
        val bar = Modifier.fillMaxWidth().height(16.dp).clip(LostFilmShapes.Pill)
        if (percent == null || percent == 0 || waitingForTail) {
            LinearProgressIndicator(
                modifier = bar,
                color = colors.playbackAccent,
                trackColor = track,
            )
        } else {
            val progress by animateFloatAsState(percent.toFloat() / COMPLETE_PERCENT, tween(160))
            LinearProgressIndicator(
                progress = { progress },
                modifier = bar.background(track),
                color = colors.playbackAccent,
                trackColor = Color.Transparent,
                gapSize = 0.dp,
                drawStopIndicator = {},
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

internal val LostFilmColors.playbackAccent: Color
    get() = if (this == ClassicColors) Color(0xFFF5BB51) else accent

private const val PANEL_WIDTH = 696f
private const val COMPLETE_PERCENT = 100
