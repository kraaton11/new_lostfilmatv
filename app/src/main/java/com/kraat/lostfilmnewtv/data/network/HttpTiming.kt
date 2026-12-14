package com.kraat.lostfilmnewtv.data.network

import android.util.Log
import com.kraat.lostfilmnewtv.BuildConfig
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.TimeSource
import okhttp3.Call
import okhttp3.Connection
import okhttp3.EventListener
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Response

internal fun OkHttpClient.Builder.withDebugTiming(): OkHttpClient.Builder = apply {
    if (BuildConfig.DEBUG) {
        eventListenerFactory { HttpTiming() }
    }
}

// Only fixed categories are logged. Even the path can contain account or playback credentials.
private fun operation(url: HttpUrl): String {
    val path = url.encodedPath
    return when {
        path == "/v_search.php" -> "playback-redirect"
        path.startsWith("/V/") -> "playback-options"
        path.contains("/episode_") -> "episode"
        path.startsWith("/series/") -> "series"
        path.startsWith("/movies/") -> "movie"
        path == "/ajaxik.php" -> "ajax"
        path.startsWith("/repos/") -> "update"
        path.endsWith(".jpg") || path.endsWith(".webp") -> "image"
        else -> "other"
    }
}

private val sequence = AtomicLong()

private fun writeTiming(message: String) {
    Log.d("HttpTiming", message)
}

@Suppress("TooManyFunctions")
internal class HttpTiming(private val write: (String) -> Unit = ::writeTiming) : EventListener() {
    private val id = sequence.incrementAndGet()
    private var start = TimeSource.Monotonic.markNow()
    private var operation = "other"
    private val stages = StringBuffer()

    override fun callStart(call: Call) {
        start = TimeSource.Monotonic.markNow()
        operation = operation(call.request().url)
    }

    override fun dnsStart(call: Call, domainName: String) = mark("dnsStart")

    override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<InetAddress>) =
        mark("dnsEnd")

    override fun connectionAcquired(call: Call, connection: Connection) = mark("connected")

    override fun requestHeadersStart(call: Call) = mark("send")

    override fun responseHeadersEnd(call: Call, response: Response) = mark("http${response.code}")

    override fun cacheHit(call: Call, response: Response) = mark("cache${response.code}")

    override fun callEnd(call: Call) = finish("end")

    override fun callFailed(call: Call, ioe: IOException) =
        finish(if (call.isCanceled()) "cancelled" else "failed")

    private fun mark(stage: String) {
        stages.append(" $stage=${start.elapsedNow().inWholeMilliseconds}")
    }

    private fun finish(outcome: String) {
        mark(outcome)
        write("#$id $operation elapsedMs$stages")
    }
}
