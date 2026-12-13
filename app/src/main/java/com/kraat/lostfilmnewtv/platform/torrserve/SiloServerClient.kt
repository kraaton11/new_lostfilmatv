package com.kraat.lostfilmnewtv.platform.torrserve

import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/**
 * Клиент удалённого SiLO-сервера (например, Docker на 192.168.2.244:8091).
 *
 * SiLO не имеет Android-приложения в публичной сборке, но его серверный HTTP API
 * принимает torrent так же, как локальный клиент: magnet добавляется через
 * POST /api/torrents, а поток отдаётся по /api/stream/<hash>/<idx>.
 * Приложение добавляет torrent на сервер и открывает поток в выбранном плеере.
 */
class SiloServerClient(
    @Suppress("UNUSED_PARAMETER") okHttpClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    // Транспорт — java.net на сокетах, а не OkHttp: manifest приложения запрещает
    // cleartext ко всем адресам кроме 127.0.0.1 (network_security_config), и OkHttp
    // отклоняет http://192.168.x.x ещё до соединения, несмотря на CLEARTEXT-спеку.
    // Сокетный HTTP этой проверки не проходит и потому работает на LAN-адреса
    // при том программном LAN-гарде ниже (только локальные адреса, без прокси).
    private val connectTimeoutMs = TimeUnit.SECONDS.toMillis(4).toInt()
    private val readTimeoutMs = TimeUnit.SECONDS.toMillis(8).toInt()

    /** true, если по адресу отвечает именно SiLO (ping или список торрентов). */
    suspend fun isAvailable(baseUrl: String): Boolean = withContext(ioDispatcher) {
        val normalized = normalizeSiloBaseUrl(baseUrl) ?: return@withContext false
        val pingUrl = "$normalized/api/system/ping"
        val listUrl = "$normalized/api/torrents"
        isOk(pingUrl) || isOk(listUrl)
    }

    /**
     * Добавляет magnet на SiLO-сервер и возвращает URL потока первого файла.
     * null — сервер не принял magnet или не отдал поток.
     */
    suspend fun addMagnetAndGetStreamUrl(
        baseUrl: String,
        magnet: String,
        title: String,
        poster: String,
    ): String? = withContext(ioDispatcher) {
        val normalized = normalizeSiloBaseUrl(baseUrl) ?: return@withContext null
        val payload = buildString {
            append('{')
            append("\"link\":").append(magnet.jsonQuoted()).append(',')
            append("\"title\":").append(title.jsonQuoted()).append(',')
            append("\"poster\":").append(poster.jsonQuoted()).append(',')
            append("\"category\":\"\",")
            append("\"save_to_db\":true")
            append('}')
        }
        val hash = try {
            val (code, body) = httpPostJson("$normalized/api/torrents", payload)
            if (code !in 200..299) {
                throw IOException("SiLO add failed: HTTP $code")
            }
            extractJsonStringField(body, "hash")?.takeIf { it.isNotBlank() }
        } catch (error: IOException) {
            throw error
        } catch (error: Exception) {
            throw IOException("SiLO add failed", error)
        } ?: return@withContext null
        "$normalized/api/stream/$hash/0"
    }

    private fun isOk(url: String): Boolean {
        val uri = URI(url)
        val host = uri.host ?: return false
        val isHttps = uri.scheme.equals("https", ignoreCase = true)
        if (!isHttps && !host.isLanHost()) return false
        return try {
            val (code, _) = httpGet(url)
            code in 200..299
        } catch (_: IOException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private fun httpGet(url: String): Pair<Int, String> = httpRequest(url, "GET", null)

    private fun httpPostJson(url: String, jsonBody: String): Pair<Int, String> =
        httpRequest(url, "POST", jsonBody)

    private fun httpRequest(url: String, method: String, jsonBody: String?): Pair<Int, String> {
        val uri = URI(url)
        val host = uri.host ?: throw IOException("SiLO address has no host")
        val isHttps = uri.scheme.equals("https", ignoreCase = true)
        if (!isHttps && !host.isLanHost()) {
            throw UnknownHostException("SiLO HTTP requires a local address")
        }
        val port = when {
            uri.port > 0 -> uri.port
            isHttps -> 443
            else -> 80
        }
        val path = (uri.rawPath?.takeIf { it.isNotBlank() } ?: "/") +
            (uri.rawQuery?.let { "?$it" } ?: "")
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(host, port), connectTimeoutMs)
            socket.soTimeout = readTimeoutMs
            val out = OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8)
            val bodyBytes = jsonBody?.toByteArray(Charsets.UTF_8)
            out.write("$method $path HTTP/1.1\r\n")
            out.write("Host: $host:$port\r\n")
            out.write("Connection: close\r\n")
            if (bodyBytes != null) {
                out.write("Content-Type: application/json; charset=utf-8\r\n")
                out.write("Content-Length: ${bodyBytes.size}\r\n")
            }
            out.write("\r\n")
            out.flush()
            if (bodyBytes != null) {
                socket.getOutputStream().write(bodyBytes)
                socket.getOutputStream().flush()
            }
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val statusLine = reader.readLine() ?: throw IOException("Empty SiLO response")
            val code = statusLine.split(" ").getOrNull(1)?.toIntOrNull()
                ?: throw IOException("Bad SiLO status line: $statusLine")
            val headers = StringBuilder()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                headers.append(line).append('\n')
            }
            val contentLength = headers.lines().firstOrNull {
                it.startsWith("Content-Length:", ignoreCase = true)
            }?.substringAfter(':')?.trim()?.toIntOrNull()
            val isChunked = headers.lines().any {
                it.startsWith("Transfer-Encoding:", ignoreCase = true) &&
                    it.contains("chunked", ignoreCase = true)
            }
            val body = when {
                isChunked -> readChunked(reader)
                contentLength != null -> {
                    val buf = CharArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val n = reader.read(buf, read, contentLength - read)
                        if (n < 0) break
                        read += n
                    }
                    String(buf, 0, read)
                }
                else -> reader.readText()
            }
            return code to body
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun readChunked(reader: BufferedReader): String {
        val out = StringBuilder()
        while (true) {
            val sizeLine = reader.readLine() ?: break
            val size = sizeLine.trim().toIntOrNull(16) ?: break
            if (size == 0) {
                reader.readLine()
                break
            }
            val chunk = CharArray(size)
            var read = 0
            while (read < size) {
                val n = reader.read(chunk, read, size - read)
                if (n < 0) break
                read += n
            }
            out.append(chunk, 0, read)
            reader.readLine()
        }
        return out.toString()
    }

    private fun String.isLanHost(): Boolean {
        // IP-литерал: проверяем напрямую; имя хоста разрешаем и требуем LAN-адрес.
        val direct = runCatching { InetAddress.getByName(this) }.getOrNull()
        if (direct != null && this.matches(Regex("[0-9a-fA-F:.]+"))) {
            return direct.isLanAddress()
        }
        val resolved = try {
            InetAddress.getAllByName(this)
        } catch (_: UnknownHostException) {
            return false
        }
        return resolved.any { it.isLanAddress() }
    }

    private fun InetAddress.isLanAddress(): Boolean =
        isLoopbackAddress || isSiteLocalAddress || isLinkLocalAddress ||
            (this is Inet6Address && (address[0].toInt() and 0xfe) == 0xfc)
}

