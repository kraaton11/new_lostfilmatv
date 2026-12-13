package com.kraat.lostfilmnewtv.data.network

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking

private const val SESSION_TOKEN_BYTES = 16

internal fun newLanSessionToken(): String =
    ByteArray(SESSION_TOKEN_BYTES).also(SecureRandom()::nextBytes).joinToString("") {
        "%02x".format(it)
    }

/** One request per connection, with bounded in-memory headers and form data. */
internal abstract class LanHttpServer(private val ip: String, private val port: Int) {
    private val listener = ServerSocket()
    private val sockets = mutableSetOf<Socket>()
    private val serverJob = SupervisorJob()
    private val workers = ThreadPoolExecutor(
        0,
        MAX_WORKER_THREADS,
        WORKER_KEEP_ALIVE_SECONDS,
        TimeUnit.SECONDS,
        SynchronousQueue(),
    ) { task -> Thread(task, "lan-http-request").apply { isDaemon = true } }

    val listeningPort: Int get() = listener.localPort

    fun start() {
        listener.reuseAddress = true
        listener.bind(InetSocketAddress(ip, port))
        thread(name = "lan-http-listener", isDaemon = true) {
            while (!listener.isClosed) {
                val client = try {
                    listener.accept()
                } catch (_: IOException) {
                    break
                }
                synchronized(sockets) {
                    try {
                        sockets.add(client)
                        workers.execute {
                            try {
                                runBlocking(serverJob) { client.use { handle(it) } }
                            } catch (_: CancellationException) {
                                // Server stopped.
                            } catch (_: IOException) {
                                // The peer disconnected or timed out.
                            } finally {
                                synchronized(sockets) { sockets.remove(client) }
                            }
                        }
                    } catch (_: RejectedExecutionException) {
                        sockets.remove(client)
                        runCatching { client.close() }
                    }
                }
            }
        }
    }

    fun stop() {
        runCatching { listener.close() }
        synchronized(sockets) {
            workers.shutdown()
            sockets.forEach { runCatching { it.close() } }
        }
        serverJob.cancel()
    }

    protected abstract suspend fun serve(request: Request): Response

    protected enum class Method { GET, POST, OTHER }

    protected enum class Status(val line: String) {
        OK("200 OK"),
        BAD_REQUEST("400 Bad Request"),
        UNAUTHORIZED("401 Unauthorized"),
        FORBIDDEN("403 Forbidden"),
        NOT_FOUND("404 Not Found"),
        GONE("410 Gone"),
        INTERNAL_ERROR("500 Internal Server Error"),
    }

    protected class Response(
        val status: Status,
        val contentType: String,
        val body: ByteArray,
        val afterSend: () -> Unit = {},
    ) {
        val headers = linkedMapOf("Cache-Control" to "no-store", "Referrer-Policy" to "no-referrer")
    }

    protected fun response(status: Status, contentType: String, body: String) =
        Response(status, contentType, body.encodeToByteArray())

