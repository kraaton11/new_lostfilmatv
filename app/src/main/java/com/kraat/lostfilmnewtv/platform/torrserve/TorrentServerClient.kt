package com.kraat.lostfilmnewtv.platform.torrserve

import com.kraat.lostfilmnewtv.data.network.LanHttpClient
import com.kraat.lostfilmnewtv.data.network.RESPONSE_LIMIT
import com.kraat.lostfilmnewtv.data.network.readCancellable
import com.kraat.lostfilmnewtv.data.network.requireBounded
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

private const val CONNECT_MS = 4000
private const val READ_MS = 8000
private const val MIN_SUCCESS = 200
private const val MAX_SUCCESS = 299

internal data class ServerEndpoint(val baseUrl: String, val client: TorrServeClient)

internal data class MatrixProbe(val baseUrl: String, val status: Int?)

class TorrentServerClient(
    okHttpClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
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
            request("$base/api/system/ping", "status") == "ok"
        } catch (_: IOException) {
            false
        }
    }

    internal suspend fun detect(baseUrl: String): ServerEndpoint? = withContext(ioDispatcher) {
        val base = normalizeServerBaseUrl(baseUrl) ?: return@withContext null
        if (isSiloAvailable(base)) return@withContext ServerEndpoint(base, TorrServeClient.SILO)
        val probe = probeMatrix(base)
        ServerEndpoint(probe.baseUrl, TorrServeClient.MATRIX).takeIf { probe.status in MIN_SUCCESS..MAX_SUCCESS }
    }

    internal suspend fun probeMatrix(base: String, login: String = "", password: String = ""): MatrixProbe {
        val url = "$base/echo".toHttpUrl()
        val auth = if (login.isNotEmpty() || password.isNotEmpty()) Credentials.basic(login, password) else null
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
            checkEcho(response.code) { response.peekBody(64L).string() }
        }
    }

    private suspend fun cleartextEcho(base: String, url: HttpUrl, auth: String?): MatrixProbe =
        LanHttpClient(CONNECT_MS, READ_MS, https.dns).request(url, authorization = auth) { status, input ->
            if (auth == null && status in setOf(301, 302, 307, 308)) {
                val location = generateSequence { input.readUtf8LineStrict(8192L) }
                    .take(64).takeWhile { it.isNotEmpty() }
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

    private inline fun checkEcho(status: Int, body: () -> String): Int? {
        if (status !in MIN_SUCCESS..MAX_SUCCESS) return status
        val echo = body().trim()
        return status.takeIf { echo == "MatriX" || echo.startsWith("MatriX.") }
    }

    suspend fun addMagnetAndGetStreamUrl(
        baseUrl: String,
        magnet: String,
        title: String,
        poster: String,
        server: TorrServeClient = TorrServeClient.SILO,
    ): String? = withContext(ioDispatcher) {
        val base = normalizeServerBaseUrl(baseUrl) ?: return@withContext null
        val matrix = server == TorrServeClient.MATRIX
        val payload = buildJsonObject {
            if (matrix) put("action", "add")
            put("link", magnet)
            put("title", title)
            put("poster", poster)
            put("category", "")
            put("save_to_db", true)
        }
        val endpoint = if (matrix) "torrents" else "api/torrents"
        val hash = request("$base/$endpoint", "hash", payload.toString())
        if (matrix) {
            return@withContext hash?.takeIf { it.matches(Regex("[0-9a-fA-F]{40}")) }?.let {
                base.toHttpUrl().newBuilder().addPathSegment("stream")
                    .addQueryParameter("link", it)
                    .addQueryParameter("index", "1")
                    .addQueryParameter("play", null)
                    .build().toString()
            }
        }
        hash?.takeIf { it.isNotBlank() }?.let {
            base.toHttpUrl().newBuilder().addPathSegments("api/stream")
                .addPathSegment(it).addPathSegment("0").build().toString()
        }
    }

    private suspend fun fetch(url: String, body: String?): String {
        val target = url.toHttpUrl()
        return if (target.isHttps) secureRequest(target, body) else cleartextRequest(target, body)
    }

    private suspend fun request(url: String, field: String, body: String? = null): String? {
        val text = fetch(url, body)
        val json = try {
            Json.parseToJsonElement(text) as? JsonObject
        } catch (error: IllegalArgumentException) {
            throw IOException("Invalid torrent server response", error)
        }
        return (json?.get(field) as? JsonPrimitive)?.contentOrNull
    }

    private suspend fun secureRequest(url: HttpUrl, body: String?): String {
        val request = Request.Builder().url(url)
        if (body != null) request.post(body.toRequestBody("application/json".toMediaType()))
        return https.newCall(request.build()).readCancellable { response ->
            if (!response.isSuccessful) throw IOException("Torrent server HTTP ${response.code}")
            response.body.requireBounded().string()
        }
    }

    private suspend fun cleartextRequest(url: HttpUrl, body: String?): String =
        LanHttpClient(CONNECT_MS, READ_MS, https.dns).request(url, body) { status, input ->
            if (status !in MIN_SUCCESS..MAX_SUCCESS) throw IOException("Torrent server HTTP $status")
            readBody(input)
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
}
