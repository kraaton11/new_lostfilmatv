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

class SiloServerClient(
    okHttpClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val https = okHttpClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(CONNECT_MS.toLong(), TimeUnit.MILLISECONDS)
        .readTimeout(READ_MS.toLong(), TimeUnit.MILLISECONDS)
        .build()

    suspend fun isAvailable(baseUrl: String): Boolean = withContext(ioDispatcher) {
        val base = normalizeSiloBaseUrl(baseUrl) ?: return@withContext false
        try {
            request("$base/api/system/ping", "status") == "ok"
        } catch (_: IOException) {
            false
        }
    }

    suspend fun addMagnetAndGetStreamUrl(
        baseUrl: String,
        magnet: String,
        title: String,
        poster: String,
    ): String? = withContext(ioDispatcher) {
        val base = normalizeSiloBaseUrl(baseUrl) ?: return@withContext null
        val payload = buildJsonObject {
            put("link", magnet)
            put("title", title)
            put("poster", poster)
            put("category", "")
            put("save_to_db", true)
        }
        val hash = request("$base/api/torrents", "hash", payload.toString())
        hash?.takeIf { it.isNotBlank() }?.let {
            base.toHttpUrl().newBuilder().addPathSegments("api/stream")
                .addPathSegment(it).addPathSegment("0").build().toString()
        }
    }

    private suspend fun request(url: String, field: String, body: String? = null): String? {
        val target = url.toHttpUrl()
        val text = if (target.isHttps) secureRequest(target, body) else localRequest(target, body)
        val json = try {
            Json.parseToJsonElement(text) as? JsonObject
        } catch (error: IllegalArgumentException) {
            throw IOException("Invalid SiLO response", error)
        }
        return (json?.get(field) as? JsonPrimitive)?.contentOrNull
    }

    private suspend fun secureRequest(url: HttpUrl, body: String?): String {
        val request = Request.Builder().url(url)
        if (body != null) request.post(body.toRequestBody("application/json".toMediaType()))
        return https.newCall(request.build()).readCancellable { response ->
            if (!response.isSuccessful) throw IOException("SiLO HTTP ${response.code}")
            response.body.requireBounded().string()
        }
    }

    private suspend fun localRequest(url: HttpUrl, body: String?): String =
        LanHttpClient(CONNECT_MS, READ_MS).request(url, body) { status, input ->
            if (status !in MIN_SUCCESS..MAX_SUCCESS) throw IOException("SiLO HTTP $status")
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
        if (input.request(RESPONSE_LIMIT)) throw IOException("SiLO response too large")
        return input.readUtf8()
    }
}

fun normalizeSiloBaseUrl(raw: String): String? {
    val value = raw.trim()
    val url = if ("://" in value) value else "http://$value"
    return url.toHttpUrlOrNull()?.newBuilder()?.username("")?.password("")
        ?.encodedPath("/")?.query(null)?.fragment(null)?.build()?.toString()?.trimEnd('/')
}