    protected class Request(
        val method: Method,
        val path: String,
        val hasQuery: Boolean,
        private val headers: Map<String, String>,
        private val readByte: () -> Int,
    ) {
        fun readForm(): Map<String, List<String>>? {
            val length = headers["content-length"]?.toIntOrNull() ?: return null
            val type = headers["content-type"]?.substringBefore(';')?.trim()
            if (length !in 1..MAX_BODY_BYTES ||
                type != "application/x-www-form-urlencoded"
            ) {
                return null
            }
            return try {
                val bytes = ByteArray(length) {
                    val byte = readByte()
                    if (byte < 0) throw IOException("Truncated form")
                    byte.toByte()
                }
                bytes.decodeToString().split('&').map { field ->
                    decode(field.substringBefore('=')) to decode(field.substringAfter('=', ""))
                }.groupBy({ it.first }, { it.second })
            } catch (_: IOException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        private fun decode(value: String): String = URLDecoder.decode(value, "UTF-8")
    }

    private suspend fun handle(socket: Socket) {
        val address: InetAddress = socket.inetAddress
        val isLocal = address.isSiteLocalAddress ||
            address.isLoopbackAddress ||
            address.isLinkLocalAddress
        if (!isLocal) {
            send(socket, response(Status.FORBIDDEN, TEXT, "Forbidden"))
            return
        }
        val input = BufferedInputStream(socket.getInputStream())
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(READ_TIMEOUT_SECONDS)
        val readByte = {
            val remaining = deadline - System.nanoTime()
            if (remaining <= 0) throw IOException("Request timed out")
            socket.soTimeout = TimeUnit.NANOSECONDS.toMillis(remaining).toInt().coerceAtLeast(1)
            input.read()
        }
        val request = try {
            parseRequest(readByte)
        } catch (_: IOException) {
            send(socket, response(Status.BAD_REQUEST, TEXT, "Bad request"))
            return
        }
        val response = try {
            serve(request)
        } catch (error: CancellationException) {
            throw error
        } catch (_: IOException) {
            response(Status.INTERNAL_ERROR, TEXT, "Request failed")
        } catch (_: IllegalArgumentException) {
            response(Status.INTERNAL_ERROR, TEXT, "Request failed")
        } catch (_: RuntimeException) {
            response(Status.INTERNAL_ERROR, TEXT, "Request failed")
        }
        send(socket, response)
    }

    private fun parseRequest(readByte: () -> Int): Request {
        var remaining = MAX_HEADER_BYTES
        fun readLine(): String {
            val bytes = ByteArrayOutputStream()
            while (remaining-- > 0) {
                when (val byte = readByte()) {
                    -1 -> break
                    CR -> {
                        if (remaining-- <= 0 || readByte() != LF) break
                        return bytes.toString("US-ASCII")
                    }
                    in PRINTABLE_ASCII_MIN..PRINTABLE_ASCII_MAX, TAB -> bytes.write(byte)
                    else -> break
                }
            }
            throw IOException("Malformed HTTP headers")
        }

        val start = readLine().split(' ')
        if (start.size != REQUEST_LINE_PARTS ||
            !start[1].startsWith('/') ||
            start[2] !in listOf("HTTP/1.0", "HTTP/1.1")
        ) {
            throw IOException("Malformed request line")
        }
        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = readLine()
            if (line.isEmpty()) break
            val name = line.substringBefore(':').lowercase(Locale.ROOT)
            if (!name.matches(HEADER_NAME) ||
                ':' !in line ||
                headers.put(name, line.substringAfter(':').trim()) != null
            ) {
                throw IOException("Malformed or duplicate request header")
            }
        }
        if ("transfer-encoding" in headers) throw IOException("Transfer-Encoding is unsupported")
        val method = when (start[0]) {
            "GET" -> Method.GET
            "POST" -> Method.POST
            else -> Method.OTHER
        }
        return Request(method, start[1].substringBefore('?'), '?' in start[1], headers, readByte)
    }

    private fun send(socket: Socket, response: Response) {
        try {
            val header = buildString {
                append("HTTP/1.1 ${response.status.line}\r\n")
                append("Content-Type: ${response.contentType}\r\n")
                append("Content-Length: ${response.body.size}\r\n")
                append("Connection: close\r\n")
                response.headers.forEach { (name, value) -> append("$name: $value\r\n") }
                append("\r\n")
            }
            socket.getOutputStream().apply {
                write(header.toByteArray(Charsets.US_ASCII))
                write(response.body)
                flush()
            }
        } finally {
            response.afterSend()
        }
    }

    private companion object {
        const val TEXT = "text/plain; charset=utf-8"
        const val MAX_HEADER_BYTES = 8192
        const val MAX_BODY_BYTES = 4096
        const val MAX_WORKER_THREADS = 4
        const val WORKER_KEEP_ALIVE_SECONDS = 30L
        const val READ_TIMEOUT_SECONDS = 5L
        const val REQUEST_LINE_PARTS = 3
        const val CR = 13
        const val LF = 10
        const val TAB = 9
        const val PRINTABLE_ASCII_MIN = 32
        const val PRINTABLE_ASCII_MAX = 126
        val HEADER_NAME = Regex("[a-z0-9!#$%&'*+.^_`|~-]+")
    }
}
