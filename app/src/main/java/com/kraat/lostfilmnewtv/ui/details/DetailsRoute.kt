package com.kraat.lostfilmnewtv.ui.details

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.parser.lostFilmArtworkUrl
import com.kraat.lostfilmnewtv.data.parser.lostFilmPortraitUrl
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeActionHandler
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeLinkBuilder
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeOpenResult
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import com.kraat.lostfilmnewtv.playback.WatchedMarkingMode
import com.kraat.lostfilmnewtv.ui.components.LocalLostFilmBaseUrl
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun DetailsRoute(
    detailsUrl: String,
    preferredPlaybackQuality: PlaybackQualityPreference = PlaybackQualityPreference.Q1080,
    watchedMarkingMode: WatchedMarkingMode = WatchedMarkingMode.AUTO,
    actionHandler: TorrServeActionHandler,
    linkBuilder: TorrServeLinkBuilder,
    viewModel: DetailsViewModel? = null,
    onMarkedWatched: (String) -> Unit = {},
    onWatchedStateChanged: (String, Boolean) -> Unit = { _, _ -> },
    onOpenMovieOverview: (String) -> Unit = {},
    onOpenSeriesOverview: (String) -> Unit = {},
    onOpenSeriesGuide: (String) -> Unit = {},
    onAuthClick: () -> Unit = {},
    onFavoriteContentChanged: (String, Boolean) -> Unit = { _, _ -> },
    onChannelContentChanged: suspend () -> Unit = {},
    openTorrServe: suspend (
        Context,
        String,
        String,
        String,
    ) -> TorrServeOpenResult = actionHandler::open,
) {
    val detailsViewModel: DetailsViewModel = viewModel ?: hiltViewModel()
    val state by detailsViewModel.uiState.collectAsStateWithLifecycle()
    val isAuthenticated = state.isAuthenticated
    val context = LocalContext.current
    val baseUrl = LocalLostFilmBaseUrl.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumeCount by remember(lifecycle) { mutableIntStateOf(0) }
    var pendingWatchedPrompt by remember(detailsUrl, lifecycle) {
        mutableStateOf<PendingWatchedPrompt?>(null)
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeCount++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val supportedTorrentRows =
        remember(state.details?.torrentLinks, detailsUrl, linkBuilder, preferredPlaybackQuality) {
            state.details?.torrentLinks.orEmpty().mapIndexed { index, link ->
                DetailsTorrentRowUiModel(
                    rowId = "$detailsUrl-$index",
                    label = link.label,
                    url = link.url,
                    isTorrServeSupported = linkBuilder.supportsSource(link.url),
                )
            }.filter { it.isTorrServeSupported }
        }
    val playbackRow = remember(supportedTorrentRows, preferredPlaybackQuality) {
        resolvePreferredTorrentRow(preferredPlaybackQuality, supportedTorrentRows)
    }

    var torrServeMessage by remember(detailsUrl) { mutableStateOf<TorrServeMessage?>(null) }
    var activeTorrServeRowId by remember(detailsUrl) { mutableStateOf<String?>(null) }
    var isTorrServeBusy by remember(detailsUrl) { mutableStateOf(false) }
    var requestToken by remember(detailsUrl) { mutableIntStateOf(0) }
    var handledFavoriteContentVersion by remember(detailsUrl) { mutableIntStateOf(0) }
    var handledWatchedContentVersion by remember(detailsUrl) { mutableIntStateOf(0) }
    var inFlightJob by remember(detailsUrl) { mutableStateOf<Job?>(null) }

    LaunchedEffect(detailsUrl) { detailsViewModel.onStart() }

    LaunchedEffect(state.favoriteContentVersion) {
        if (state.favoriteContentVersion > handledFavoriteContentVersion) {
            handledFavoriteContentVersion = state.favoriteContentVersion
            val currentDetails = state.details
            val isFavorite = currentDetails?.isFavorite
            if (currentDetails != null && isFavorite != null) {
                onFavoriteContentChanged(currentDetails.detailsUrl, isFavorite)
            }
        }
    }
    val watchedDetailsUrl = state.details?.detailsUrl
    LaunchedEffect(watchedDetailsUrl, state.isWatched) {
        val isWatched = state.isWatched
        if (watchedDetailsUrl != null && isWatched != null) {
            onWatchedStateChanged(watchedDetailsUrl, isWatched)
        }
    }

    LaunchedEffect(state.watchedContentVersion) {
        if (state.watchedContentVersion > handledWatchedContentVersion) {
            handledWatchedContentVersion = state.watchedContentVersion
            val currentDetails = state.details
            val isWatched = state.isWatched
            if (currentDetails != null && isWatched != null) {
                if (isWatched) onMarkedWatched(currentDetails.detailsUrl)
                onChannelContentChanged()
            }
        }
    }

    DisposableEffect(detailsUrl) {
        onDispose {
            requestToken += 1
            inFlightJob?.cancel()
            inFlightJob = null
        }
    }

    suspend fun markWatched(detailsUrl: String, playEpisodeId: String) {
        if (detailsViewModel.markEpisodeWatched(detailsUrl, playEpisodeId)) {
            onMarkedWatched(detailsUrl)
            onChannelContentChanged()
        }
    }

    val connectFailedText = stringResource(R.string.details_torrserve_connect_failed)
    val openFailedText = stringResource(R.string.details_torrserve_open_failed)
    val handleOpenTorrServe: (String, String) -> Unit = handleOpenTorrServe@{ rowId, url ->
        if (isTorrServeBusy) return@handleOpenTorrServe
        val currentDetails = state.details
        pendingWatchedPrompt = null
        val token = requestToken + 1
        requestToken = token
        torrServeMessage = null
        activeTorrServeRowId = rowId
        isTorrServeBusy = true
        inFlightJob?.cancel()
        inFlightJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val message = when (
                    openTorrServe(
                        context,
                        url,
                        currentDetails?.titleRu.orEmpty(),
                        currentDetails?.posterUrl?.let {
                            lostFilmPortraitUrl(it, baseUrl)
                                ?: lostFilmArtworkUrl(it, baseUrl)
                        }.orEmpty(),
                    )
                ) {
                    TorrServeOpenResult.Success -> {
                        val playEpisodeId = currentDetails?.playEpisodeId
                        if (playEpisodeId != null && requestToken == token) {
                            when (watchedMarkingMode) {
                                WatchedMarkingMode.AUTO -> launch {
                                    markWatched(currentDetails.detailsUrl, playEpisodeId)
                                }
                                WatchedMarkingMode.ASK_AFTER_RETURN -> {
                                    if (isAuthenticated && state.isWatched != true) {
                                        pendingWatchedPrompt = PendingWatchedPrompt(
                                            currentDetails.detailsUrl,
                                            playEpisodeId,
                                            resumeCount,
                                        )
                                    }
                                }
                                WatchedMarkingMode.DISABLED -> Unit
                            }
                        }
                        null
                    }
                    TorrServeOpenResult.Unavailable -> TorrServeMessage(
                        rowId,
                        connectFailedText,
                    )
                    TorrServeOpenResult.LaunchError -> TorrServeMessage(
                        rowId,
                        openFailedText,
                    )
                }
                if (requestToken == token) torrServeMessage = message
            } finally {
                if (requestToken == token) {
                    isTorrServeBusy = false
                    activeTorrServeRowId = null
                    inFlightJob = null
                }
            }
        }
    }

    DetailsScreen(
        state = state,
        isAuthenticated = isAuthenticated,
        availableTorrentRowsCount = supportedTorrentRows.size,
        playbackRow = playbackRow,
        torrentRows = supportedTorrentRows,
        torrServeMessage = torrServeMessage,
        activeTorrServeRowId = activeTorrServeRowId,
        isTorrServeBusy = isTorrServeBusy,
        onRetry = detailsViewModel::onRetry,
        onWatchedClick = detailsViewModel::onWatchedClick,
        onFavoriteClick = detailsViewModel::onFavoriteClick,
        onMovieOverviewClick = { onOpenMovieOverview(detailsUrl) },
        onSeriesOverviewClick = { onOpenSeriesOverview(detailsUrl) },
        onSeriesGuideClick = { onOpenSeriesGuide(detailsUrl) },
        onAuthClick = onAuthClick,
        onOpenTorrServe = handleOpenTorrServe,
    )

    val prompt = pendingWatchedPrompt
    if (prompt != null &&
        resumeCount > prompt.resumeCountAtLaunch &&
        isAuthenticated &&
        state.isWatched != true
    ) {
        WatchedPromptDialog(
            onDismiss = { pendingWatchedPrompt = null },
            onConfirm = {
                if (pendingWatchedPrompt == prompt) {
                    pendingWatchedPrompt = null
                    scope.launch { markWatched(prompt.detailsUrl, prompt.playEpisodeId) }
                }
            },
        )
    }
}

private data class PendingWatchedPrompt(
    val detailsUrl: String,
    val playEpisodeId: String,
    val resumeCountAtLaunch: Int,
)
