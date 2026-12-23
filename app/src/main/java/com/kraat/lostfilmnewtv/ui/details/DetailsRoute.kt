package com.kraat.lostfilmnewtv.ui.details

import android.app.Activity
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kraat.lostfilmnewtv.BuildConfig
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.parser.lostFilmArtworkUrl
import com.kraat.lostfilmnewtv.data.parser.lostFilmPortraitUrl
import com.kraat.lostfilmnewtv.platform.torrserve.StreamBufferException
import com.kraat.lostfilmnewtv.platform.torrserve.StreamProgress
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeActionHandler
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeLinkBuilder
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeOpenResult
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeTrace
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import com.kraat.lostfilmnewtv.playback.WatchedMarkingMode
import com.kraat.lostfilmnewtv.ui.components.LocalLostFilmBaseUrl
import com.kraat.lostfilmnewtv.ui.components.LocalViewing
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
fun DetailsRoute(
    detailsUrl: String,
    useVimuIntegration: Boolean = false,
    preferredPlaybackQuality: PlaybackQualityPreference = PlaybackQualityPreference.Q1080,
    watchedMarkingMode: WatchedMarkingMode = WatchedMarkingMode.AUTO,
    actionHandler: TorrServeActionHandler,
    linkBuilder: TorrServeLinkBuilder,
    viewModel: DetailsViewModel? = null,
    onMarkedWatched: (String) -> Unit = {},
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
        ((StreamProgress) -> Unit)?,
    ) -> TorrServeOpenResult = actionHandler::open,
) {
    val detailsViewModel: DetailsViewModel = viewModel ?: hiltViewModel()
    val playlist = if (useVimuIntegration) hiltViewModel<PlaylistViewModel>() else null
    val player =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            playlist?.returned(it)
        }
    val matrixClient =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (it.resultCode != Activity.RESULT_OK) detailsViewModel.clearPendingPlayback()
            playlist?.matrixReturned(it)
        }
    val state by detailsViewModel.uiState.collectAsStateWithLifecycle()
    val isAuthenticated = state.isAuthenticated
    val context = LocalContext.current
    val baseUrl = LocalLostFilmBaseUrl.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    // Возврат именно из внешнего плеера: VM сама решает, была ли зафиксирована точка
    // запуска плеера и достаточно ли длилась сессия. Случайные ON_RESUME (Home, сворачивание)
    // без предшествующего запуска ничего не отмечают.
    DisposableEffect(lifecycle, detailsViewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                detailsViewModel.onReturnedFromPlayback()
            }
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
                    optionNumber = index + 1,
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
    var percent by remember(detailsUrl) { mutableStateOf<Int?>(null) }
    var stats by remember(detailsUrl) { mutableStateOf<StreamProgress.Stats?>(null) }
    var waitingForTail by remember(detailsUrl) { mutableStateOf(false) }
    var isTorrServeBusy by remember(detailsUrl) { mutableStateOf(false) }
    var requestToken by remember(detailsUrl) { mutableIntStateOf(0) }
    var handledFavoriteContentVersion by remember(detailsUrl) { mutableIntStateOf(0) }
    var handledWatchedContentVersion by remember(detailsUrl) { mutableIntStateOf(0) }
    var inFlightJob by remember(detailsUrl) { mutableStateOf<Job?>(null) }

    LaunchedEffect(detailsUrl) { detailsViewModel.onStart() }
    if (BuildConfig.DEBUG) {
        val opened = remember(detailsUrl) { TimeSource.Monotonic.markNow() }
        LaunchedEffect(detailsUrl, state.details != null) {
            if (state.details != null) {
                val elapsed = opened.elapsedNow().inWholeMilliseconds
                runCatching {
                    android.util.Log.d("DetailsTiming", "contentReady elapsedMs=$elapsed")
                }
            }
        }
        LaunchedEffect(detailsUrl, playbackRow != null) {
            if (playbackRow != null) {
                val elapsed = opened.elapsedNow().inWholeMilliseconds
                runCatching {
                    android.util.Log.d("DetailsTiming", "playbackReady elapsedMs=$elapsed")
                }
            }
        }
    }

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

    val connectFailedText = stringResource(R.string.details_torrserve_connect_failed)
    val bufferFailedText = stringResource(R.string.playback_buffer_error)
    val openFailedText = stringResource(R.string.details_torrserve_open_failed)
    val saved = LocalViewing.current[state.details?.detailsUrl ?: detailsUrl]
    val handleOpenTorrServe: (
        String,
        String,
        Boolean,
    ) -> Unit = handleOpenTorrServe@{ rowId, url, restart ->
        if (isTorrServeBusy) return@handleOpenTorrServe
        val currentDetails = state.details
        val token = requestToken + 1
        requestToken = token
        torrServeMessage = null
        activeTorrServeRowId = rowId
        percent = null
        stats = null
        waitingForTail = false
        isTorrServeBusy = true
        inFlightJob?.cancel()
        val onProgress: (StreamProgress) -> Unit = { progress ->
            if (requestToken == token) {
                when (progress) {
                    is StreamProgress.Stats -> stats = progress
                    StreamProgress.WaitingForTail -> waitingForTail = true
                    is StreamProgress.Buffer -> percent = progress.percent
                }
            }
        }
        val trace = TorrServeTrace.startPlayback()
        inFlightJob = scope.launch(trace, start = CoroutineStart.UNDISPATCHED) {
            try {
                val title = currentDetails?.titleRu.orEmpty()
                val poster = currentDetails?.posterUrl?.let {
                    lostFilmPortraitUrl(it, baseUrl) ?: lostFilmArtworkUrl(it, baseUrl)
                }.orEmpty()
                val viaClient = playlist?.needsMatrixAddress() == true &&
                    actionHandler.openMatrixForResult(context, url, title, poster) {
                        matrixClient.launch(it)
                    }
                if (!viaClient && playlist != null && currentDetails != null) {
                    val launched = playlist.open(
                        request = PlaybackRequest(
                            currentDetails,
                            url,
                            preferredPlaybackQuality,
                            startFrom = if (restart) 0 else saved?.startFrom ?: 0,
                            restart = restart,
                        ),
                        onProgress = onProgress,
                        mark = { episodeUrl, id ->
                            if (detailsViewModel.markEpisodeWatched(episodeUrl, id) &&
                                episodeUrl != currentDetails.detailsUrl
                            ) {
                                onMarkedWatched(episodeUrl)
                                onChannelContentChanged()
                            }
                        },
                        launch = { player.launch(it) },
                    )
                    if (launched) {
                        trace.event("ViMu: launch requested")
                        return@launch
                    }
                    trace.event("ViMu integration skipped or failed")
                }
                val result = if (viaClient) {
                    TorrServeOpenResult.Success
                } else {
                    openTorrServe(context, url, title, poster, onProgress)
                }
                trace.launchResult(result)
                val message = when (result) {
                    TorrServeOpenResult.Success -> {
                        val playEpisodeId = currentDetails?.playEpisodeId
                        if (playEpisodeId != null && requestToken == token) {
                            // Отметка — только после возврата из плеера (см. onReturnedFromPlayback).
                            // Здесь лишь фиксируем сам запуск.
                            when (watchedMarkingMode) {
                                WatchedMarkingMode.AUTO ->
                                    detailsViewModel.onPlaybackLaunched(
                                        currentDetails.detailsUrl,
                                        playEpisodeId,
                                    )
                                WatchedMarkingMode.DISABLED -> Unit
                            }
                        }
                        null
                    }
                    TorrServeOpenResult.BufferError -> TorrServeMessage(rowId, bufferFailedText)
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
            } catch (_: StreamBufferException) {
                if (requestToken ==
                    token
                ) {
                    torrServeMessage = TorrServeMessage(rowId, bufferFailedText)
                }
            } finally {
                if (!isActive) trace.event("Launch: cancelled")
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
        onSeriesOverviewClick = { onOpenSeriesOverview(state.details?.detailsUrl ?: detailsUrl) },
        onSeriesGuideClick = { onOpenSeriesGuide(state.details?.detailsUrl ?: detailsUrl) },
        onAuthClick = onAuthClick,
        onOpenTorrServe = { id, url -> handleOpenTorrServe(id, url, false) },
        onRestart = { playbackRow?.let { handleOpenTorrServe(it.rowId, it.url, true) } },
    )

    if (isTorrServeBusy) {
        PlaybackLoadingDialog(
            stats = stats,
            waitingForTail = waitingForTail,
            details = state.details,
            percent = percent,
            quality = supportedTorrentRows.find { it.rowId == activeTorrServeRowId }?.label,
            onCancel = { inFlightJob?.cancel() },
        )
    }
}
