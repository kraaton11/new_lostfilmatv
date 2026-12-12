package com.kraat.lostfilmnewtv.platform.torrserve

import android.content.Context
import android.util.Log
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class TorrServeActionHandler(
    private val builder: TorrServeSourceBuilder,
    private val probe: TorrServeAvailabilityChecker,
    private val launcher: TorrServeUrlLauncher,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
    private val torrentDownloader: TorrServeTorrentDownloader? = null,
    private val clientResolver: TorrServeClientResolver? = null,
) {
    suspend fun open(
        context: Context,
        rawUrl: String,
        title: String,
        poster: String,
    ): TorrServeOpenResult {
        val builtUrl = builder.build(rawUrl) ?: return TorrServeOpenResult.LaunchError

        val resolvedClient = withContext(ioDispatcher) { clientResolver?.resolveClient() }
        val available = resolvedClient != null || withContext(ioDispatcher) { probe.isAvailable() }
        if (!available) return TorrServeOpenResult.Unavailable
        val client = resolvedClient ?: TorrServeClient.MATRIX

        // SiLO отклоняет прямые ссылки и content://, зато принимает magnet,
        // поэтому для него отдаём magnet, собранный из скачанного torrent-файла.
        val preparedUrl = if (client.acceptsTorrentFileUri) {
            prepareTorrentFile(context, builtUrl)
        } else {
            prepareMagnetLink(builtUrl)
        }

        val taggedTitle = if (title.isNotBlank()) "[LF] $title" else ""
        val launched =
            withContext(mainDispatcher) {
                launcher.launch(context, preparedUrl, taggedTitle, poster, client)
            }
        return if (launched) TorrServeOpenResult.Success else TorrServeOpenResult.LaunchError
    }

    private suspend fun prepareTorrentFile(context: Context, builtUrl: String): String = try {
        withContext(ioDispatcher) {
            torrentDownloader?.prepare(context, builtUrl) ?: builtUrl
        }
    } catch (error: IOException) {
        Log.w(TAG, "Could not prepare torrent file, falling back to original url", error)
        builtUrl
    } catch (error: RuntimeException) {
        Log.w(TAG, "Could not prepare torrent file, falling back to original url", error)
        builtUrl
    }

    private suspend fun prepareMagnetLink(builtUrl: String): String = try {
        withContext(ioDispatcher) {
            torrentDownloader?.download(builtUrl)?.let(TorrentMagnetBuilder::buildMagnet)
        } ?: builtUrl
    } catch (error: IOException) {
        Log.w(TAG, "Could not build magnet link, falling back to original url", error)
        builtUrl
    } catch (error: RuntimeException) {
        Log.w(TAG, "Could not build magnet link, falling back to original url", error)
        builtUrl
    }

    private companion object {
        const val TAG = "TorrServeActionHandler"
    }
}
