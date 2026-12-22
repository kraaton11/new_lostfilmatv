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
import com.kraat.lostfilmnewtv.platform.torrserve.StreamBufferException
import com.kraat.lostfilmnewtv.platform.torrserve.StreamProgress
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeActionHandler
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClient
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeLinkBuilder
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeTrace
import com.kraat.lostfilmnewtv.platform.torrserve.TorrentServerClient
import com.kraat.lostfilmnewtv.playback.MatrixStream
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import com.kraat.lostfilmnewtv.playback.PlaylistProgress
import com.kraat.lostfilmnewtv.playback.PlaylistServer
import com.kraat.lostfilmnewtv.playback.PlaylistService
import com.kraat.lostfilmnewtv.playback.PositionTracker
import com.kraat.lostfilmnewtv.playback.StreamResponse
import com.kraat.lostfilmnewtv.playback.VIMU
import com.kraat.lostfilmnewtv.playback.ViewingProgress
import com.kraat.lostfilmnewtv.playback.VimuSessions
import com.kraat.lostfilmnewtv.playback.WatchedMarkingMode
import com.kraat.lostfilmnewtv.playback.playlistFrom
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
)

internal data class PlaylistEpisode(val item: SeriesGuideEpisode, val metadata: PlaylistMetadata)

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
            PlaylistSource(details, it.url, episode.metadata, it.label)
        }
    }

    suspend fun prepareNext(
        episode: PlaylistEpisode,
        quality: PlaybackQualityPreference,
        endpoint: ServerEndpoint,
        loading: PlaylistLoading?,
        ready: (ReleaseDetails) -> Unit,
    ): StreamResponse? {
        val item = episode.item
        loading?.begin(item)
        try {
            val source = nextSource(episode, quality) ?: return null
            loading?.change(item) { it.copy(quality = source.label) }
            val progress: ((StreamProgress) -> Unit)? = loading?.let { tracker ->
                { event -> tracker.change(item) { it.progress(event) } }
            }
            return prepare(endpoint, source, progress) {
                loading?.change(item) { it.copy(connecting = true) }
            }?.also { ready(source.details) }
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

    suspend fun prepare(
        endpoint: ServerEndpoint,
        source: PlaylistSource,
        progress: ((StreamProgress) -> Unit)?,
        onConnecting: () -> Unit = {},
    ): StreamResponse? {
        val (details, url, metadata) = source
        val magnet = links.build(url)?.let { handler.serverMagnet(it) } ?: return null
        onConnecting()
        val stream = matrix.addMagnetAndGetStreamUrl(
            endpoint,
            magnet,
            metadata?.matrixTitle ?: "[LF] ${details.titleRu}",
            metadata?.poster(details.posterUrl, mirror.get()) ?: details.posterUrl,
            progress,
        )
        return stream?.let { streams.prepare(it, endpoint.authorization) }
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
    private var server: PlaylistServer? = null
    private var sessions: VimuSessions? = null
    private var finish: ((ActivityResult) -> Unit)? = null

    private suspend fun episodes(selected: ReleaseDetails): List<PlaylistEpisode> {
        val season = selected.seasonNumber
        val number = selected.episodeNumber
        val auto = selected.kind == ReleaseKind.SERIES && preferences.readAutoNext()
        if (!auto || season == null || number == null) return emptyList()
        val result = repository.loadSeriesGuide(selected.detailsUrl)
        val guide = (result as? SeriesGuideResult.Success)?.guide
        return guide?.playlistFrom(season, number)?.map {
            PlaylistEpisode(it, PlaylistMetadata(guide, it))
        }.orEmpty()
    }

    private fun loading(title: String): PlaylistLoading? {
        if (!Settings.canDrawOverlays(context)) return null
        val panel = PlaylistOverlay(context, preferences.readAppTheme(), title)
        overlay = panel
        return PlaylistLoading().also { tracker ->
            overlayJob = viewModelScope.launch { tracker.state.collect(panel::render) }
        }
    }

    private suspend fun endpointFor(
        items: List<PlaylistEpisode>,
        preferred: Boolean,
    ): ServerEndpoint? {
        if (!preferred && items.size < 2) return null
        return matrix.detect(
            preferences.readTorrServeBaseUrl(),
            preferences::readMatrixAuthorization,
        )?.takeIf { it.client == TorrServeClient.MATRIX }
    }

    private suspend fun prepare(
        request: PlaybackRequest,
        player: Pair<Intent, Boolean>,
        onProgress: (StreamProgress) -> Unit,
        mark: suspend (String, String) -> Unit,
    ): Boolean {
        val (intent, preferred) = player
        val selected = request.selected
        val items = episodes(selected)
        val endpoint = endpointFor(items, preferred)
        val names =
            ArrayList(items.map { it.metadata.vimuTitle }.ifEmpty { listOf(selected.titleRu) })
        val source = PlaylistSource(selected, request.url, items.firstOrNull()?.metadata)
        val first = endpoint?.let {
            withContext(Dispatchers.IO) { sources.prepare(it, source, onProgress) }
        }
        if (endpoint == null || first == null) return false
        val loaded = ConcurrentHashMap<Int, ReleaseDetails>()
        loaded[0] = selected
        val loading = if (items.size > 1) loading(selected.titleRu) else null
        val local = withContext(Dispatchers.IO) {
            PlaylistServer(names.size, first) { index ->
                sources.prepareNext(items[index], request.quality, endpoint, loading) {
                    loaded[index] = it
                }
            }.also { server = it }
        }
        local.start()
        context.startForegroundService(service)
        observe(names, local, loaded, mark, request)
        intent.putExtra("startfrom", request.startFrom)
        intent.putExtra("forceresume", false)
        intent.putStringArrayListExtra("asusfilelist", local.urls)
        intent.putStringArrayListExtra("asusnamelist", names)
        return true
    }

    suspend fun open(
        request: PlaybackRequest,
        onProgress: (StreamProgress) -> Unit,
        mark: suspend (String, String) -> Unit,
        launch: (Intent) -> Unit,
    ): Boolean {
        val player = playerIntent(context) ?: return false
        val trace = kotlin.coroutines.coroutineContext[TorrServeTrace]
        trace?.event("ViMu: preparing")
        return try {
            val ready = prepare(request, player, onProgress, mark)
            if (ready) {
                trace?.event("ViMu: playlist ready")
                launch(player.first)
            }
            ready
        } catch (cancel: CancellationException) {
            close()
            throw cancel
        } catch (error: StreamBufferException) {
            close()
            throw error
        } catch (_: Exception) {
            trace?.event("ViMu: preparation or launch failed")
            close()
            false
        }
    }

    private fun observe(
        names: List<String>,
        local: PlaylistServer,
        loaded: Map<Int, ReleaseDetails>,
        mark: suspend (String, String) -> Unit,
        request: PlaybackRequest,
    ) {
        val progress = PlaylistProgress(names.lastIndex)
        fun confirm(index: Int?) {
            val details = index?.let(loaded::get) ?: return
            val id = details.playEpisodeId ?: return
            if (preferences.readWatchedMarkingMode() == WatchedMarkingMode.AUTO) {
                viewModelScope.launch { mark(details.detailsUrl, id) }
            }
        }
        val tracker =
            PositionTracker(names.lastIndex, request.startFrom, request.restart) {
                    index,
                    position,
                    duration,
                ->
                loaded[index]?.let { viewing.save(it, position, duration) }
            }
        val watcher = VimuSessions(context) { title, position, duration, time, paused ->
            val index = names.indexOf(title)
            if (loaded.containsKey(index)) {
                tracker.sample(index, position, duration, time, paused)
                if (!paused) confirm(progress.started(index))
            }
        }
        startWatcher(watcher)
        finish = { result ->
            val data = result.data
            val url = data?.getStringExtra("url") ?: data?.dataString
            val index = if (url == null && names.size == 1) 0 else local.urls.indexOf(url)
            val position = data?.getIntExtra("position", 0) ?: 0
            val duration = data?.getIntExtra("duration", 0) ?: 0
            if (tracker.finish(result.resultCode, index, position, duration)) {
                confirm(progress.started(index))
                confirm(progress.finished(result.resultCode, index, position, duration))
            }
        }
    }

    private fun startWatcher(watcher: VimuSessions) {
        if (watcher.start()) {
            sessions = watcher
        } else {
            Toast.makeText(context, R.string.resume_access, Toast.LENGTH_LONG).show()
        }
    }

    fun returned(result: ActivityResult) {
        try {
            finish?.invoke(result)
        } finally {
            close()
        }
        if (result.resultCode == VIMU_ERROR) {
            Toast.makeText(context, R.string.vimu_error, Toast.LENGTH_LONG).show()
        }
    }

    private fun close() {
        overlayJob?.cancel()
        overlayJob = null
        overlay?.hide()
        overlay = null
        finish = null
        sessions?.close()
        sessions = null
        server?.close()
        server = null
        context.stopService(service)
    }

    override fun onCleared() = close()
}
