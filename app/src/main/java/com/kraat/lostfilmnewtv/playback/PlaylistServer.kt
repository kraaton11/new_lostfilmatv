package com.kraat.lostfilmnewtv.playback

import java.io.Closeable
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okio.buffer
import okio.source

internal typealias StreamResponse = suspend (OutputStream, String?, Boolean) -> Unit

internal fun redirect(url: String): StreamResponse = { output, _, _ ->
    require('\r' !in url && '\n' !in url)
    output.write(
        ("HTTP/1.1 302 Found\r\nLocation: $url\r\nCache-Control: no-store\r\n" +
            "Content-Length: 0\r\nConnection: close\r\n\r\n").toByteArray(),
    )
}

internal class PlaylistServer(
    size: Int,
    first: StreamResponse? = null,
    private val resolve: suspend (Int) -> StreamResponse?,
) : Closeable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    private val clients = ConcurrentHashMap.newKeySet<Socket>()
    private val pending = mutableMapOf<Int, Deferred<StreamResponse?>>().apply {
        if (first != null) put(0, CompletableDeferred(first))
    }
    private val paths = List(size) { "/${UUID.randomUUID()}.mp4" }
    val urls = ArrayList(paths.map { "http://127.0.0.1:${server.localPort}$it" })

    fun start() {
        scope.launch {
            while (isActive) {
                val socket = try {
                    server.accept()
                } catch (_: IOException) {
                    break
                }
                if (clients.size >= 12 || !isActive) {
                    socket.close()
                    continue
                }
                clients.add(socket)
                launch { serve(socket) }.invokeOnCompletion {
                    clients.remove(socket)
                    runCatching { socket.close() }
                }
            }
        }
    }

    private suspend fun serve(socket: Socket) {
        try {
            socket.soTimeout = 5000
            val input = socket.source().buffer()
            val output = socket.getOutputStream()
            val request = input.readUtf8LineStrict(2048).split(' ')
            val index = paths.indexOf(request.getOrNull(1))
            val head = request.first() == "HEAD"
            if (index < 0 || (!head && request.first() != "GET")) return output.error(404)
            var range: String? = null
            var remaining = 64
            while (true) {
                if (--remaining == 0) return output.error(400)
                val line = input.readUtf8LineStrict(8192)
                if (line.isEmpty()) break
                if (line.startsWith("Range:", true)) {
                    range = line.substringAfter(':').trim()
                    if (!range.matches(Regex("bytes=[0-9]*-[0-9]*"))) return output.error(416)
                }
            }
            val task = synchronized(pending) {
                if (head && index !in pending) return output.error(405)
                pending.getOrPut(index) {
                    scope.async {
                        try {
                            resolve(index)
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: Exception) {
                            null
                        }
                    }
                }
            }
            val stream = task.await()
            if (stream == null) {
                synchronized(pending) { pending.remove(index, task) }
                return output.error(503)
            }
            stream(output, range, head)
        } catch (_: IOException) {
            // ViMu closes old requests on seek and when changing episodes.
        }
    }

    private fun OutputStream.error(status: Int) {
        write("HTTP/1.1 $status Error\r\nConnection: close\r\nContent-Length: 0\r\n\r\n".toByteArray())
    }

    override fun close() {
        scope.cancel()
        server.close()
        clients.forEach { runCatching { it.close() } }
    }
}