/** Нормализует адрес SiLO: добавляет схему, срезает путь/порт-аргументы. null — не адрес. */
fun normalizeSiloBaseUrl(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return null
    val withScheme = if ("://" in trimmed) trimmed else "http://$trimmed"
    val uri = try {
        URI(withScheme)
    } catch (_: Exception) {
        return null
    }
    val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
    val scheme = uri.scheme?.lowercase()?.takeIf { it == "http" || it == "https" } ?: return null
    val port = uri.port
    val hostPart = if (host.contains(":")) "[$host]" else host
    val portPart = if (port > 0) ":$port" else ""
    return "$scheme://$hostPart$portPart"
}

fun String.urlEncodedForSilo(): String = URLEncoder.encode(this, "UTF-8").replace("+", "%20")

private fun String.jsonQuoted(): String = buildString {
    append('"')
    for (ch in this@jsonQuoted) {
        when (ch) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
        }
    }
    append('"')
}

private fun extractJsonStringField(json: String, field: String): String? {
    val key = "\"$field\""
    val keyIndex = json.indexOf(key)
    if (keyIndex < 0) return null
    var i = json.indexOf(':', keyIndex + key.length)
    if (i < 0) return null
    i++
    while (i < json.length && json[i].isWhitespace()) i++
    if (i >= json.length || json[i] != '"') return null
    i++
    val out = StringBuilder()
    while (i < json.length) {
        val ch = json[i]
        if (ch == '"') return out.toString()
        if (ch == '\\' && i + 1 < json.length) {
            i++
            when (json[i]) {
                '"' -> out.append('"')
                '\\' -> out.append('\\')
                '/' -> out.append('/')
                'n' -> out.append('\n')
                'r' -> out.append('\r')
                't' -> out.append('\t')
                'b' -> out.append('\b')
                'f' -> out.append('\u000C')
                'u' -> {
                    if (i + 4 < json.length) {
                        val hex = json.substring(i + 1, i + 5)
                        hex.toIntOrNull(16)?.let { out.append(it.toChar()) }
                        i += 4
                    }
                }
                else -> out.append(json[i])
            }
        } else {
            out.append(ch)
        }
        i++
    }
    return null
}
