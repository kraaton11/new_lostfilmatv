package com.kraat.lostfilmnewtv.data.network

import coil3.EventListener
import coil3.decode.DataSource
import coil3.getExtra
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import java.io.IOException
import java.net.HttpURLConnection
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Response
import okio.ByteString.Companion.encodeUtf8

internal enum class ArtworkKind {
    POSTER,
    BACKDROP,
    OTHER,
}

internal fun kind(data: Any, backdrop: Boolean): ArtworkKind {
    val path = data.toString().toHttpUrlOrNull()?.encodedPath.orEmpty()
    return when {
        backdrop ||
            path.endsWith("/Background.jpg", true) ||
            path.contains("/Posters/e_", true) -> ArtworkKind.BACKDROP
        path.contains("/Posters/", true) -> ArtworkKind.POSTER
        else -> ArtworkKind.OTHER
    }
}

internal enum class Metric {
    START,
    RAM,
    DISK,
    NETWORK,
    LOCAL,
    ERROR,
    CANCEL,
    HTTP,
    BYTES,
    MISSING,
    REPEAT,
    FAILURE,
    FALLBACK,
    PARTIAL,
    UNREAD,
}

internal class ArtworkStats {
    private val counts = ArtworkKind.entries.associateWith { LongArray(Metric.entries.size) }
    private val missing = mutableSetOf<okio.ByteString>()
    private var calls = 0

    @Synchronized
    fun add(category: ArtworkKind, metric: Metric, amount: Long = 1) {
        counts.getValue(category)[metric.ordinal] += amount
    }

    @Synchronized
    fun snapshot() = counts.mapValues { (_, values) ->
        Metric.entries.associateWith { values[it.ordinal] }
    }

    @Synchronized
    fun payload() = "$calls " + counts.values.joinToString(" ") { it.joinToString(",") }

    fun listener(request: ImageRequest) = object : EventListener() {
        private val category = kind(request.data, request.getExtra(IS_BACKDROP))

        override fun onStart(request: ImageRequest) = add(category, Metric.START)

        override fun onCancel(request: ImageRequest) = add(category, Metric.CANCEL)

        override fun onError(request: ImageRequest, result: ErrorResult) =
            add(category, Metric.ERROR)

        override fun onSuccess(request: ImageRequest, result: SuccessResult) {
            val metric = when (result.dataSource) {
                DataSource.MEMORY_CACHE -> Metric.RAM
                DataSource.DISK -> Metric.DISK
                DataSource.NETWORK -> Metric.NETWORK
                else -> Metric.LOCAL
            }
            add(category, metric)
        }
    }

    fun http(category: ArtworkKind) = object : okhttp3.EventListener() {
        private var statusError = false
        private var length = -1L
        private var hasResponse = false

        override fun callStart(call: Call) {
            synchronized(this@ArtworkStats) { calls++ }
        }

        override fun requestHeadersEnd(call: Call, request: okhttp3.Request) {
            hasResponse = false
            statusError = false
            add(category, Metric.HTTP)
        }

        override fun responseHeadersEnd(call: Call, response: Response) {
            hasResponse = true
            length = response.header("Content-Length")?.toLongOrNull() ?: -1L
            statusError = response.code >= HttpURLConnection.HTTP_BAD_REQUEST
            if (response.code == HttpURLConnection.HTTP_NOT_FOUND) {
                val url = response.request.url.newBuilder().username(
                    "",
                ).password("").fragment(null).build()
                val key = url.toString().encodeUtf8().sha256()
                synchronized(this@ArtworkStats) {
                    add(category, Metric.MISSING)
                    if (!missing.add(key)) add(category, Metric.REPEAT)
                }
            } else if (statusError) {
                add(category, Metric.FAILURE)
            }
        }

        override fun responseBodyEnd(call: Call, byteCount: Long) {
            // Redirects and errors may be closed without consuming their declared body.
            // Never force a read or substitute Content-Length for observed bytes.
            add(category, Metric.BYTES, byteCount)
            if (byteCount < length) add(category, Metric.UNREAD)
        }

        override fun responseFailed(call: Call, ioe: IOException) {
            if (hasResponse) add(category, Metric.PARTIAL)
        }

        override fun callEnd(call: Call) {
            synchronized(this@ArtworkStats) { calls-- }
        }

        override fun callFailed(call: Call, ioe: IOException) {
            if (!call.isCanceled() && !statusError) add(category, Metric.FAILURE)
            callEnd(call)
        }
    }
}
