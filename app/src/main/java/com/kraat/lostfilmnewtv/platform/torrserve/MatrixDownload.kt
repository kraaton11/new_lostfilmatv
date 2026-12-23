package com.kraat.lostfilmnewtv.platform.torrserve

import com.kraat.lostfilmnewtv.data.network.LanHttpClient
import com.kraat.lostfilmnewtv.data.network.readCancellable
import java.io.IOException
import java.net.HttpURLConnection
import java.util.concurrent.TimeUnit
import kotlin.time.TimeSource
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

private const val SIZE_MB = 8
private const val SIZE_BYTES = SIZE_MB * 1024L * 1024
private const val CONNECT_MS = 4000
private const val DOWNLOAD_MS = 30000
private const val HEADER_BYTES = 8192L
private const val HEADER_COUNT = 64
private const val BITS_PER_BYTE = 8
private const val NANOS_PER_MICROSECOND = 1000

data class MatrixSpeed(val latencyMs: Long, val megabitsPerSecond: Double)

internal suspend fun OkHttpClient.measureDownload(endpoint: ServerEndpoint): Double {
    require(endpoint.client == TorrServeClient.MATRIX)
    val url = "${endpoint.baseUrl}/download/$SIZE_MB".toHttpUrl()
    val start = TimeSource.Monotonic.markNow()
    if (url.isHttps) {
        val request = Request.Builder().url(url).header("Cache-Control", "no-cache")
        endpoint.authorization?.let { request.header("Authorization", it) }
        newBuilder().followRedirects(false).followSslRedirects(false)
            .callTimeout(DOWNLOAD_MS.toLong(), TimeUnit.MILLISECONDS).build()
            .newCall(request.build()).readCancellable { response ->
                checkDownload(response.code, response.body.contentLength())
                response.body.source().skip(SIZE_BYTES)
            }
    } else {
        LanHttpClient(CONNECT_MS, DOWNLOAD_MS, dns)
            .request(url, authorization = endpoint.authorization) { status, input ->
                var length: Long? = null
                repeat(HEADER_COUNT) {
                    val line = input.readUtf8LineStrict(HEADER_BYTES)
                    if (line.isEmpty()) {
                        checkDownload(status, length)
                        input.skip(SIZE_BYTES)
                        return@request
                    }
                    if (line.startsWith("Content-Length:", true)) {
                        length = line.substringAfter(':').trim().toLongOrNull()
                    }
                }
                throw IOException("Too many headers")
            }
    }
    val elapsed = start.elapsedNow().inWholeNanoseconds.coerceAtLeast(1)
    return SIZE_BYTES.toDouble() * BITS_PER_BYTE * NANOS_PER_MICROSECOND / elapsed
}

private fun checkDownload(status: Int, length: Long?) {
    if (status != HttpURLConnection.HTTP_OK || length != SIZE_BYTES) {
        throw IOException("Invalid test download")
    }
}
