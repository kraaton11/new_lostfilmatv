package com.kraat.lostfilmnewtv.playback

import com.kraat.lostfilmnewtv.data.network.LanHttpClient
import com.kraat.lostfilmnewtv.data.network.readCancellable
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeTrace
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.coroutines.coroutineContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.BufferedSource
import okio.buffer
import okio.sink

private const val CONNECT_MS = 4000
private const val READ_MS = 90000
private const val RELAY_BUFFER_BYTES = 65536
private val successful = 200..299
private const val OK = 200
private const val PARTIAL = 206

internal class MatrixStream @Inject constructor(client: OkHttpClient) {
    private val https = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    suspend fun prepare(stream: String, authorization: String?): StreamResponse {
        val url = stream.toHttpUrl()
        if (authorization == null || request(url, null, "bytes=0-0", null, true) in successful) {
            return redirect(stream).traced("redirect 302")
        }
        val proxy: StreamResponse = { output, range, head ->
            val status = request(url, authorization, range, output, head)
            if (status != OK && status != PARTIAL) {
                coroutineContext[TorrServeTrace]?.event("Playlist proxy: HTTP $status, sent 502")
            }
        }
        return proxy.traced("proxy")
    }

    private fun StreamResponse.traced(mode: String): StreamResponse = { output, range, head ->
        val method = if (head) "HEAD" else "GET"
        val offset = range?.substringAfter("=")?.substringBefore("-")?.toLongOrNull()
        val trace = coroutineContext[TorrServeTrace]
        trace?.event("Playlist $method: $mode, offset=${offset ?: "none"}")
        invoke(output, range, head)
    }

    private suspend fun request(
        url: HttpUrl,
        authorization: String?,
        range: String?,
        output: OutputStream?,
        head: Boolean,
    ): Int {
        if (!url.isHttps) {
            return LanHttpClient(CONNECT_MS, READ_MS, https.dns, range)
                .request(url, authorization = authorization) { status, source ->
                    if (output != null) {
                        val headers = mutableMapOf<String, String>()
                        var remaining = MAX_STREAM_HEADERS
                        while (true) {
                            if (--remaining == 0) throw IOException("Too many headers")
                            val line = source.readUtf8LineStrict(STREAM_HEADER_BYTES)
                            if (line.isEmpty()) break
                            headers[line.substringBefore(':').lowercase()] =
                                line.substringAfter(':').trim()
                        }
                        source.timeout().clearDeadline()
                        relay(output, head, status, source, headers::get)
                    }
                    status
                }
        }
        val request = Request.Builder().url(url)
        if (authorization != null) request.header("Authorization", authorization)
        if (range != null) request.header("Range", range)
        return https.newCall(request.build()).readCancellable { response ->
            if (output != null) {
                relay(output, head, response.code, response.body.source()) { response.header(it) }
            }
            response.code
        }
    }

    private fun relay(
        output: OutputStream,
        head: Boolean,
        status: Int,
        body: BufferedSource,
        header: (String) -> String?,
    ) {
        if (status != OK && status != PARTIAL) {
            output.write("HTTP/1.1 502 Error\r\nConnection: close\r\n\r\n".toByteArray())
            return
        }
        val headers = buildString {
            append("HTTP/1.1 $status OK\r\nConnection: close\r\n")
            for (name in listOf(
                "content-type",
                "content-length",
                "content-range",
                "accept-ranges",
            )) {
                val value = header(name) ?: continue
                if ('\r' !in value && '\n' !in value) append("$name: $value\r\n")
            }
            append("\r\n")
        }
        output.write(headers.toByteArray())
        if (head) return
        val length = header("content-length")?.toLongOrNull()
        if (length != null && length >= 0) {
            output.sink().buffer().apply {
                write(body, length)
                flush()
            }
        } else {
            body.inputStream().copyTo(output, RELAY_BUFFER_BYTES)
        }
    }
}
