package com.kraat.lostfilmnewtv.platform.torrserve

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class TorrServeLauncher(private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main) :
    TorrServeUrlLauncher {
    companion object {
        const val TORRSERVE_PACKAGE = "ru.yourok.torrserve"
        const val TORRSERVE_MAIN_ACTIVITY = "ru.yourok.torrserve.ui.activities.main.MainActivity"
        const val TORRSERVE_PLAY_ACTIVITY = "ru.yourok.torrserve.ui.activities.play.PlayActivity"
        const val TORRENT_MIME_TYPE = "application/x-bittorrent"

        /** SiLO сразу начинает воспроизведение, а не показывает окно выбора действия. */
        const val SILO_EXTRA_ACTION = "action"
        const val SILO_ACTION_PLAY = "play"
        private const val TAG = "TorrServeLauncher"
    }

    override suspend fun launchVideo(context: Context, url: String, title: String): Boolean =
        withContext(mainDispatcher) {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(url), "video/*")
                putExtra("title", title)
                if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(intent)
                true
            } catch (_: ActivityNotFoundException) {
                false
            } catch (_: SecurityException) {
                false
            }
        }

    override suspend fun launch(
        context: Context,
        torrServeUrl: String,
        title: String,
        poster: String,
    ): Boolean = launch(context, torrServeUrl, title, poster, TorrServeClient.MATRIX)

    override suspend fun launch(
        context: Context,
        torrServeUrl: String,
        title: String,
        poster: String,
        client: TorrServeClient,
    ): Boolean = withContext(mainDispatcher) {
        val uri = Uri.parse(torrServeUrl)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            component = ComponentName(client.packageName, client.launcherActivity)
            `package` = client.packageName
            if (client == TorrServeClient.SILO) {
                Log.d(TAG, "Launching SiLO with ${uri.scheme} uri")
                // MagnetActivity принимает только magnet:/torrs://http-ссылку в data,
                // MIME-тип и content:// она отклоняет.
                data = uri
                putExtra(SILO_EXTRA_ACTION, SILO_ACTION_PLAY)
            } else if (uri.scheme.equals("content", ignoreCase = true)) {
                Log.d(TAG, "Launching TorrServe with torrent content uri")
                setDataAndType(uri, TORRENT_MIME_TYPE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = ClipData.newUri(context.contentResolver, "torrent", uri)
            } else {
                Log.d(TAG, "Launching TorrServe with ${uri.scheme} uri")
                data = uri
            }
            putExtra("title", title)
            putExtra("poster", poster)
        }
        if (context !is android.app.Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            if (context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()) {
                context.startActivity(intent)
                true
            } else {
                false
            }
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
