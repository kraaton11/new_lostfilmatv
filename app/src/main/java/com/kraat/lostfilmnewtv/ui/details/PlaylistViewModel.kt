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
import com.kraat.lostfilmnewtv.platform.torrserve.TorrentServerClient
import com.kraat.lostfilmnewtv.playback.MatrixStream
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import com.kraat.lostfilmnewtv.playback.PlaylistProgress
import com.kraat.lostfilmnewtv.playback.PlaylistServer
import com.kraat.lostfilmnewtv.playback.PlaylistService
import com.kraat.lostfilmnewtv.playback.StreamResponse
import com.kraat.lostfilmnewtv.playback.VIMU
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

internal class PlaylistSources @Inject constructor(
    private val repository: LostFilmRepository,
    private val handler: TorrServeActionHandler,
    private val links: TorrServeLinkBuilder,
    private val matrix: TorrentServerClient,
    private val streams: MatrixStream,
    private val mirror: LostFilmBaseUrl,
) {
    suspend fun load(episode: SeriesGuideEpisode): ReleaseDetails? {
        val result = repository.loadDetails(episode.detailsUrl) as? DetailsResult.Success ?: return null
        return result.details.takeIf { it.torrentLinks.isNotEmpty() }
            ?: repository.refreshPlayback(result.details)
    }

    fun select(details: ReleaseDetails, quality: PlaybackQualityPreference): DetailsTorrentRowUiModel? {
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
        details: ReleaseDetails,
        url: String,
        metadata: PlaylistMetadata,
        progress: ((StreamProgress) -> Unit)?,
        onConnecting: () -> Unit = {},
    ): StreamResponse? {
        val source = links.build(url) ?: return null
        val magnet = handler.serverMagnet(source) ?: return null
        onConnecting()
        val stream = matrix.addMagnetAndGetStreamUrl(
            endpoint,
            magnet,
            metadata.matrixTitle,
            metadata.poster(details.posterUrl, mirror.get()),
            progress,
        ) ?: return null
        return streams.prepare(stream, endpoint.authorization)
    }
}

@HiltViewModel
internal class PlaylistViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: PlaybackPreferencesStore,
    private val repository: LostFilmRepository,
    private val matrix: TorrentServerClient,
    private val sources: PlaylistSources,
) : ViewModel() {
    private val service = Intent(context, PlaylistService::class.java)
    private var overlay: PlaylistOverlay? = null
    private var overlayJob: Job? = null
    private var server: PlaylistServer? = null
    private var sessions: VimuSessions? = null
    private var finish: ((ActivityResult) -> Unit)? = null

    suspend fun open(
        selected: ReleaseDetails,
        selectedUrl: String,
        quality: PlaybackQualityPreference,
        onProgress: (StreamProgress) -> Unit,
        mark: suspend (String, String) -> Unit,
        launch: (Intent) -> Unit,
    ): Boolean {
        if (selected.kind != ReleaseKind.SERIES || !preferences.readAutoNext()) return false
        val season = selected.seasonNumber ?: return false
        val episode = selected.episodeNumber ?: return false
        val video = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse("http://127.0.0.1/stream"), "video/*")
        val preferred = video.resolveActivity(context.packageManager)?.packageName
        if (preferred != null && preferred != "android" && preferred != VIMU) return false
        val intent = Intent(Intent.ACTION_VIEW).setPackage(VIMU)
            .setDataAndType(Uri.parse("http://127.0.0.1/"), "application/vnd.gtvbox.filelist")
        if (intent.resolveActivity(context.packageManager) == null) return false
        return try {
            val endpoint = matrix.detect(
                preferences.readTorrServeBaseUrl(),
                preferences::readMatrixAuthorization,
            ) ?: return false
            if (endpoint.client != TorrServeClient.MATRIX) return false
            val guide = (repository.loadSeriesGuide(selected.detailsUrl) as? SeriesGuideResult.Success)
                ?.guide ?: return false
            val items = guide.playlistFrom(season, episode)
            if (items.size < 2) return false
            val metadata = items.map { PlaylistMetadata(guide, it) }
            val names = ArrayList(metadata.map { it.vimuTitle })
            // Keep the details dialog open until the selected stream is ready for ViMu.
            val first = withContext(Dispatchers.IO) {
                sources.prepare(endpoint, selected, selectedUrl, metadata.first(), onProgress)
            } ?: return false
            val loaded = ConcurrentHashMap<Int, ReleaseDetails>()
            loaded[0] = selected
            val loading = if (Settings.canDrawOverlays(context)) {
                val panel = PlaylistOverlay(context, preferences.readAppTheme(), guide.seriesTitleRu)
                overlay = panel
                PlaylistLoading().also { tracker ->
                    overlayJob = viewModelScope.launch { tracker.state.collect(panel::render) }
                }
            } else {
                null
            }
            val local = withContext(Dispatchers.IO) {
                PlaylistServer(items.size, first) { i ->
                    val item = items[i]
                    loading?.begin(item)
                    try {
                        val details = sources.load(item) ?: return@PlaylistServer null
                        val row = sources.select(details, quality) ?: return@PlaylistServer null
                        loading?.change(item) { it.copy(quality = row.label) }
                        val progress: ((StreamProgress) -> Unit)? = loading?.let { tracker ->
                            { event -> tracker.change(item) { it.progress(event) } }
                        }
                        val response = sources.prepare(endpoint, details, row.url, metadata[i], progress) {
                            loading?.change(item) { it.copy(connecting = true) }
                        }
                        if (response != null) loaded[i] = details
                        response
                    } finally {
                        loading?.change(item) { null }
                    }
                }.also { server = it }
            }
            local.start()
            context.startForegroundService(service)
            if (preferences.readWatchedMarkingMode() == WatchedMarkingMode.AUTO) {
                observe(names, local, loaded, mark)
            }
            intent.putStringArrayListExtra("asusfilelist", local.urls)
            intent.putStringArrayListExtra("asusnamelist", names)
            launch(intent)
            true
        } catch (cancel: CancellationException) {
            close()
            throw cancel
        } catch (error: StreamBufferException) {
            close()
            throw error
        } catch (_: Exception) {
            close()
            false
        }
    }

    private fun observe(
        names: List<String>,
        local: PlaylistServer,
        loaded: Map<Int, ReleaseDetails>,
        mark: suspend (String, String) -> Unit,
    ) {
        val progress = PlaylistProgress(names.lastIndex)
        fun confirm(index: Int?) {
            val details = loaded[index ?: return] ?: return
            val id = details.playEpisodeId ?: return
            if (preferences.readWatchedMarkingMode() == WatchedMarkingMode.AUTO) {
                viewModelScope.launch { mark(details.detailsUrl, id) }
            }
        }
        val watcher = VimuSessions(context) { title ->
            val index = names.indexOf(title)
            if (loaded.containsKey(index)) confirm(progress.started(index))
        }
        if (!watcher.start()) {
            Toast.makeText(context, R.string.vimu_no_access, Toast.LENGTH_LONG).show()
            return
        }
        sessions = watcher
        finish = { result ->
            val data = result.data
            val index = local.urls.indexOf(data?.getStringExtra("url"))
            confirm(
                progress.finished(
                    result.resultCode,
                    index,
                    data?.getIntExtra("position", 0) ?: 0,
                    data?.getIntExtra("duration", 0) ?: 0,
                ),
            )
        }
    }

    fun returned(result: ActivityResult) {
        try {
            finish?.invoke(result)
        } finally {
            close()
        }
        if (result.resultCode == 4) {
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
