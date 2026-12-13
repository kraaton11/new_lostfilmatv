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
    private val siloServerBaseUrl: () -> String = { "" },
    private val siloServerClient: SiloServerClient? = null,
) {
    suspend fun open(
        context: Context,
        rawUrl: String,
        title: String,
        poster: String,
    ): TorrServeOpenResult {
        val builtUrl = builder.build(rawUrl) ?: return TorrServeOpenResult.LaunchError

        // Адрес SiLO-сервера задан в настройках — идём через него в первую очередь:
        // добавляем magnet на сервер и открываем поток в локальном клиенте.
        val siloBaseUrl = siloServerBaseUrl().trim()
        if (siloBaseUrl.isNotBlank() && siloServerClient != null) {
            val openedViaSilo = openViaSiloServer(context, builtUrl, title, poster, siloBaseUrl)
            if (openedViaSilo) return TorrServeOpenResult.Success
        }

        val clients = resolveClients()
        if (clients.isEmpty()) return TorrServeOpenResult.Unavailable

        val taggedTitle = if (title.isNotBlank()) "[LF] $title" else ""
        // Основной клиент — первый в списке, остальные пробуем при неудаче запуска.
        for (client in clients) {
            val preparedUrl = prepareUrlFor(context, builtUrl, client) ?: continue
            val launched =
                withContext(mainDispatcher) {
                    launcher.launch(context, preparedUrl, taggedTitle, poster, client)
                }
            if (launched) return TorrServeOpenResult.Success
        }
        return TorrServeOpenResult.LaunchError
    }

    private suspend fun openViaSiloServer(
        context: Context,
        builtUrl: String,
        title: String,
        poster: String,
        siloBaseUrl: String,
    ): Boolean {
        val taggedTitle = if (title.isNotBlank()) "[LF] $title" else ""
        val magnet = try {
            withContext(ioDispatcher) {
                if (builtUrl.startsWith("magnet:", ignoreCase = true)) builtUrl
                else torrentDownloader?.download(builtUrl)?.let(TorrentMagnetBuilder::buildMagnet)
            }
        } catch (error: IOException) {
            Log.w(TAG, "Could not build magnet for SiLO server", error)
            null
        } catch (error: RuntimeException) {
            Log.w(TAG, "Could not build magnet for SiLO server", error)
            null
        } ?: return false

        val streamUrl = try {
            withContext(ioDispatcher) {
                siloServerClient?.addMagnetAndGetStreamUrl(siloBaseUrl, magnet, taggedTitle, poster)
            }
        } catch (error: IOException) {
            Log.w(TAG, "SiLO server add failed, falling back to local clients", error)
            null
        } catch (error: RuntimeException) {
            Log.w(TAG, "SiLO server add failed, falling back to local clients", error)
            null
        } ?: return false

        // Поток с SiLO-сервера открываем в SiLO-клиенте: MatriX получает URL потока
        // и пытается добавить его как торрент («Не удалось добавить торрент»).
        // Если SiLO-клиента нет, пробуем остальные клиенты как запасной вариант.
        val clients = resolveClients()
        val ordered = listOf(TorrServeClient.SILO) + clients.filter { it != TorrServeClient.SILO }
        for (client in ordered) {
            val launched = withContext(mainDispatcher) {
                launcher.launch(context, streamUrl, taggedTitle, poster, client)
            }
            if (launched) return true
        }
        return false
    }

    private suspend fun resolveClients(): List<TorrServeClient> {
        val resolved = clientResolver?.let { withContext(ioDispatcher) { it.resolveClients() } }
        if (!resolved.isNullOrEmpty()) return resolved
        // Resolver не задан или не знает клиента — уточняем через probe:
        // если он доступен, открываем через MatriX (основной клиент).
        return if (withContext(ioDispatcher) { probe.isAvailable() }) {
            listOf(TorrServeClient.MATRIX)
        } else {
            emptyList()
        }
    }

    /**
     * Готовит ссылку под конкретного клиента. null — этому клиенту ссылку не отдать
     * (например, SiLO не принял ни magnet, ни исходную ссылку), пробуем следующего.
     */
    private suspend fun prepareUrlFor(
        context: Context,
        builtUrl: String,
        client: TorrServeClient,
    ): String? = if (client.acceptsTorrentFileUri) {
        prepareTorrentFile(context, builtUrl)
    } else {
        // SiLO отклоняет content:// и прямые https-ссылки, зато принимает magnet,
        // поэтому для него отдаём magnet, собранный из скачанного torrent-файла.
        prepareMagnetLink(builtUrl)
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

    private suspend fun prepareMagnetLink(builtUrl: String): String? = try {
        withContext(ioDispatcher) {
            torrentDownloader?.download(builtUrl)?.let(TorrentMagnetBuilder::buildMagnet)
        }
    } catch (error: IOException) {
        Log.w(TAG, "Could not build magnet link", error)
        null
    } catch (error: RuntimeException) {
        Log.w(TAG, "Could not build magnet link", error)
        null
    }

    private companion object {
        const val TAG = "TorrServeActionHandler"
    }
}
