package com.kraat.lostfilmnewtv.platform.torrserve

import com.kraat.lostfilmnewtv.data.network.LanHttpClient
import com.kraat.lostfilmnewtv.data.network.readCancellable
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.BufferedSource

data class MatrixPreload(val bytes: Long, val target: Long) {
    val percent: Int get() = (bytes.toDouble() / target * PERCENT).toInt().coerceIn(0, PERCENT)
}

sealed interface StreamProgress {
    data class Stats(
        val peers: Int?,
        val seeds: Int? = null,
        val bytesPerSecond: Long? = null,
        val cachedBytes: Long? = null,
        val fileBytes: Long? = null,
        val gettingInfo: Boolean = false,
        val preload: MatrixPreload? = null,
        val lowSpeed: Boolean = false,
    ) : StreamProgress

    data object WaitingForTail : StreamProgress
    data class Buffer(val percent: Int) : StreamProgress
}

internal class StreamBufferException : IOException()

private const val TARGET_BYTES = 4L * 1024 * 1024
private const val TAIL_BYTES = 64L * 1024
private const val TAIL_GRACE_MS = 2000L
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
    suspend fun prepare(
        url: HttpUrl,
        auth: String?,
        includeTail: Boolean,
        observe: suspend () -> Unit,
    ) {
        report(StreamProgress.Buffer(0))
        val ready = withTimeoutOrNull(TIMEOUT_MS.toLong()) {
            val stats = launch(Dispatchers.IO) { observe() }
            // Warm up Matroska metadata in parallel, without blocking a playable prefix.
            val tail = if (includeTail) {
                async(Dispatchers.IO) { readOptionalTail(url, auth) }
            } else {
                null
            }
            try {
                readPrefix(url, auth, adaptive = includeTail)
                coroutineContext[TorrServeTrace]?.event("Buffer: prefix ready")
                if (tail != null) awaitTail(tail)
                report(StreamProgress.Buffer(PERCENT))
                true
            } catch (error: IOException) {
                coroutineContext[TorrServeTrace]?.failure("Buffer", error)
                false
            } finally {
                tail?.cancel()
                stats.cancel()
            }
        }
        if (ready == null) coroutineContext[TorrServeTrace]?.event("Buffer: timeout")
        if (ready != true) throw StreamBufferException()
    }

    private suspend fun readPrefix(url: HttpUrl, auth: String?, adaptive: Boolean) {
        val prefix = AdaptivePrefix(coroutineContext[TorrServeTrace])
        if (adaptive) {
            prefix.prepare {
                withContext(Dispatchers.IO) { readRange(url, auth, prefix) }
            }
        } else {
            readRange(url, auth, prefix)
        }
    }

    private suspend fun awaitTail(tail: Deferred<Unit>) {
        if (!tail.isCompleted) report(StreamProgress.WaitingForTail)
        if (withTimeoutOrNull(TAIL_GRACE_MS) { tail.await() } == null) {
            tail.cancel()
            coroutineContext[TorrServeTrace]?.event("Buffer: tail wait limit")
        }
    }

    private suspend fun readOptionalTail(url: HttpUrl, auth: String?) {
        try {
            readRange(url, auth, prefix = null)
            coroutineContext[TorrServeTrace]?.event("Buffer: tail request finished")
        } catch (_: IOException) {
            coroutineContext[TorrServeTrace]?.event("Buffer: tail unavailable")
        }
    }

    private suspend fun readRange(url: HttpUrl, auth: String?, prefix: AdaptivePrefix?) {
        val tail = prefix == null
        val range = if (tail) "bytes=-$TAIL_BYTES" else "bytes=0-${TARGET_BYTES - 1}"
        if (!url.isHttps) {
            val http = LanHttpClient(TIMEOUT_MS, TIMEOUT_MS, client.dns, range)
            http.request(url, authorization = auth) { status, input ->
                val headers = generateSequence { input.readUtf8LineStrict(HEADER_LIMIT) }
                    .take(HEADER_COUNT).takeWhile { it.isNotEmpty() }
                    .associate {
                        it.substringBefore(':').lowercase() to it.substringAfter(':').trim()
                    }
                checkResponse(status, headers["content-type"])
                readBody(input, headers["content-length"]?.toLongOrNull(), prefix, status)
            }
            return
        }
        val request = Request.Builder().url(url).header("Range", range)
        if (auth != null) request.header("Authorization", auth)
        val http = client.newBuilder()
            .callTimeout(TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .build()
        http.newCall(request.build()).readCancellable { response ->
            checkResponse(response.code, response.header("Content-Type"))
            readBody(response.body.source(), response.body.contentLength(), prefix, response.code)
        }
    }

    private fun checkResponse(status: Int, type: String?) {
        if (status != OK && status != PARTIAL_CONTENT) throw TorrentHttpException(status)
        if (type?.startsWith("text/") == true || type?.contains("json") == true) {
            throw StreamBufferException()
        }
    }

    private fun readBody(
        input: BufferedSource,
        length: Long?,
        prefix: AdaptivePrefix?,
        status: Int,
    ) {
        val limit = if (prefix == null) TAIL_BYTES else TARGET_BYTES
        val target = length?.takeIf { it > 0 }?.coerceAtMost(limit) ?: limit
        if (prefix == null) {
            if (status == PARTIAL_CONTENT) input.skip(target)
            return
        }
        input.require(1)
        prefix.firstByte()
        var consumed = 0L
        for (percent in 1..PERCENT) {
            val next = target * percent / PERCENT
            input.skip(next - consumed)
            consumed = next
            prefix.consumed(consumed)
            if (percent < PERCENT) report(StreamProgress.Buffer(percent))
        }
    }
}
