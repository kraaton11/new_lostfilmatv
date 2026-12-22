package com.kraat.lostfilmnewtv.playback

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import java.io.Closeable

internal const val VIMU = "net.gtvbox.videoplayer"

internal class VimuSessions(
    context: Context,
    private val onSample: (String, Long, Long, Long, Boolean) -> Unit,
) : Closeable {
    private var since = android.os.SystemClock.elapsedRealtime()
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val component = ComponentName(context, VimuNotificationListener::class.java)
    private var current: MediaController? = null
    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = report()
        override fun onMetadataChanged(metadata: MediaMetadata?) = report()
    }
    private val listener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        current?.unregisterCallback(callback)
        current = controllers?.firstOrNull { it.packageName == VIMU }
        current?.registerCallback(callback)
        report()
    }

    private fun report() {
        val controller = current
        val state = controller?.playbackState
        val metadata = controller?.metadata
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
        val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0
        if (state == null || title == null || duration <= 0) return
        val paused = state.state == PlaybackState.STATE_PAUSED
        val active = paused || state.state == PlaybackState.STATE_PLAYING
        if (!active || state.position <= 0 || state.lastPositionUpdateTime <= since) return
        since = state.lastPositionUpdateTime
        onSample(title, state.position, duration, since, paused)
    }

    fun start(): Boolean = try {
        manager.addOnActiveSessionsChangedListener(listener, component)
        listener.onActiveSessionsChanged(manager.getActiveSessions(component))
        true
    } catch (_: SecurityException) {
        close()
        false
    }

    override fun close() {
        current?.unregisterCallback(callback)
        current = null
        try {
            manager.removeOnActiveSessionsChangedListener(listener)
        } catch (_: SecurityException) {
            // Notification access can be revoked while ViMu is open.
        }
    }
}
