package com.kraat.lostfilmnewtv.playback

import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeTrace
import java.io.Closeable
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okio.buffer
import okio.source

internal const val MAX_STREAM_HEADERS = 64
internal const val STREAM_HEADER_BYTES = 8192L
private const val RANGE_NOT_SATISFIABLE = 416
private const val MAX_CLIENTS = 12
private const val SOCKET_TIMEOUT_MS = 5000
private const val REQUEST_BYTES = 2048L

internal typealias StreamResponse = suspend (OutputStream, String?, Boolean) -> Unit

internal fun redirect(url: String): StreamResponse = { output, _, _ ->
    require('\r' !in url && '\n' !in url)
    output.write(
        (
            "HTTP/1.1 302 Found\r\nLocation: $url\r\nCache-Control: no-store\r\n" +
                "Content-Length: 0\r\nConnection: close\r\n\r\n"
            ).toByteArray(),
    )
}

internal class PlaylistServer(
    size: Int,
    first: StreamResponse? = null,
    private val monitor: (suspend (Int) -> Unit)? = null,
    private val trace: TorrServeTrace? = null,
    private val diagnostics: (suspend (Int) -> Unit)? = null,
    private val resolve: suspend (Int) -> StreamResponse?,
) : Closeable {
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + (trace ?: EmptyCoroutineContext),
    )
    private val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    private val clients = ConcurrentHashMap.newKeySet<Socket>()
    private val pending = mutableMapOf<Int, Deferred<StreamResponse?>>().apply {
        if (first != null) put(0, CompletableDeferred(first))
    }
    private val paths = List(size) { "/${UUID.randomUUID()}.mp4" }
    val urls = ArrayList(paths.map { "http://127.0.0.1:${server.localPort}$it" })

    private var current = -1
    private var monitoring: Job? = null
    private var sampling: Job? = null

    @Synchronized
    private fun onRead(index: Int) {
        if (index <= current) return
        current = index
        trace?.event("Playlist item ${index + 1}: first GET")
        monitoring?.cancel()
        sampling?.cancel()
        sampling = diagnostics?.let { observe -> scope.launch { observe(index) } }
        if (index < paths.lastIndex && monitor != null) {
            monitoring = scope.launch { monitor.invoke(index) }
        }
    }

    fun start() {
        scope.launch {
            while (isActive) {
                val socket = try {
                    server.accept()
                } catch (error: IOException) {
                    if (isActive) trace?.failure("Playlist accept", error)
                    break
                }
                if (clients.size >= MAX_CLIENTS || !isActive) {
                    if (isActive) trace?.event("Playlist server: client limit reached")
                    socket.close()
                } else {
                    clients.add(socket)
                    launch { serve(socket) }.invokeOnCompletion {
                        clients.remove(socket)
                        runCatching { socket.close() }
                    }
                }
            }
        }
    }

    private class HttpError(val status: Int) : IOException()

    private fun readRange(input: okio.BufferedSource): String? {
        var range: String? = null
        repeat(MAX_STREAM_HEADERS - 1) {
            val line = input.readUtf8LineStrict(STREAM_HEADER_BYTES)
            if (line.isEmpty()) return range
            if (line.startsWith("Range:", true)) {
                val value = line.substringAfter(':').trim()
                if (!value.matches(Regex("bytes=[0-9]*-[0-9]*"))) {
                    throw HttpError(RANGE_NOT_SATISFIABLE)
                }
                range = value
            }
        }
        throw HttpError(HttpURLConnection.HTTP_BAD_REQUEST)
    }

    private suspend fun resolveStream(index: Int): StreamResponse? = try {
        resolve(index).also {
            val outcome = if (it == null) "preparation failed" else "ready"
            trace?.event("Playlist item ${index + 1}: $outcome")
        }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: IOException) {
        trace?.failure("Playlist item ${index + 1}: preparation failed", error)
        null
    } catch (_: Exception) {
        trace?.event("Playlist item ${index + 1}: preparation failed")
        null
    }

    private suspend fun stream(index: Int, head: Boolean): StreamResponse {
        val task = synchronized(pending) {
            if (head && index !in pending) throw HttpError(HttpURLConnection.HTTP_BAD_METHOD)
            pending.getOrPut(index) {
                scope.async { resolveStream(index) }
            }
        }
        val response = task.await()
        if (response == null) {
            synchronized(pending) { pending.remove(index, task) }
            throw HttpError(HttpURLConnection.HTTP_UNAVAILABLE)
        }
        return response
    }

    private suspend fun serve(socket: Socket) {
        try {
            socket.soTimeout = SOCKET_TIMEOUT_MS
            val input = socket.source().buffer()
            val output = socket.getOutputStream()
            val request = input.readUtf8LineStrict(REQUEST_BYTES).split(' ')
            val index = paths.indexOf(request.getOrNull(1))
            val head = request.first() == "HEAD"
            if (index < 0 || (!head && request.first() != "GET")) {
                return output.error(HttpURLConnection.HTTP_NOT_FOUND)
            }
            val range = readRange(input)
            val response = stream(index, head)
            if (!head) onRead(index)
            response(output, range, head)
        } catch (error: HttpError) {
            runCatching { socket.getOutputStream().error(error.status) }
        } catch (error: IOException) {
            // A seek can also interrupt a request, so do not label it a player crash.
            if (scope.isActive) trace?.failure("Playlist request interrupted", error)
        }
    }

    private fun OutputStream.error(status: Int) {
        trace?.event("Playlist server: HTTP $status")
        val response = "HTTP/1.1 $status Error\r\nConnection: close\r\nContent-Length: 0\r\n\r\n"
        write(response.toByteArray())
    }

    override fun close() {
        scope.cancel()
        server.close()
        clients.forEach { runCatching { it.close() } }
    }
}
