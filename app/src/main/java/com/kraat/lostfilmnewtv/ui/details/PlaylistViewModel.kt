package com.kraat.lostfilmnewtv.ui.details

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.ActivityResult
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode
import com.kraat.lostfilmnewtv.data.repository.DetailsResult
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult
import com.kraat.lostfilmnewtv.platform.torrserve.ServerEndpoint
import com.kraat.lostfilmnewtv.platform.torrserve.StreamPreparation
import com.kraat.lostfilmnewtv.platform.torrserve.StreamProgress
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeActionHandler
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClient
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeLinkBuilder
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeOpenResult
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeTrace
import com.kraat.lostfilmnewtv.platform.torrserve.TorrentFile
import com.kraat.lostfilmnewtv.platform.torrserve.TorrentServerClient
import com.kraat.lostfilmnewtv.platform.torrserve.awaitLastPieces
import com.kraat.lostfilmnewtv.platform.torrserve.keepPreload
import com.kraat.lostfilmnewtv.platform.torrserve.observePlayback
import com.kraat.lostfilmnewtv.platform.torrserve.preloadedStream
import com.kraat.lostfilmnewtv.platform.torrserve.serverFailure
import com.kraat.lostfilmnewtv.playback.MatrixStream
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import com.kraat.lostfilmnewtv.playback.PlaylistServer
import com.kraat.lostfilmnewtv.playback.PlaylistService
import com.kraat.lostfilmnewtv.playback.PositionTracker
import com.kraat.lostfilmnewtv.playback.StreamResponse
import com.kraat.lostfilmnewtv.playback.ViewingProgress
import com.kraat.lostfilmnewtv.playback.WatchedMarkingMode
import com.kraat.lostfilmnewtv.playback.learnMatrixAddress
import com.kraat.lostfilmnewtv.playback.playlistFrom
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl

private const val VIMU = "net.gtvbox.videoplayer"
private const val VIMU_ERROR = 4

internal data class PlaybackRequest(
    val selected: ReleaseDetails,
    val url: String,
    val quality: PlaybackQualityPreference,
    val startFrom: Int,
    val restart: Boolean,
)

internal data class PlaylistSource(
    val details: ReleaseDetails,
    val url: String,
    val metadata: PlaylistMetadata?,
    val label: String? = null,
    val media: PlaylistMedia.Item? = null,
)

internal class PlaylistEpisode(val item: SeriesGuideEpisode, val metadata: PlaylistMetadata) {
    var media: PlaylistMedia.Item? = null

    @Volatile
    var preloaded: PreloadedEpisode? = null
}

internal class PreloadedEpisode(val details: ReleaseDetails, val hash: String, val index: Int = 1)

