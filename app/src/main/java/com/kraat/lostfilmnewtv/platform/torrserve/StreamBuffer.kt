package com.kraat.lostfilmnewtv.platform.torrserve

import com.kraat.lostfilmnewtv.data.network.LanHttpClient
import com.kraat.lostfilmnewtv.data.network.readCancellable
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.BufferedSource

sealed interface StreamProgress {
    data class Peers(val count: Int) : StreamProgress
    data class Buffer(val percent: Int) : StreamProgress
}

internal class StreamBufferException : IOException()

private const val TARGET_BYTES = 4L * 1024 * 1024
private const val TIMEOUT_MS = 90_000
private const val HEADER_LIMIT = 8192L
private const val HEADER_COUNT = 64
private const val PARTIAL_CONTENT = 206
private const val OK = 200
private const val PERCENT = 100

internal class StreamBuffer(
    private val client: OkHttpClient,
    private val report: (StreamProgress) -> Unit,
) {
    suspend fun prepare(url: HttpUrl, auth: String?, observe: suspend () -> Unit) {
        report(StreamProgress.Buffer(0))
        val ready = withTimeoutOrNull(TIMEOUT_MS.toLong()) {
            val stats = launch(Dispatchers.IO) { observe() }
            try {
                if (url.isHttps) readSecure(url, auth) else readHttp(url, auth)
                true
            } catch (_: IOException) {
                false
            } finally {
                stats.cancel()
            }
        }
        if (ready != true) throw StreamBufferException()
    }

    private suspend fun readSecure(url: HttpUrl, auth: String?) {
        val request = Request.Builder().url(url).header("Range", "bytes=0-${TARGET_BYTES - 1}")
        if (auth != null) request.header("Authorization", auth)
        val http = client.newBuilder()
            .callTimeout(TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .build()
        http.newCall(request.build()).readCancellable { response ->
            checkResponse(response.code, response.header("Content-Type"))
            readPrefix(response.body.source(), response.body.contentLength())
        }
    }

    private suspend fun readHttp(url: HttpUrl, auth: String?) {
        val http = LanHttpClient(TIMEOUT_MS, TIMEOUT_MS, client.dns, TARGET_BYTES)
        http.request(url, authorization = auth) { status, input ->
            val headers = generateSequence { input.readUtf8LineStrict(HEADER_LIMIT) }
                .take(HEADER_COUNT).takeWhile { it.isNotEmpty() }
                .associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
            checkResponse(status, headers["content-type"])
            readPrefix(input, headers["content-length"]?.toLongOrNull() ?: -1L)
        }
    }

    private fun checkResponse(status: Int, type: String?) {
        if (status != OK && status != PARTIAL_CONTENT) throw StreamBufferException()
        if (type?.startsWith("text/") == true || type?.contains("json") == true) {
            throw StreamBufferException()
        }
    }

    private fun readPrefix(input: BufferedSource, length: Long) {
        val target = if (length > 0) minOf(TARGET_BYTES, length) else TARGET_BYTES
        var consumed = 0L
        for (percent in 1..PERCENT) {
            val next = target * percent / PERCENT
            input.skip(next - consumed)
            consumed = next
            report(StreamProgress.Buffer(percent))
        }
    }
}
