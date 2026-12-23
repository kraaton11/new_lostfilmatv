package com.kraat.lostfilmnewtv.platform.torrserve

import android.content.Context
import android.util.Log
import java.io.IOException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Suppress("LongParameterList")
class TorrServeActionHandler(
    private val builder: TorrServeSourceBuilder,
    private val probe: TorrServeAvailabilityChecker,
    private val launcher: TorrServeUrlLauncher,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
    private val torrentDownloader: TorrServeTorrentDownloader? = null,
    private val clientResolver: TorrServeClientResolver? = null,
    private val serverBaseUrl: () -> String = { "" },
    private val serverClient: TorrentServerClient? = null,
    private val matrixAuthorization: (String) -> String? = { null },
) {
    internal suspend fun openMatrixForResult(
        context: Context,
        rawUrl: String,
        title: String,
        poster: String,
        start: (android.content.Intent) -> Unit,
    ): Boolean {
        val url = builder.build(rawUrl)
        if (url == null || clientResolver == null || TorrServeClient.MATRIX !in resolveClients()) {
            return false
        }
        val prepared = prepareTorrentFile(context, url)
        val tagged = if (title.isNotBlank()) "[LF] $title" else ""
        return launcher.launchMatrixForResult(context, prepared, tagged, poster, start)
    }

    suspend fun open(
        context: Context,
        rawUrl: String,
        title: String,
        poster: String,
        onProgress: ((StreamProgress) -> Unit)? = null,
    ): TorrServeOpenResult {
        val builtUrl = builder.build(rawUrl) ?: return TorrServeOpenResult.LaunchError

        val baseUrl = serverBaseUrl().trim()
        val server = serverClient?.detect(baseUrl, matrixAuthorization)
        if (server != null) {
            openViaServer(context, builtUrl, title, poster, server, onProgress)?.let { return it }
        }

        val clients = resolveClients()
        val trace = coroutineContext[TorrServeTrace]
        if (clients.isEmpty()) trace?.event("Local clients: unavailable")
        if (clients.isEmpty()) {
            return if (server != null) {
                TorrServeOpenResult.LaunchError
            } else {
                TorrServeOpenResult.Unavailable
            }
        }

        val taggedTitle = if (title.isNotBlank()) "[LF] $title" else ""
        // Основной клиент — первый в списке, остальные пробуем при неудаче запуска.
        for (client in clients) {
            val preparedUrl = prepareUrlFor(context, builtUrl, client) ?: continue
            val launched =
                withContext(mainDispatcher) {
                    launcher.launch(context, preparedUrl, taggedTitle, poster, client)
                }
            trace?.event("Local client $client: ${if (launched) "launched" else "failed"}")
            if (launched) return TorrServeOpenResult.Success
        }
        return TorrServeOpenResult.LaunchError
    }

    private suspend fun openViaServer(
        context: Context,
        builtUrl: String,
        title: String,
        poster: String,
        endpoint: ServerEndpoint,
        onProgress: ((StreamProgress) -> Unit)?,
    ): TorrServeOpenResult? {
        val taggedTitle = if (title.isNotBlank()) "[LF] $title" else ""
        val server = endpoint.client
        val trace = coroutineContext[TorrServeTrace]
        val link = serverLink(server, builtUrl) ?: run {
            trace?.event("Torrent preparation failed")
            return null
        }

        return try {
            val streamUrl = withContext(ioDispatcher) {
                serverClient?.addTorrentAndGetStreamUrl(
                    endpoint,
                    link,
                    taggedTitle,
                    poster,
                    onProgress,
                )
            }
            // Сервер уже добавил торрент. Готовый поток открывает видеоплеер.
            streamUrl?.let { url ->
                withContext(mainDispatcher) {
                    val launched = launcher.launchVideo(context, url, taggedTitle)
                    trace?.event("External player: ${if (launched) "launched" else "failed"}")
                    if (launched) {
                        TorrServeOpenResult.Success
                    } else {
                        TorrServeOpenResult.LaunchError
                    }
                }
            }
        } catch (_: StreamBufferException) {
            TorrServeOpenResult.BufferError
        } catch (error: IOException) {
            Log.w(TAG, "$server server add failed, falling back to local clients", error)
            null
        } catch (error: CancellationException) {
            throw error
        } catch (error: RuntimeException) {
            Log.w(TAG, "$server server add failed, falling back to local clients", error)
            null
        }
    }

    internal suspend fun serverLink(server: TorrServeClient, builtUrl: String): String? {
        if (server == TorrServeClient.MATRIX &&
            builtUrl.startsWith("https://", ignoreCase = true)
        ) {
            return builtUrl
        }
        return serverMagnet(builtUrl)
    }

    private suspend fun serverMagnet(builtUrl: String): String? = try {
        withContext(ioDispatcher) {
            if (builtUrl.startsWith("magnet:", ignoreCase = true)) {
                builtUrl
            } else {
                torrentDownloader?.download(builtUrl)?.let(TorrentMagnetBuilder::buildMagnet)
            }
        }
    } catch (error: IOException) {
        Log.w(TAG, "Could not build magnet for torrent server", error)
        null
    } catch (error: CancellationException) {
        throw error
    } catch (error: RuntimeException) {
        Log.w(TAG, "Could not build magnet for torrent server", error)
        null
    }

    private suspend fun resolveClients(): List<TorrServeClient> {
        clientResolver?.let { return withContext(ioDispatcher) { it.resolveClients() } }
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
    } catch (error: CancellationException) {
        throw error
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
    } catch (error: CancellationException) {
        throw error
    } catch (error: RuntimeException) {
        Log.w(TAG, "Could not build magnet link", error)
        null
    }

    private companion object {
        const val TAG = "TorrServeActionHandler"
    }
}
