package com.kraat.lostfilmnewtv.platform.torrserve

import com.kraat.lostfilmnewtv.data.network.LanHttpClient
import com.kraat.lostfilmnewtv.data.network.RESPONSE_LIMIT
import com.kraat.lostfilmnewtv.data.network.readCancellable
import com.kraat.lostfilmnewtv.data.network.requireBounded
import java.io.IOException
import java.net.HttpURLConnection
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

private val REDIRECT_CODES = setOf(301, 302, 307, 308)
private const val PEER_REFRESH_MS = 500L
private const val ECHO_BYTES = 64L
private const val MAX_HEADER_BYTES = 8192L
private const val MAX_HEADERS = 64
private const val CONNECT_MS = 4000
private const val READ_MS = 8000

// MatriX replies to /stream?preload only after the buffer has filled.
private const val PRELOAD_MS = 90_000
private const val MIN_SUCCESS = 200
private const val MAX_SUCCESS = 299

internal class ServerEndpoint(
    val baseUrl: String,
    val client: TorrServeClient,
    val authorization: String? = null,
)

internal data class MatrixProbe(
    val baseUrl: String,
    val status: Int?,
    val version: String? = null,
) {
    val available: Boolean get() = status in MIN_SUCCESS..MAX_SUCCESS
}

internal data class ServerProbe(val matrix: MatrixProbe, val siloAvailable: Boolean)

internal suspend fun TorrentServerClient.probeServer(base: String, auth: String?): ServerProbe {
    val echo = probeMatrix(base, auth)
    val matrix = if (echo.available) echo else probeMatrixSettings(echo, auth)
    return ServerProbe(matrix, siloAvailable = !matrix.available && isSiloAvailable(base))
}

