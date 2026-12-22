package com.kraat.lostfilmnewtv.ui.details

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.ui.components.LocalViewing
import com.kraat.lostfilmnewtv.ui.components.resolveArtworkForDisplay
import com.kraat.lostfilmnewtv.ui.home.HintLine
import com.kraat.lostfilmnewtv.ui.theme.BackgroundPrimary
import com.kraat.lostfilmnewtv.ui.theme.DetailsBackgroundMid
import com.kraat.lostfilmnewtv.ui.theme.DetailsBackgroundTop
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors

internal val DetailsPosterWidth = 242.dp

internal object DetailsTypography {
    val title = 30.sp
    val titleLine = 35.sp
    val episodeTitle = 22.sp
    val episodeTitleLine = 25.sp
    val description = 15.sp
    val descriptionLine = 22.sp
    val chip = 14.sp
    val chipLine = 17.sp
    val status = 15.sp
    val statusLine = 19.sp
    val action = 13.sp
    val primaryAction = 14.sp
    val actionLine = 17.sp
    val panelTitle = 16.sp
    val error = 18.sp
}

@Composable
fun DetailsScreen(
    state: DetailsUiState,
    isAuthenticated: Boolean,
    onRetry: () -> Unit,
    onWatchedClick: () -> Unit = {},
    onFavoriteClick: () -> Unit = {},
    onMovieOverviewClick: () -> Unit = {},
    onSeriesOverviewClick: () -> Unit = {},
    onSeriesGuideClick: () -> Unit = {},
    onAuthClick: () -> Unit = {},
) {
    val context = LocalContext.current
    val torrentRows = state.details?.toTorrentRows().orEmpty()

    DetailsScreen(
        state = state,
        isAuthenticated = isAuthenticated,
        availableTorrentRowsCount = torrentRows.size,
        playbackRow = torrentRows.firstOrNull(),
        torrentRows = torrentRows,
        torrServeMessage = null,
        activeTorrServeRowId = null,
        isTorrServeBusy = false,
        onRetry = onRetry,
        onWatchedClick = onWatchedClick,
        onFavoriteClick = onFavoriteClick,
        onMovieOverviewClick = onMovieOverviewClick,
        onSeriesOverviewClick = onSeriesOverviewClick,
        onSeriesGuideClick = onSeriesGuideClick,
        onAuthClick = onAuthClick,
        onOpenTorrServe = { _, url ->
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
        },
    )
}

@Composable
fun DetailsScreen(
    state: DetailsUiState,
    isAuthenticated: Boolean,
    availableTorrentRowsCount: Int,
    playbackRow: DetailsTorrentRowUiModel?,
    torrServeMessage: TorrServeMessage?,
    activeTorrServeRowId: String?,
    isTorrServeBusy: Boolean,
    onRetry: () -> Unit,
    onWatchedClick: () -> Unit = {},
    onFavoriteClick: () -> Unit = {},
    onMovieOverviewClick: () -> Unit = {},
    onSeriesOverviewClick: () -> Unit = {},
    onSeriesGuideClick: () -> Unit = {},
    onAuthClick: () -> Unit = {},
    onOpenTorrServe: (String, String) -> Unit,
    torrentRows: List<DetailsTorrentRowUiModel> = emptyList(),
    onRestart: () -> Unit = {},
) {
    when {
        state.errorMessage != null -> DetailsErrorState(
            message = state.errorMessage,
            onRetry = onRetry,
        )
        state.isLoading && state.details == null -> DetailsLoadingState()
        else -> ContentState(
            onRestart = onRestart,
            state = state,
            isAuthenticated = isAuthenticated,
            availableTorrentRowsCount = availableTorrentRowsCount,
            playbackRow = playbackRow,
            torrServeMessage = torrServeMessage,
            activeTorrServeRowId = activeTorrServeRowId,
            isTorrServeBusy = isTorrServeBusy,
            onWatchedClick = onWatchedClick,
            onFavoriteClick = onFavoriteClick,
            onMovieOverviewClick = onMovieOverviewClick,
            onSeriesOverviewClick = onSeriesOverviewClick,
            onSeriesGuideClick = onSeriesGuideClick,
            onAuthClick = onAuthClick,
            onOpenTorrServe = onOpenTorrServe,
            torrentRows = torrentRows,
        )
    }
}

