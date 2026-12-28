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
        val tagged = if (title.isNotBlank()) "[LF] $title" else ""
        return launcher.launchMatrixForResult(context, url, tagged, poster, start)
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
        if (baseUrl.isBlank()) return openViaClient(context, builtUrl, title, poster)
        val server = serverClient?.detect(baseUrl, matrixAuthorization)
            ?: return TorrServeOpenResult.Unavailable
        return try {
            openViaServer(context, builtUrl, title, poster, server, onProgress)
                ?: TorrServeOpenResult.PreparationError()
        } catch (error: IOException) {
            error.serverFailure()
        } catch (error: CancellationException) {
            throw error
        } catch (error: RuntimeException) {
            Log.w(TAG, "Server playback failed: ${error.javaClass.simpleName}")
            TorrServeOpenResult.PreparationError()
        }
    }

    private suspend fun openViaClient(
        context: Context,
        builtUrl: String,
        title: String,
        poster: String,
    ): TorrServeOpenResult {
        val clients = resolveClients()
        val trace = coroutineContext[TorrServeTrace]
        if (clients.isEmpty()) {
            trace?.event("Local clients: unavailable")
            return TorrServeOpenResult.Unavailable
        }
        val taggedTitle = if (title.isNotBlank()) "[LF] $title" else ""
        // Основной клиент — первый в списке, остальные пробуем при неудаче запуска.
        val success = clients.any { client ->
            if (client == TorrServeClient.SILO && !builtUrl.startsWith("magnet:", true)) {
                return@any false
            }
            val launched =
                withContext(mainDispatcher) {
                    launcher.launch(context, builtUrl, taggedTitle, poster, client)
                }
            trace?.event("Local client $client: ${if (launched) "launched" else "failed"}")
            launched
        }
        return if (success) TorrServeOpenResult.Success else TorrServeOpenResult.LaunchError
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
        return streamUrl?.let { url ->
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
    }

    internal fun serverLink(server: TorrServeClient, builtUrl: String): String? = builtUrl.takeIf {
        it.startsWith("magnet:", ignoreCase = true) ||
            (server == TorrServeClient.MATRIX && it.startsWith("https://", ignoreCase = true))
    }

    private suspend fun resolveClients(): List<TorrServeClient> {
        clientResolver?.let { resolver ->
            val clients = withContext(ioDispatcher) { resolver.resolveClients() }
            val siloEnabled = serverClient?.siloEnabled ?: SILO_ENABLED
            return if (siloEnabled) clients else clients - TorrServeClient.SILO
        }
        return if (withContext(ioDispatcher) { probe.isAvailable() }) {
            listOf(TorrServeClient.MATRIX)
        } else {
            emptyList()
        }
    }

    private companion object {
        const val TAG = "TorrServeActionHandler"
    }
}
