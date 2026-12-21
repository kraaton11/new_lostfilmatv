package com.kraat.lostfilmnewtv.platform.torrserve

import com.kraat.lostfilmnewtv.data.network.LanHttpClient
import com.kraat.lostfilmnewtv.data.network.RESPONSE_LIMIT
import com.kraat.lostfilmnewtv.data.network.readCancellable
import com.kraat.lostfilmnewtv.data.network.requireBounded
import java.io.IOException
import java.util.concurrent.TimeUnit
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
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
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
private const val MIN_SUCCESS = 200
private const val MAX_SUCCESS = 299

internal class ServerEndpoint(
    val baseUrl: String,
    val client: TorrServeClient,
    val authorization: String? = null,
)

internal data class MatrixProbe(val baseUrl: String, val status: Int?)

class TorrentServerClient(
    okHttpClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val saveTorrents: suspend () -> Boolean = { true },
) {
    private val https = okHttpClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(CONNECT_MS.toLong(), TimeUnit.MILLISECONDS)
        .readTimeout(READ_MS.toLong(), TimeUnit.MILLISECONDS)
        .build()

    suspend fun isSiloAvailable(baseUrl: String): Boolean = withContext(ioDispatcher) {
        val base = normalizeServerBaseUrl(baseUrl) ?: return@withContext false
        try {
            requestJson("$base/api/system/ping", null, null)?.field("status") == "ok"
        } catch (_: IOException) {
            false
        }
    }

    internal suspend fun detect(
        baseUrl: String,
        authorization: (String) -> String? = { null },
    ): ServerEndpoint? = withContext(ioDispatcher) {
        val base = normalizeServerBaseUrl(baseUrl) ?: return@withContext null
        if (isSiloAvailable(base)) return@withContext ServerEndpoint(base, TorrServeClient.SILO)
        val auth = authorization(baseUrl)
        val probe = probeMatrix(base, auth)
        ServerEndpoint(probe.baseUrl, TorrServeClient.MATRIX, auth)
            .takeIf { probe.status in MIN_SUCCESS..MAX_SUCCESS }
    }

    internal suspend fun probeMatrix(base: String, auth: String? = null): MatrixProbe {
        val url = "$base/echo".toHttpUrl()
        return try {
            if (url.isHttps) {
                MatrixProbe(base, secureEcho(url, auth))
            } else {
                val probe = cleartextEcho(base, url, auth)
                if (probe.baseUrl == base) {
                    probe
                } else {
                    probe.copy(status = secureEcho("${probe.baseUrl}/echo".toHttpUrl(), null))
                }
            }
        } catch (_: IOException) {
            MatrixProbe(base, null)
        }
    }

    private suspend fun secureEcho(url: HttpUrl, auth: String?): Int? {
        val request = Request.Builder().url(url).apply {
            if (auth != null) header("Authorization", auth)
        }.build()
        return https.newCall(request).readCancellable { response ->
            checkEcho(response.code) { response.peekBody(ECHO_BYTES).string() }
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
            MatrixProbe(base, checkEcho(status) { readBody(input) })
        }

    internal suspend fun addMagnetAndGetStreamUrl(
        endpoint: ServerEndpoint,
        magnet: String,
        title: String,
        poster: String,
        onProgress: ((StreamProgress) -> Unit)? = null,
    ): String? = withContext(ioDispatcher) {
        val base = endpoint.baseUrl
        val matrix = endpoint.client == TorrServeClient.MATRIX
        val payload = buildJsonObject {
            if (matrix) put("action", "add")
            put("link", magnet)
            put("title", title)
            put("poster", poster)
            put("category", "")
            put("save_to_db", saveTorrents())
        }
        val path = if (matrix) "torrents" else "api/torrents"
        val auth = if (matrix) endpoint.authorization else null
        val hash = requestJson("$base/$path", payload.toString(), auth)?.field("hash")
        if (hash.isNullOrBlank() || (matrix && !hash.matches(Regex("[0-9a-fA-F]{40}")))) {
            return@withContext null
        }
        val stream = base.toHttpUrl().newBuilder()
        if (matrix) {
            stream.addPathSegment("stream")
                .addQueryParameter("link", hash)
                .addQueryParameter("index", "1")
                .addQueryParameter("play", null)
        } else {
            stream.addPathSegments("api/stream").addPathSegment(hash).addPathSegment("0")
        }
        val url = stream.build()
        if (onProgress != null) {
            StreamBuffer(https, onProgress).prepare(url, auth, includeTail = matrix) {
                observeStats(endpoint, hash, onProgress)
            }
        }
        url.toString()
    }

    private suspend fun observeStats(
        endpoint: ServerEndpoint,
        hash: String,
        onProgress: (StreamProgress.Stats) -> Unit,
    ) {
        val matrix = endpoint.client == TorrServeClient.MATRIX
        val url = if (matrix) {
            "${endpoint.baseUrl}/torrents"
        } else {
            endpoint.baseUrl.toHttpUrl().newBuilder()
                .addPathSegments("api/torrents").addPathSegment(hash).build().toString()
        }
        val body = if (matrix) """{"action":"get","hash":"$hash"}""" else null
        // Статистика необязательна. Поток уже можно передать плееру.
        val auth = if (matrix) endpoint.authorization else null
        while (true) {
            val stats = try {
                requestJson(url, body, auth)?.streamStats(matrix)
            } catch (_: IOException) {
                null
            }
            if (stats != null) onProgress(stats)
            delay(PEER_REFRESH_MS)
        }
    }

    private suspend fun requestJson(url: String, body: String?, auth: String?): JsonObject? {
        val target = url.toHttpUrl()
        val text = if (target.isHttps) {
            secureRequest(target, body, auth)
        } else {
            cleartextRequest(target, body, auth)
        }
        return try {
            Json.parseToJsonElement(text) as? JsonObject
        } catch (error: IllegalArgumentException) {
            throw IOException("Invalid torrent server response", error)
        }
    }

    private suspend fun secureRequest(url: HttpUrl, body: String?, auth: String?): String {
        val request = Request.Builder().url(url)
        if (auth != null) request.header("Authorization", auth)
        if (body != null) request.post(body.toRequestBody("application/json".toMediaType()))
        return https.newCall(request.build()).readCancellable { response ->
            if (!response.isSuccessful) throw IOException("Torrent server HTTP ${response.code}")
            response.body.requireBounded().string()
        }
    }

    private suspend fun cleartextRequest(url: HttpUrl, body: String?, auth: String?): String =
        LanHttpClient(CONNECT_MS, READ_MS, https.dns).request(url, body, auth) { status, input ->
            if (status !in
                MIN_SUCCESS..MAX_SUCCESS
            ) {
                throw IOException("Torrent server HTTP $status")
            }
            readBody(input)
        }
}

private fun JsonObject.field(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

internal fun JsonObject.streamStats(matrix: Boolean): StreamProgress.Stats {
    // MatriX omits zero counters. Missing SiLO fields are unknown.
    val omitZero = matrix && field("hash") != null
    fun counter(name: String): Long? = if (omitZero && name !in this) {
        0L
    } else {
        field(name)?.toLongOrNull()?.takeIf { it >= 0 }
    }

    val speed = field("download_speed")?.toDoubleOrNull()
        ?.takeIf { it.isFinite() && it >= 0 }?.toLong()
    val file = (this["file_stats"] as? JsonArray)?.filterIsInstance<JsonObject>()
        ?.firstOrNull { it.field("id") == "1" }
    return StreamProgress.Stats(
        peers = counter("active_peers")?.toIntExactOrNull(),
        seeds = counter("connected_seeders")?.toIntExactOrNull(),
        bytesPerSecond = if (omitZero && "download_speed" !in this) 0L else speed,
        cachedBytes = counter("loaded_size"),
        fileBytes = file?.field("length")?.toLongOrNull()?.takeIf { it > 0 },
        gettingInfo = matrix && field("stat_string") == "Torrent getting info",
    )
}

private fun Long.toIntExactOrNull(): Int? = takeIf { it <= Int.MAX_VALUE }?.toInt()

private inline fun checkEcho(status: Int, body: () -> String): Int? {
    if (status !in MIN_SUCCESS..MAX_SUCCESS) return status
    val echo = body().trim()
    return status.takeIf { echo == "MatriX" || echo.startsWith("MatriX.") }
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
