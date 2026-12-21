package com.kraat.lostfilmnewtv.playback

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import java.io.Closeable

internal const val VIMU = "net.gtvbox.videoplayer"

internal class VimuSessions(context: Context, private val onPlaying: (String) -> Unit) : Closeable {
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
        val controller = current ?: return
        val state = controller.playbackState ?: return
        if (state.state != PlaybackState.STATE_PLAYING || state.position <= 0) return
        controller.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)?.let(onPlaying)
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
        manager.removeOnActiveSessionsChangedListener(listener)
    }
}