internal class PlaylistSources @Inject constructor(
    private val repository: LostFilmRepository,
    private val handler: TorrServeActionHandler,
    private val links: TorrServeLinkBuilder,
    private val matrix: TorrentServerClient,
    private val streams: MatrixStream,
    private val mirror: LostFilmBaseUrl,
) {
    private suspend fun nextSource(
        episode: PlaylistEpisode,
        quality: PlaybackQualityPreference,
    ): PlaylistSource? {
        val details = load(episode.item) ?: return null
        return select(details, quality)?.let {
            PlaylistSource(details, it.url, episode.metadata, it.label, episode.media)
        }
    }

    private suspend fun reuse(
        endpoint: ServerEndpoint,
        candidate: PreloadedEpisode,
    ): StreamResponse? {
        val url = matrix.preloadedStream(endpoint, candidate.hash, candidate.index) ?: return null
        return try {
            streams.prepare(url, endpoint.authorization)
        } catch (_: IOException) {
            null
        }
    }

    suspend fun prepareNext(
        episode: PlaylistEpisode,
        quality: PlaybackQualityPreference,
        endpoint: ServerEndpoint,
        loading: PlaylistLoading?,
        ready: (ReleaseDetails, String) -> Unit,
    ): StreamResponse? {
        val candidate = episode.preloaded
        if (candidate != null) {
            val response = reuse(endpoint, candidate)
            if (response != null) {
                coroutineContext[TorrServeTrace]?.event("Playlist: reused preload")
                episode.media?.select(TorrentFile(candidate.hash, candidate.index))
                ready(candidate.details, candidate.hash)
                return response
            }
            coroutineContext[TorrServeTrace]?.event("Playlist: regular preparation")
        }
        return prepareRegular(episode, quality, endpoint, loading, ready)
    }

    private suspend fun prepareRegular(
        episode: PlaylistEpisode,
        quality: PlaybackQualityPreference,
        endpoint: ServerEndpoint,
        loading: PlaylistLoading?,
        ready: (ReleaseDetails, String) -> Unit,
    ): StreamResponse? {
        val item = episode.item
        loading?.begin(item)
        try {
            val source = nextSource(episode, quality) ?: return null
            loading?.change(item) {
                it.copy(
                    quality = source.label,
                    posterUrl = episode.metadata.poster(source.details.posterUrl, mirror.get()),
                )
            }
            val progress: ((StreamProgress) -> Unit)? = loading?.let { tracker ->
                { event -> tracker.change(item) { it.progress(event) } }
            }
            return prepare(endpoint, source, progress, { ready(source.details, it) }) {
                loading?.change(item) { it.copy(connecting = true) }
            }
        } finally {
            loading?.change(item) { null }
        }
    }

    private suspend fun load(episode: SeriesGuideEpisode): ReleaseDetails? {
        val result =
            repository.loadDetails(episode.detailsUrl) as? DetailsResult.Success ?: return null
        return result.details.takeIf { it.torrentLinks.isNotEmpty() }
            ?: repository.refreshPlayback(result.details)
    }

    private fun select(
        details: ReleaseDetails,
        quality: PlaybackQualityPreference,
    ): DetailsTorrentRowUiModel? {
        val rows = details.torrentLinks.mapIndexedNotNull { index, link ->
            if (!links.supportsSource(link.url)) return@mapIndexedNotNull null
            DetailsTorrentRowUiModel(
                rowId = index.toString(),
                label = link.label,
                optionNumber = index + 1,
                url = link.url,
                isTorrServeSupported = true,
            )
        }
        return resolvePreferredTorrentRow(quality, rows)
    }

    suspend fun preload(
        endpoint: ServerEndpoint,
        hash: String,
        episode: PlaylistEpisode,
        quality: PlaybackQualityPreference,
    ) {
        try {
            matrix.awaitLastPieces(endpoint, hash)
            coroutineContext[TorrServeTrace]?.event("Playlist: preload started")
            val source = nextSource(episode, quality) ?: return
            val link = links.build(source.url)
                ?.let { handler.serverLink(endpoint.client, it) } ?: return
            val file = matrix.preloadNext(
                endpoint,
                link,
                episode.metadata.matrixTitle,
                episode.metadata.poster(source.details.posterUrl, mirror.get()),
            )
            if (file != null) {
                coroutineContext[TorrServeTrace]?.event("Playlist: preload ready")
                episode.preloaded = PreloadedEpisode(source.details, file.hash, file.index)
                matrix.keepPreload(endpoint, file.hash)
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            coroutineContext[TorrServeTrace]?.event("Playlist: optional preload failed")
        } finally {
            episode.preloaded = null
        }
    }

    suspend fun prepare(
        endpoint: ServerEndpoint,
        source: PlaylistSource,
        progress: ((StreamProgress) -> Unit)?,
        ready: (String) -> Unit,
        onConnecting: () -> Unit = {},
    ): StreamResponse? {
        val (details, url, metadata) = source
        val link = links.build(url)?.let { handler.serverLink(endpoint.client, it) } ?: return null
        onConnecting()
        val baseUrl = mirror.get()
        val media = source.media
        val report: ((StreamProgress) -> Unit)? = progress?.let { emit ->
            { event -> emit(media?.report(event) ?: event) }
        }
        val stream = matrix.prepareStream(
            endpoint,
            link,
            metadata?.matrixTitle ?: "[LF] ${details.titleRu}",
            metadata?.poster(details.posterUrl, baseUrl)
                ?: matrixPoster(details.posterUrl, baseUrl).orEmpty(),
            StreamPreparation(report) { media?.select(it) },
        )
        return stream?.let {
            val response = streams.prepare(it, endpoint.authorization)
            it.toHttpUrl().queryParameter("link")?.let(ready)
            response
        }
    }
}

private fun playerIntent(context: Context): Pair<Intent, Boolean>? {
    val video = Intent(Intent.ACTION_VIEW)
        .setDataAndType(Uri.parse("http://127.0.0.1/stream"), "video/*")
    val preferred = video.resolveActivity(context.packageManager)?.packageName
    if (preferred != null && preferred != "android" && preferred != VIMU) return null
    return Intent(Intent.ACTION_VIEW).setPackage(VIMU)
        .setDataAndType(Uri.parse("http://127.0.0.1/"), "application/vnd.gtvbox.filelist")
        .takeIf { it.resolveActivity(context.packageManager) != null }
        ?.let { it to (preferred == VIMU) }
}

private suspend fun LostFilmRepository.playlistEpisodes(
    selected: ReleaseDetails,
    preferences: PlaybackPreferencesStore,
): List<PlaylistEpisode> {
    val season = selected.seasonNumber
    val number = selected.episodeNumber
    val auto = selected.kind == ReleaseKind.SERIES && preferences.readAutoNext()
    if (!auto || season == null || number == null) return emptyList()
    val result = loadSeriesGuide(selected.detailsUrl)
    val guide = (result as? SeriesGuideResult.Success)?.guide
    return guide?.playlistFrom(season, number)?.map {
        PlaylistEpisode(it, PlaylistMetadata(guide, it))
    }.orEmpty()
}

private suspend fun TorrentServerClient.endpointFor(
    preferences: PlaybackPreferencesStore,
    items: List<PlaylistEpisode>,
    preferred: Boolean,
): ServerEndpoint? {
    if (!preferred && items.size < 2) return null
    return detect(
        preferences.readTorrServeBaseUrl(),
        preferences::readMatrixAuthorization,
    )?.takeIf { it.client == TorrServeClient.MATRIX }
}

@HiltViewModel
internal class PlaylistViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: PlaybackPreferencesStore,
    private val repository: LostFilmRepository,
    private val matrix: TorrentServerClient,
    private val sources: PlaylistSources,
    private val viewing: ViewingProgress,
) : ViewModel() {
    private val service = Intent(context, PlaylistService::class.java)
    private var overlay: PlaylistOverlay? = null
    private var overlayJob: Job? = null
    private var media: PlaylistMedia? = null
    private var server: PlaylistServer? = null
    private var finish: ((ActivityResult) -> Unit)? = null

    private var addressCheck: Job? = null

    suspend fun needsMatrixAddress(): Boolean {
        addressCheck?.join()
        return preferences.needsMatrixAddress()
    }

    fun matrixReturned(result: ActivityResult, onError: (Int) -> Unit) {
        addressCheck = viewModelScope.launch {
            val saved = learnMatrixAddress(result, preferences, matrix)
            if (saved) {
                Toast.makeText(context, R.string.matrix_address_saved, Toast.LENGTH_LONG).show()
            } else if (preferences.needsMatrixAddress()) {
                onError(R.string.matrix_address_retry)
            }
        }
    }

    private fun loading(title: String): PlaylistLoading? {
        if (!Settings.canDrawOverlays(context)) return null
        val panel = PlaylistOverlay(context, preferences.readAppTheme(), title)
        overlay = panel
        return PlaylistLoading().also { tracker ->
            overlayJob = viewModelScope.launch { tracker.state.collect(panel::render) }
        }
    }

    private suspend fun prepare(
        request: PlaybackRequest,
        player: Pair<Intent, Boolean>,
        onProgress: (StreamProgress) -> Unit,
        mark: suspend (String, String) -> Unit,
    ): TorrServeOpenResult? {
        val trace = coroutineContext[TorrServeTrace]
        trace?.event("Playlist: resolving episodes")
        val items = repository.playlistEpisodes(request.selected, preferences)
        trace?.event("Playlist: episodes resolved, count=${items.size}")
        val endpoint = matrix.endpointFor(preferences, items, player.second) ?: return null
        val session = PlaylistMedia(matrix, endpoint, preferences, request)
        media = session
        return startPlaylist(session, items, player.first, onProgress, mark)
    }

    private suspend fun startPlaylist(
        session: PlaylistMedia,
        items: List<PlaylistEpisode>,
        intent: Intent,
        onProgress: (StreamProgress) -> Unit,
        mark: suspend (String, String) -> Unit,
    ): TorrServeOpenResult {
        val trace = coroutineContext[TorrServeTrace]
        val endpoint = session.endpoint
        val request = session.request
        val selected = request.selected
        val names =
            ArrayList(items.map { it.metadata.vimuTitle }.ifEmpty { listOf(selected.titleRu) })
        val hashes = ConcurrentHashMap<Int, String>()
        val source = PlaylistSource(
            selected,
            request.url,
            items.firstOrNull()?.metadata,
            media = session.Item(0),
        )
        val first = withContext(Dispatchers.IO) {
            sources.prepare(endpoint, source, onProgress, { hashes[0] = it })
        } ?: return TorrServeOpenResult.PreparationError()
        items.forEachIndexed { index, item -> item.media = session.Item(index) }
        val loaded = ConcurrentHashMap<Int, ReleaseDetails>()
        loaded[0] = selected
        val loading = if (items.size > 1) loading(selected.titleRu) else null
        val local = withContext(Dispatchers.IO) {
            PlaylistServer(names.size, first, trace = trace, diagnostics = { index ->
                hashes[index]?.let { matrix.observePlayback(endpoint, it, index) }
            }, monitor = { index ->
                hashes[index]?.let {
                    sources.preload(endpoint, it, items[index + 1], request.quality)
                }
            }) { index ->
                val item = items[index]
                sources.prepareNext(item, request.quality, endpoint, loading) { details, hash ->
                    loaded[index] = details
                    hashes[index] = hash
                }
            }.also { server = it }
        }
        local.start()
        context.startForegroundService(service)
        prepareResultHandler(local.urls, loaded, mark, request.restart, session)
        intent.putExtra("startfrom", session.startFrom())
        intent.putExtra("forceresume", false)
        intent.putStringArrayListExtra("asusfilelist", local.urls)
        intent.putStringArrayListExtra("asusnamelist", names)
        return TorrServeOpenResult.Success
    }

    // null means ordinary playback can still be tried. A server error ends this attempt.
    suspend fun open(
        request: PlaybackRequest,
        onProgress: (StreamProgress) -> Unit,
        mark: suspend (String, String) -> Unit,
        launch: (Intent) -> Unit,
    ): TorrServeOpenResult? {
        val player = playerIntent(context) ?: return null
        val trace = coroutineContext[TorrServeTrace]
        trace?.event("ViMu: preparing")
        return try {
            val result = prepare(request, player, onProgress, mark)
            if (result == TorrServeOpenResult.Success) {
                trace?.event("ViMu: playlist ready")
                trace?.vimuLaunching(player.first.getIntExtra("startfrom", 0))
                launch(player.first)
            } else {
                media?.close()
                media = null
            }
            result
        } catch (cancel: CancellationException) {
            close()
            throw cancel
        } catch (error: IOException) {
            val failure = if (media == null) null else error.serverFailure()
            close()
            failure
        } catch (_: Exception) {
            trace?.event("ViMu: preparation or launch failed")
            // Once a MatriX session starts, ordinary playback could add the same torrent again.
            val failure = when {
                media == null -> null
                server != null -> TorrServeOpenResult.LaunchError
                else -> TorrServeOpenResult.PreparationError()
            }
            close()
            failure
        }
    }

    private suspend fun prepareResultHandler(
        urls: List<String>,
        loaded: Map<Int, ReleaseDetails>,
        mark: suspend (String, String) -> Unit,
        restart: Boolean,
        session: PlaylistMedia,
    ) {
        val trace = coroutineContext[TorrServeTrace]
        val tracker = PositionTracker(urls.lastIndex, restart, trace) { index, position, duration ->
            loaded[index]?.let {
                val total = duration.takeIf { it > 0 } ?: session.duration(index, position)
                viewing.save(it, position, total, trace)
                viewModelScope.launch(Dispatchers.IO) { session.save(index, position) }
            }
        }
        finish = handle@{ result ->
            val data = result.data
            val url = data?.getStringExtra("url") ?: data?.dataString
            val index = if (url == null && urls.size == 1) 0 else urls.indexOf(url)
            val position = data?.takeIf { it.hasExtra("position") }?.getIntExtra("position", 0)
            val duration = data?.takeIf { it.hasExtra("duration") }?.getIntExtra("duration", 0)
            trace?.vimuReturned(result.resultCode, index, position, duration)
            if (data == null) trace?.event("ViMu: no result intent")
            val details = loaded[index] ?: run {
                trace?.event("Position: skipped, item not identified or not loaded")
                return@handle
            }
            val completed = tracker.finish(result.resultCode, index, position ?: 0, duration ?: 0)
            val id = details.playEpisodeId ?: return@handle
            if (completed && preferences.readWatchedMarkingMode() == WatchedMarkingMode.AUTO) {
                viewModelScope.launch { mark(details.detailsUrl, id) }
            }
        }
    }

    fun returned(result: ActivityResult, onError: (Int) -> Unit) {
        try {
            finish?.invoke(result)
        } finally {
            close()
        }
        if (result.resultCode == VIMU_ERROR) {
            onError(R.string.vimu_error)
        }
    }

    private fun close() {
        overlayJob?.cancel()
        overlayJob = null
        overlay?.hide()
        overlay = null
        media?.close()
        media = null
        finish = null
        server?.close()
        server = null
        context.stopService(service)
    }

    override fun onCleared() = close()
}
