package com.kraat.lostfilmnewtv

import com.kraat.lostfilmnewtv.platform.torrserve.ServerEndpoint
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClient
import com.kraat.lostfilmnewtv.platform.torrserve.TorrentServerClient
import com.kraat.lostfilmnewtv.platform.torrserve.preloadedStream
import com.kraat.lostfilmnewtv.playback.PlaylistServer
import com.kraat.lostfilmnewtv.playback.redirect
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MatrixPreloadTest {
    private val hash = "a".repeat(40)

    @Test
    fun slowPreloadSurvivesUntilPlaylistGet() = runBlocking(Dispatchers.IO) {
        ServerSocket(0, 2, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 15000
            val base = "http://127.0.0.1:${server.localPort}"
            val endpoint = ServerEndpoint(base, TorrServeClient.MATRIX)
            val matrix = TorrentServerClient(OkHttpClient()) { false }
            val replies = async {
                server.reply("POST /torrents", """{"hash":"$hash"}""", "add")
                server.reply("GET /stream?link=$hash&index=1&preload", "")
                val status = """{"hash":"$hash","stat_string":"Torrent working",
                    "preload_size":32,"preloaded_bytes":34}"""
                server.reply("POST /torrents", status, "get")
            }
            val id = matrix.preloadNext(endpoint, "magnet:test", "test", "")?.hash
            assertEquals(hash, id)
            PlaylistServer(2, redirect("http://127.0.0.1/first")) {
                matrix.preloadedStream(endpoint, requireNotNull(id))?.let(::redirect)
            }.use { playlist ->
                playlist.start()
                val uri = URI(playlist.urls.last())
                Socket(uri.host, uri.port).use { socket ->
                    socket.soTimeout = 5000
                    val get = "GET ${uri.path} HTTP/1.1\r\nRange: bytes=0-\r\n\r\n"
                    socket.getOutputStream().write(get.encodeToByteArray())
                    val reply = socket.getInputStream().bufferedReader().readText()
                    assertTrue(reply.startsWith("HTTP/1.1 302"))
                    assertTrue(reply.contains("Location: $base/stream?link=$hash&index=1&play"))
                }
            }
            replies.await()
        }
    }

    private suspend fun ServerSocket.reply(path: String, body: String, action: String? = null) {
        accept().use { socket ->
            socket.soTimeout = 5000
            val reader = socket.getInputStream().bufferedReader()
            assertEquals(path, reader.readLine().substringBefore(" HTTP/"))
            val headers = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }
            val length = headers.mapNotNull {
                it.takeIf { line -> line.startsWith("Content-Length:", true) }
                    ?.substringAfter(':')?.trim()?.toInt()
            }.lastOrNull() ?: 0
            if (action != null) {
                val payload = buildString { repeat(length) { append(reader.read().toChar()) } }
                assertTrue(payload.contains("\"action\":\"$action\""))
            } else {
                delay(9000)
            }
            val response = "HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n$body"
            socket.getOutputStream().write(response.encodeToByteArray())
        }
    }
}
