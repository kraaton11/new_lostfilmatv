package com.kraat.lostfilmnewtv.ui.details

import com.kraat.lostfilmnewtv.platform.torrserve.MediaInfo
import com.kraat.lostfilmnewtv.platform.torrserve.ServerEndpoint
import com.kraat.lostfilmnewtv.platform.torrserve.SpeedWindow
import com.kraat.lostfilmnewtv.platform.torrserve.StreamProgress
import com.kraat.lostfilmnewtv.platform.torrserve.TorrentFile
import com.kraat.lostfilmnewtv.platform.torrserve.TorrentServerClient
import com.kraat.lostfilmnewtv.platform.torrserve.probeMedia
import com.kraat.lostfilmnewtv.platform.torrserve.viewed
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

internal class PlaylistMedia(
    private val matrix: TorrentServerClient,
    val endpoint: ServerEndpoint,
    private val preferences: PlaybackPreferencesStore,
    val request: PlaybackRequest,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val files = ConcurrentHashMap<Int, TorrentFile>()
    private val metadata = ConcurrentHashMap<Int, MediaInfo>()
    private var remote: Deferred<Int?>? = null
    private val sync = preferences.syncPosition && preferences.readRememberPosition()

    internal inner class Item(private val index: Int) {
        private val speed = SpeedWindow()

        fun select(file: TorrentFile) = this@PlaylistMedia.select(index, file)

        fun report(event: StreamProgress): StreamProgress {
            if (event !is StreamProgress.Stats) return event
            val low = speed.low(event.bytesPerSecond, metadata[index]?.bitRate)
            return event.copy(lowSpeed = low)
        }
    }

    private fun select(index: Int, file: TorrentFile) {
        files[index] = file
        val resume = !request.restart && request.startFrom == 0
        if (index == 0 && sync && resume) {
            remote = scope.async { matrix.viewed(endpoint, file) }
        }
        scope.launch { metadata[index] = matrix.probeMedia(endpoint, file) }
    }

    suspend fun startFrom(): Int = remote?.await() ?: request.startFrom

    fun duration(index: Int, position: Long): Long =
        metadata[index]?.durationMs?.toLong()?.takeIf { it > position } ?: 0L

    suspend fun save(index: Int, position: Long) {
        val file = files[index] ?: return
        if (sync && preferences.syncPosition && preferences.readRememberPosition()) {
            matrix.viewed(endpoint, file, position)
        }
    }

    fun close() = scope.cancel()
}