class TorrentServerClient(
    okHttpClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    internal val downloader: TorrServeTorrentDownloader? = null,
    internal val saveTorrents: suspend () -> Boolean = { true },
) {
    private val https = okHttpClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(CONNECT_MS.toLong(), TimeUnit.MILLISECONDS)
        .readTimeout(READ_MS.toLong(), TimeUnit.MILLISECONDS)
        .build()

    suspend fun isSiloAvailable(baseUrl: String): Boolean = withContext(ioDispatcher) {
        val base = normalizeServerBaseUrl(baseUrl) ?: return@withContext false
        val trace = coroutineContext[TorrServeTrace]
        val start = TimeSource.Monotonic.markNow()
        try {
            val ping = requestJson("$base/api/system/ping", null, null)
            val available = ping?.field("status") == "ok"
            trace?.silo(
                base,
                start.elapsedNow().inWholeMilliseconds,
                available,
                ping?.field("version"),
            )
            available
        } catch (error: IOException) {
            val elapsed = start.elapsedNow().inWholeMilliseconds
            trace?.failure("SiLO ($base), response: $elapsed ms", error)
            false
        }
    }

    internal suspend fun detect(
        baseUrl: String,
        authorization: (String) -> String? = { null },
    ): ServerEndpoint? = withContext(ioDispatcher) {
        val base = normalizeServerBaseUrl(baseUrl) ?: run {
            coroutineContext[TorrServeTrace]?.event("Connection: invalid address")
            return@withContext null
        }
        val auth = authorization(baseUrl)
        val probe = probeServer(base, auth)
        when {
            probe.matrix.available ->
                ServerEndpoint(probe.matrix.baseUrl, TorrServeClient.MATRIX, auth)
            probe.siloAvailable -> ServerEndpoint(base, TorrServeClient.SILO)
            else -> null
        }
    }

    internal suspend fun probeMatrix(base: String, auth: String? = null): MatrixProbe {
        val url = "$base/echo".toHttpUrl()
        val start = TimeSource.Monotonic.markNow()
        var failure: IOException? = null
        var target = base
        val result = try {
            if (url.isHttps) {
                https.secureEcho(base, auth)
            } else {
                val probe = cleartextEcho(base, url, auth)
                target = probe.baseUrl
                if (target == base) probe else https.secureEcho(target, null)
            }
        } catch (error: IOException) {
            failure = error
            MatrixProbe(target, null)
        }
        coroutineContext[TorrServeTrace]?.matrix(
            result,
            start.elapsedNow().inWholeMilliseconds,
            auth != null,
            failure,
        )
        return result
    }

    internal suspend fun probeMatrixSettings(echo: MatrixProbe, auth: String?): MatrixProbe {
        val trace = coroutineContext[TorrServeTrace]
        val stage = "MatriX /settings"
        return try {
            val settings = requestJson("${echo.baseUrl}/settings", """{"action":"get"}""", auth)
            if (settings != null && settings.isMatrixSettings()) {
                trace?.event("$stage: OK")
                MatrixProbe(echo.baseUrl, HttpURLConnection.HTTP_OK)
            } else {
                trace?.event("$stage: unexpected response")
                echo
            }
        } catch (error: TorrentHttpException) {
            trace?.failure(stage, error)
            when (error.status) {
                HttpURLConnection.HTTP_UNAUTHORIZED, HttpURLConnection.HTTP_FORBIDDEN ->
                    MatrixProbe(echo.baseUrl, error.status)
                else -> echo
            }
        } catch (error: IOException) {
            trace?.failure(stage, error)
            echo
        }
    }

    private suspend fun cleartextEcho(base: String, url: HttpUrl, auth: String?): MatrixProbe =
        LanHttpClient(CONNECT_MS, READ_MS, https.dns).request(url, authorization = auth) {
                status,
                input,
            ->
            if (auth == null && status in REDIRECT_CODES) {
                val location = generateSequence { input.readUtf8LineStrict(MAX_HEADER_BYTES) }
                    .take(MAX_HEADERS).takeWhile { it.isNotEmpty() }
                    .firstOrNull { it.startsWith("Location:", ignoreCase = true) }
                    ?.substringAfter(':')?.trim()?.toHttpUrlOrNull()
                val secure = url.newBuilder().scheme("https").build()
                // Only upgrade the same endpoint. Never replay a POST or follow a different host.
                if (location == secure) {
                    return@request MatrixProbe(secure.toString().removeSuffix("/echo"), status)
                }
            }
            checkEcho(base, status) { readBody(input) }
        }

    internal suspend fun addTorrentAndGetStreamUrl(
        endpoint: ServerEndpoint,
        link: String,
        title: String,
        poster: String,
        onProgress: ((StreamProgress) -> Unit)? = null,
    ): String? = withContext(ioDispatcher) {
        val base = endpoint.baseUrl
        val matrix = endpoint.client == TorrServeClient.MATRIX
        val auth = if (matrix) endpoint.authorization else null
        val trace = coroutineContext[TorrServeTrace]
        val file = addFile(endpoint, link, title, poster, saveTorrents())
            ?: return@withContext null
        val hash = file.hash
        val stream = base.toHttpUrl().newBuilder()
        if (matrix) {
            trace?.event("MatriX: file selected, index=${file.index}")
            stream.addPathSegment("stream")
                .addQueryParameter("link", hash)
                .addQueryParameter("index", file.index.toString())
                .addQueryParameter("play", null)
        } else {
            stream.addPathSegments("api/stream").addPathSegment(hash).addPathSegment("0")
        }
        val url = stream.build()
        if (onProgress != null) {
            trace?.event("Buffer: started")
            var lastStats: StreamProgress.Stats? = null
            StreamBuffer(https, onProgress).prepare(url, auth, includeTail = matrix) {
                observeStats(endpoint, file) { stats ->
                    lastStats = stats
                    onProgress(stats)
                }
            }
            trace?.event("Buffer: OK")
            lastStats?.let { trace?.bufferStats(it) }
        }
        url.toString()
    }

    internal suspend fun preloadNext(
        endpoint: ServerEndpoint,
        link: String,
        title: String,
        poster: String,
    ): TorrentFile? = withContext(ioDispatcher) {
        require(endpoint.client == TorrServeClient.MATRIX)
        val file = addFile(endpoint, link, title, poster, save = false) ?: return@withContext null
        val path = "/stream?link=${file.hash}&index=${file.index}&preload"
        val url = (endpoint.baseUrl + path).toHttpUrl()
        if (url.isHttps) {
            val client = https.newBuilder()
                .readTimeout(PRELOAD_MS.toLong(), TimeUnit.MILLISECONDS)
                .callTimeout(PRELOAD_MS.toLong(), TimeUnit.MILLISECONDS)
                .build()
            secureRequest(url, null, endpoint.authorization, client)
        } else {
            cleartextRequest(url, null, endpoint.authorization, PRELOAD_MS)
        }
        file
    }

    internal suspend fun requestJson(
        url: String,
        body: String?,
        auth: String?,
        upload: MultipartBody? = null,
    ): JsonObject? {
        val target = url.toHttpUrl()
        val text = if (target.isHttps) {
            secureRequest(target, body, auth, upload = upload)
        } else {
            cleartextRequest(target, body, auth, upload = upload)
        }
        return try {
            Json.parseToJsonElement(text) as? JsonObject
        } catch (error: IllegalArgumentException) {
            throw IOException("Invalid torrent server response", error)
        }
    }

    private suspend fun secureRequest(
        url: HttpUrl,
        body: String?,
        auth: String?,
        client: OkHttpClient = https,
        upload: MultipartBody? = null,
    ): String {
        val request = Request.Builder().url(url)
        if (auth != null) request.header("Authorization", auth)
        if (upload != null) request.post(upload)
        if (body != null) request.post(body.toRequestBody("application/json".toMediaType()))
        return client.newCall(request.build()).readCancellable { response ->
            if (!response.isSuccessful) throw TorrentHttpException(response.code)
            response.body.requireBounded().string()
        }
    }

    private suspend fun cleartextRequest(
        url: HttpUrl,
        body: String?,
        auth: String?,
        timeout: Int = READ_MS,
        upload: MultipartBody? = null,
    ): String {
        val client = LanHttpClient(CONNECT_MS, timeout, https.dns)
        return client.request(url, body, auth, upload) { code, input ->
            if (code !in MIN_SUCCESS..MAX_SUCCESS) throw TorrentHttpException(code)
            readBody(input)
        }
    }
}

