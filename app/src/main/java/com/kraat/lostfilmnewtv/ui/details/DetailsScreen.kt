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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.components.LocalViewing
import com.kraat.lostfilmnewtv.ui.components.TvErrorEvent
import com.kraat.lostfilmnewtv.ui.components.TvErrorPanel
import com.kraat.lostfilmnewtv.ui.components.TvTransientError
import com.kraat.lostfilmnewtv.ui.home.HintLine
import com.kraat.lostfilmnewtv.ui.home.HomeBackdrop
import com.kraat.lostfilmnewtv.ui.theme.BackgroundPrimary
import com.kraat.lostfilmnewtv.ui.theme.DetailsBackgroundMid
import com.kraat.lostfilmnewtv.ui.theme.DetailsBackgroundTop

internal val DetailsWatchWidth = 196.dp
internal val DetailsActionHeight = 60.dp

internal object DetailsTypography {
    val title = 36.sp
    val titleLine = 42.sp
    val episodeTitle = 25.sp
    val episodeTitleLine = 30.sp
    val description = 17.sp
    val descriptionLine = 24.sp
    val chip = 17.sp
    val chipLine = 22.sp
    val status = 15.sp
    val statusLine = 19.sp
    val action = 15.sp
    val primaryAction = 19.sp
    val actionLine = 22.sp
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

    DetailsStatusToasts(state)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(detailsBackgroundBrush()),
    ) {
        HomeBackdrop(
            backdropPath = details?.backdropUrl ?: details?.posterUrl,
            expandedMenu = false,
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 44.dp, top = 26.dp, end = 48.dp, bottom = 40.dp),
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
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 24.dp, end = 48.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (state.showStaleBanner) {
                DetailsStatusPanel(
                    text = stringResource(R.string.details_stale_data),
                    modifier = Modifier.testTag("details-stale-banner"),
                )
            }
            DetailsTransientError(state)
            stageUi.playbackStatus?.let { TvErrorPanel(it) }
            if (state.hasFailedWatchedMark) {
                TvErrorPanel(
                    text = stringResource(R.string.details_watched_mark_failed),
                    modifier = Modifier.testTag("details-watched-mark-failed"),
                )
            }
        }
    }
}

@Composable
private fun DetailsStatusToasts(state: DetailsUiState) {
    val context = LocalContext.current
    val watched = state.watchedStatusMessageRes
    val favorite = state.favoriteStatusMessageRes
    LaunchedEffect(watched) {
        if (watched == R.string.details_marked_watched ||
            watched == R.string.details_marked_unwatched
        ) {
            Toast.makeText(context, watched, Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(favorite) {
        if (favorite == R.string.details_added_to_favorites ||
            favorite == R.string.details_removed_from_favorites ||
            favorite == R.string.details_sign_in_required_short
        ) {
            Toast.makeText(context, favorite, Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
private fun DetailsTransientError(state: DetailsUiState) {
    val message = state.transientErrorRes?.let { stringResource(it) }
    var consumed by rememberSaveable { mutableStateOf<Long?>(null) }
    var event by remember { mutableStateOf<TvErrorEvent?>(null) }
    LaunchedEffect(state.errorVersion, state.transientErrorRes) {
        if (message == null) {
            event = null
        } else if (consumed != state.errorVersion) {
            consumed = state.errorVersion
            event = TvErrorEvent(message)
        }
    }
    TvTransientError(event) { event = null }
}

@Composable
internal fun detailsBackgroundBrush(): Brush = Brush.verticalGradient(
    0f to DetailsBackgroundTop,
    0.35f to DetailsBackgroundMid,
    1f to BackgroundPrimary,
)
