package com.kraat.lostfilmnewtv.platform.torrserve

import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.Instant
import javax.net.ssl.SSLException
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.time.TimeSource

internal class TorrentHttpException(val status: Int) : IOException("Torrent server HTTP $status")

/** One coroutine tree per attempt. A late callback cannot update a newer attempt. */
internal class TorrServeTrace : AbstractCoroutineContextElement(Key) {
    private val start = TimeSource.Monotonic.markNow()
    private val lines = mutableListOf("Started: ${Instant.now()}")

    @Synchronized
    fun snapshot(): List<String> = lines.toList()

    // Only fixed descriptions, numeric counters and normalized endpoints belong here.
    @Synchronized
    fun event(description: String) {
        // Keep launch context and recent events even if a player retries indefinitely.
        if (lines.size >= MAX_LINES) lines.removeAt(KEEP_FIRST)
        lines.add("+${start.elapsedNow().inWholeMilliseconds} ms  $description")
    }

    private var playerStart: kotlin.time.TimeMark? = null

    fun vimuLaunching(startFrom: Int) {
        playerStart = TimeSource.Monotonic.markNow()
        event("ViMu: launching, startFromMs=$startFrom")
    }

    fun vimuReturned(code: Int, index: Int, position: Int?, duration: Int?) {
        val elapsed = playerStart?.elapsedNow()?.inWholeMilliseconds
        val item = if (index >= 0) (index + 1).toString() else "unknown"
        event(
            "ViMu: returned, code=$code, item=$item, elapsedMs=${elapsed ?: "unknown"}, " +
                "positionMs=${position ?: "missing"}, durationMs=${duration ?: "missing"}",
        )
    }

    fun launchResult(result: TorrServeOpenResult) = event(
        when (result) {
            TorrServeOpenResult.Success -> "Launch: OK"
            TorrServeOpenResult.BufferError -> "Launch: buffer failed"
            TorrServeOpenResult.Unavailable -> "Launch: unavailable"
            TorrServeOpenResult.ServerTimeout -> "Launch: server timeout"
            is TorrServeOpenResult.PreparationError -> "Launch: server preparation failed"
            TorrServeOpenResult.LaunchError -> "Launch: failed"
        },
    )

    fun silo(base: String, elapsedMs: Long, available: Boolean, version: String?) {
        val result = if (available) "OK" else "unexpected response"
        event(
            "SiLO ($base): $result, response: $elapsedMs ms, " +
                "version: ${number(version)}, auth: not sent",
        )
    }

    fun matrix(probe: MatrixProbe, elapsedMs: Long, credentials: Boolean, error: IOException?) {
        val status = probe.status
        val outcome = when {
            error != null -> reason(error)
            status == null -> "unexpected response"
            probe.available -> "OK"
            else -> "HTTP $status"
        }
        val auth = when {
            status == HttpURLConnection.HTTP_UNAUTHORIZED ||
                status == HttpURLConnection.HTTP_FORBIDDEN -> "rejected"
            !credentials -> "not sent"
            probe.available -> "accepted"
            else -> "unknown"
        }
        val address = normalizeServerBaseUrl(probe.baseUrl) ?: "invalid address"
        event(
            "MatriX ($address): $outcome, response: $elapsedMs ms, " +
                "version: ${number(probe.version)}, auth: $auth",
        )
    }

    private fun number(version: String?) = version?.takeIf { VERSION.matches(it) } ?: "unknown"

    fun failure(stage: String, error: IOException) = event("$stage: ${reason(error)}")

    private fun reason(error: IOException): String = when (error) {
        is TorrentHttpException -> "HTTP ${error.status}"
        is SocketTimeoutException -> "timeout"
        is ConnectException -> "connection failed"
        is NoRouteToHostException -> "no route to host"
        is UnknownHostException -> "unknown or blocked host"
        is SSLException -> "TLS failure"
        else -> "I/O failure"
    }

    companion object Key : CoroutineContext.Key<TorrServeTrace> {
        private const val MAX_LINES = 256
        private const val KEEP_FIRST = 16
        private val VERSION = Regex("""v?\d{1,6}(\.\d{1,6}){0,3}""")

        @Volatile
        private var playback: TorrServeTrace? = null

        @Volatile
        private var check: TorrServeTrace? = null

        fun startPlayback() = TorrServeTrace().also { playback = it }

        fun startCheck() = TorrServeTrace().also { check = it }

        fun report(): List<String> = buildList {
            add("--- TorrServe: last playback attempt ---")
            addAll(playback?.snapshot() ?: listOf("No attempt in this process"))
            add("--- TorrServe: last settings check ---")
            addAll(check?.snapshot() ?: listOf("Not checked in this process"))
        }
    }
}

internal fun TorrServeTrace.bufferStats(stats: StreamProgress.Stats) {
    event(
        "Buffer: peers=${stats.peers}, seeds=${stats.seeds}, " +
            "bytesPerSecond=${stats.bytesPerSecond}, cachedBytes=${stats.cachedBytes}",
    )
}

internal class BufferMilestones(private val trace: TorrServeTrace?) {
    private var connected = false
    private var downloaded = false

    fun observe(stats: StreamProgress.Stats) {
        if (!connected && (stats.peers ?: 0) > 0) {
            connected = true
            trace?.event("Buffer: first active peer")
        }
        if (!downloaded && (stats.cachedBytes ?: 0) > 0) {
            downloaded = true
            trace?.event("Buffer: first cached bytes")
        }
    }
}
