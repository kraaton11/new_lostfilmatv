package com.kraat.lostfilmnewtv.platform.torrserve

import android.content.Context
import android.util.Log
import androidx.core.content.FileProvider
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.network.OkHttpLostFilmHttpClient
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request

open class TorrServeTorrentDownloader(
    okHttpClient: OkHttpClient,
    private val baseUrl: () -> String = { LostFilmBaseUrl.DEFAULT },
) {
    private val downloadClient = okHttpClient.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()

    open fun prepare(context: Context, rawUrl: String): String? {
        if (!rawUrl.startsWith("https://", ignoreCase = true)) {
            return rawUrl
        }

        val bytes = download(rawUrl) ?: return rawUrl

        val torrentsDir = File(context.cacheDir, "torrents").apply { mkdirs() }
        val torrentFile = File(torrentsDir, "${rawUrl.sha256().take(24)}.torrent")
        torrentFile.writeBytes(bytes)

        val authority = "${context.packageName}.fileprovider"
        return FileProvider.getUriForFile(context, authority, torrentFile).toString()
    }

    /** Байты .torrent-файла; null, если ссылка не https (её не нужно скачивать). */
    open fun download(rawUrl: String): ByteArray? {
        if (!rawUrl.startsWith("https://", ignoreCase = true)) {
            return null
        }

        val request = Request.Builder()
            .url(rawUrl)
            .header("User-Agent", OkHttpLostFilmHttpClient.USER_AGENT_PUBLIC)
            .header("Accept", "application/x-bittorrent,application/octet-stream,*/*")
            .header("Referer", "${baseUrl()}/")
            .header("Cache-Control", "no-cache")
            .build()

        downloadClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                Log.w(TAG, "Torrent download failed with HTTP ${response.code}")
                throw IOException("HTTP ${response.code}")
            }

            val body = response.body ?: throw IOException("Empty torrent response")
            val bytes = body.bytes()
            if (!looksLikeTorrent(bytes, body.contentType()?.toString().orEmpty())) {
                Log.w(TAG, "Torrent download did not return a torrent file")
                throw IOException("Response is not a torrent file")
            }

            return bytes
        }
    }

    private fun looksLikeTorrent(bytes: ByteArray, contentType: String): Boolean {
        if (bytes.isEmpty()) return false
        if (contentType.contains("application/x-bittorrent", ignoreCase = true)) return true
        if (contentType.contains("text/html", ignoreCase = true)) return false
        return bytes.first() == 'd'.code.toByte()
    }

    private fun String.sha256(): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(toByteArray())
        return digest.joinToString(separator = "") { "%02x".format(it) }
    }

    private companion object {
        const val TAG = "TorrServeDownloader"
    }
}