private suspend fun TorrentServerClient.observeStats(
    endpoint: ServerEndpoint,
    file: TorrentFile,
    onProgress: (StreamProgress.Stats) -> Unit,
) {
    val matrix = endpoint.client == TorrServeClient.MATRIX
    val hash = file.hash
    val url = if (matrix) {
        "${endpoint.baseUrl}/torrents"
    } else {
        endpoint.baseUrl.toHttpUrl().newBuilder()
            .addPathSegments("api/torrents").addPathSegment(hash).build().toString()
    }
    val body = if (matrix) """{"action":"get","hash":"$hash"}""" else null
    // Статистика необязательна. Поток уже можно передать плееру.
    val auth = if (matrix) endpoint.authorization else null
    val milestones = BufferMilestones(coroutineContext[TorrServeTrace])
    while (true) {
        val stats = try {
            requestJson(url, body, auth)?.streamStats(matrix, file.index)
        } catch (_: IOException) {
            null
        }
        if (stats != null) {
            milestones.observe(stats)
            onProgress(stats)
        }
        delay(PEER_REFRESH_MS)
    }
}

private suspend fun TorrentServerClient.addFile(
    endpoint: ServerEndpoint,
    link: String,
    title: String,
    poster: String,
    save: Boolean,
): TorrentFile? {
    val base = endpoint.baseUrl
    val matrix = endpoint.client == TorrServeClient.MATRIX
    val payload = buildJsonObject {
        if (matrix) put("action", "add")
        put("link", link)
        put("title", title)
        put("poster", poster)
        put("category", "")
        put("save_to_db", save)
    }
    val path = if (matrix) "torrents" else "api/torrents"
    val auth = if (matrix) endpoint.authorization else null
    val trace = coroutineContext[TorrServeTrace]
    trace?.event("Add torrent: started")
    val added = try {
        requestJson("$base/$path", payload.toString(), auth)
    } catch (error: TorrentHttpException) {
        val directLink = matrix && link.startsWith("https://", ignoreCase = true)
        val rejected = error.status == HttpURLConnection.HTTP_BAD_REQUEST
        if (!directLink || !rejected || downloader == null) {
            trace?.failure("Add torrent", error)
            throw error
        }
        trace?.event("MatriX: link rejected, uploading torrent")
        uploadTorrent(endpoint, link, title, poster, save)
    } catch (error: IOException) {
        trace?.failure("Add torrent", error)
        throw error
    }
    val hash = added?.field("hash")
    if (hash.isNullOrBlank() || (matrix && !hash.matches(Regex("[0-9a-fA-F]{40}")))) {
        trace?.event("Add torrent: invalid response")
        return null
    }
    trace?.event("Add torrent: OK")
    val index = if (matrix) resolveVideoIndex(endpoint, hash, added) else 1
    return TorrentFile(hash, index)
}