@Composable
private fun ContentState(
    onRestart: () -> Unit,
    state: DetailsUiState,
    isAuthenticated: Boolean,
    availableTorrentRowsCount: Int,
    playbackRow: DetailsTorrentRowUiModel?,
    torrServeMessage: TorrServeMessage?,
    activeTorrServeRowId: String?,
    isTorrServeBusy: Boolean,
    onWatchedClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onMovieOverviewClick: () -> Unit,
    onSeriesOverviewClick: () -> Unit,
    onSeriesGuideClick: () -> Unit,
    onAuthClick: () -> Unit,
    onOpenTorrServe: (String, String) -> Unit,
    torrentRows: List<DetailsTorrentRowUiModel>,
) {
    val details = state.details
    val stageUi = buildDetailsStageUi(
        state = state,
        isAuthenticated = isAuthenticated,
        availableTorrentRowsCount = availableTorrentRowsCount,
        playbackRow = playbackRow,
        activeTorrServeRowId = activeTorrServeRowId,
        isTorrServeBusy = isTorrServeBusy,
        torrServeMessageText = torrServeMessage?.text,
        torrentRows = torrentRows,
        labels = DetailsStageLabels(
            season = stringResource(R.string.details_season_number),
            episode = stringResource(R.string.details_episode_number),
            nextEpisode = stringResource(R.string.details_next_episode),
            nextEpisodeLowercase = stringResource(R.string.details_next_episode_lowercase),
        ),
    )

    val context = LocalContext.current
    val watchedStatusText = state.watchedStatusMessageRes?.let { stringResource(it) }
    LaunchedEffect(watchedStatusText) {
        watchedStatusText?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
        }
    }
    val favoriteStatusText = state.favoriteStatusMessageRes?.let { stringResource(it) }
    LaunchedEffect(favoriteStatusText) {
        favoriteStatusText?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(detailsBackgroundBrush()),
    ) {
        BackgroundPoster(details = details)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 44.dp, top = 44.dp, end = 48.dp, bottom = 40.dp),
        ) {
            DetailsHeroStage(
                onRestart = onRestart,
                details = details,
                stageUi = stageUi,
                onWatchedClick = onWatchedClick,
                onFavoriteClick = onFavoriteClick,
                onMovieOverviewClick = onMovieOverviewClick,
                onSeriesOverviewClick = onSeriesOverviewClick,
                onSeriesGuideClick = onSeriesGuideClick,
                onAuthClick = onAuthClick,
                onOpenTorrServe = { rowId ->
                    val row = playbackRow?.takeIf { it.rowId == rowId }
                        ?: torrentRows.firstOrNull { it.rowId == rowId }
                    if (row != null) onOpenTorrServe(row.rowId, row.url)
                },
            )
        }
        if (stageUi.primaryAction.rowId != null &&
            details?.let { LocalViewing.current[it.detailsUrl] } != null
        ) {
            HintLine(
                label = stringResource(R.string.resume_restart_hint),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 9.dp),
            )
        }
        Column(
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 16.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (state.showStaleBanner) {
                DetailsStatusPanel(
                    text = stringResource(R.string.details_stale_data),
                    modifier = Modifier.testTag("details-stale-banner"),
                )
            }
            stageUi.playbackStatus?.let { DetailsStatusPanel(text = it, isError = true) }
            if (state.hasFailedWatchedMark) {
                DetailsStatusPanel(
                    text = stringResource(R.string.details_watched_mark_failed),
                    modifier = Modifier.testTag("details-watched-mark-failed"),
                    isError = true,
                )
            }
        }
    }
}

@Composable
private fun BackgroundPoster(details: ReleaseDetails?) {
    val context = LocalContext.current
    Box(modifier = Modifier.fillMaxSize()) {
        val isMovie = details?.kind == ReleaseKind.MOVIE
        val backgroundImage = resolveArtworkForDisplay(details?.backdropUrl)
            ?: resolveArtworkForDisplay(details?.posterUrl.takeIf { isMovie })
        if (backgroundImage != null) {
            val request = remember(context, backgroundImage) {
                ImageRequest.Builder(context)
                    .data(backgroundImage)
                    .size(1280, 720)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                alpha = if (isMovie) 0.68f else 0.40f,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (isMovie) {
                        Brush.verticalGradient(
                            0.43f to Color.Transparent,
                            1f to BackgroundPrimary.copy(alpha = 0.82f),
                        )
                    } else {
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.36f to DetailsBackgroundMid.copy(alpha = 0.7f),
                            1f to BackgroundPrimary,
                        )
                    },
                ),
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (isMovie) {
                        Brush.horizontalGradient(
                            0f to LocalLostFilmColors.current.scrim.copy(alpha = 0.949f),
                            0.48f to LocalLostFilmColors.current.scrim.copy(alpha = 0.8039f),
                            1f to LocalLostFilmColors.current.scrim.copy(alpha = 0.149f),
                        )
                    } else {
                        Brush.horizontalGradient(
                            0f to LocalLostFilmColors.current.scrim.copy(alpha = 0.82f),
                            0.57f to LocalLostFilmColors.current.scrim.copy(alpha = 0.52f),
                            1f to LocalLostFilmColors.current.scrim.copy(alpha = 0.22f),
                        )
                    },
                ),
        )
    }
}

@Composable
internal fun detailsBackgroundBrush(): Brush = Brush.verticalGradient(
    0f to DetailsBackgroundTop,
    0.35f to DetailsBackgroundMid,
    1f to BackgroundPrimary,
)
