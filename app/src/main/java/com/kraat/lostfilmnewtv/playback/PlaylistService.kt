package com.kraat.lostfilmnewtv.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.service.notification.NotificationListenerService
import com.kraat.lostfilmnewtv.R

// Android requires an enabled listener to access MediaSessionManager. No notification callbacks.
class VimuNotificationListener : NotificationListenerService()

private const val PLAYLIST_NOTIFICATION = 731

class PlaylistService : Service() {
    override fun onBind(intent: Intent) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val title = getString(R.string.vimu_playlist)
        val channel = NotificationChannel("vimu", title, NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val notification = Notification.Builder(this, channel.id)
            .setContentTitle(title)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .build()
        startForeground(PLAYLIST_NOTIFICATION, notification)
        return START_NOT_STICKY
    }
}