private suspend fun OkHttpClient.secureEcho(base: String, auth: String?): MatrixProbe {
    val url = "$base/echo".toHttpUrl()
    val request = Request.Builder().url(url).apply {
        if (auth != null) header("Authorization", auth)
    }.build()
    return newCall(request).readCancellable { response ->
        checkEcho(base, response.code) { response.peekBody(ECHO_BYTES).string() }
    }
}

private fun JsonObject.isMatrixSettings(): Boolean =
    listOf("CacheSize", "ReaderReadAHead", "PreloadCache").all { key ->
        val value = this[key] as? JsonPrimitive
        value != null && !value.isString && value.longOrNull != null
    }

private fun JsonObject.field(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

internal fun JsonObject.streamStats(matrix: Boolean, index: Int? = null): StreamProgress.Stats {
    // MatriX omits zero counters. Missing SiLO fields are unknown.
    val omitZero = matrix && field("hash") != null
    fun counter(name: String): Long? = if (omitZero && name !in this) {
        0L
    } else {
        field(name)?.toLongOrNull()?.takeIf { it >= 0 }
    }

    val speed = field("download_speed")?.toDoubleOrNull()
        ?.takeIf { it.isFinite() && it >= 0 }?.toLong()
    val selected = index ?: if (matrix) videoIndex() else 1
    val file = (this["file_stats"] as? JsonArray)?.filterIsInstance<JsonObject>()
        ?.firstOrNull { it.field("id")?.toIntOrNull() == selected }
    return StreamProgress.Stats(
        peers = counter("active_peers")?.toIntExactOrNull(),
        seeds = counter("connected_seeders")?.toIntExactOrNull(),
        bytesPerSecond = if (omitZero && "download_speed" !in this) 0L else speed,
        cachedBytes = counter("loaded_size"),
        fileBytes = file?.field("length")?.toLongOrNull()?.takeIf { it > 0 },
        preload = if (matrix) {
            counter("preload_size")?.takeIf { it > 0 }?.let { target ->
                counter("preloaded_bytes")?.let { MatrixPreload(it.coerceAtMost(target), target) }
            }
        } else {
            null
        },
        gettingInfo = matrix && gettingInfo,
    )
}

private fun Long.toIntExactOrNull(): Int? = takeIf { it <= Int.MAX_VALUE }?.toInt()

private inline fun checkEcho(base: String, status: Int, body: () -> String): MatrixProbe {
    if (status !in MIN_SUCCESS..MAX_SUCCESS) return MatrixProbe(base, status)
    val echo = body().trim()
    val valid = echo == "MatriX" || echo.startsWith("MatriX.")
    return MatrixProbe(base, status.takeIf { valid }, echo.substringAfter("MatriX.", ""))
}

private fun readBody(input: okio.BufferedSource): String {
    val headers = generateSequence { input.readUtf8LineStrict(RESPONSE_LIMIT) }
        .takeWhile { it.isNotEmpty() }
    val length = headers.mapNotNull { line ->
        line.takeIf { it.startsWith("Content-Length:", ignoreCase = true) }
            ?.substringAfter(':')?.trim()?.toLongOrNull()
    }.lastOrNull()
    if (length != null && length in 0 until RESPONSE_LIMIT) return input.readUtf8(length)
    if (input.request(RESPONSE_LIMIT)) throw IOException("Torrent server response too large")
    return input.readUtf8()
}
