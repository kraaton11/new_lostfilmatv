package com.kraat.lostfilmnewtv.data.network

import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.MultipartBody
import okio.BufferedSource
import okio.buffer
import okio.sink
import okio.source

internal object LanAddressPolicy {
    private const val ULA_MASK = 0xfe
    private const val ULA_PREFIX = 0xfc

    fun selectServer(
        addresses: List<InetAddress>,
        path: String,
        authorization: String?,
        body: String?,
    ): InetAddress? {
        val local = addresses.firstOrNull(::acceptsServer)
        val publicMatrixRequest = authorization == null &&
            when (path) {
                "/echo", "/stream" -> body == null
                "/torrents" -> body != null
                else -> false
            }
        if (local != null || !publicMatrixRequest) return local
        return addresses.firstOrNull { !it.isAnyLocalAddress && !it.isMulticastAddress }
    }

    fun acceptsPeer(ip: InetAddress) =
        ip.isSiteLocalAddress || ip.isLoopbackAddress || ip.isLinkLocalAddress

    fun acceptsServer(ip: InetAddress) = acceptsPeer(ip) ||
        (ip is Inet6Address && (ip.address[0].toInt() and ULA_MASK) == ULA_PREFIX)
}

private const val STATUS_LINE_LIMIT = 1024L

internal class LanHttpClient(
    private val connectMs: Int,
    private val readMs: Int,
    private val dns: Dns = Dns.SYSTEM,
    private val rangeHeader: String? = null,
) {
    // Pin the checked address and bypass proxies. Never follow a redirect carrying credentials.
    suspend fun <T> request(
        url: HttpUrl,
        body: String? = null,
        authorization: String? = null,
        upload: MultipartBody? = null,
        read: (Int, BufferedSource) -> T,
    ): T {
        require(!url.isHttps)
        require(upload == null || (body == null && url.encodedPath == "/torrent/upload"))
        // Public HTTP is limited to the configured MatriX API without Basic credentials.
        val address = LanAddressPolicy.selectServer(
            dns.lookup(url.host),
            url.encodedPath,
            authorization,
            body,
        ) ?: throw UnknownHostException("HTTP request rejected by address policy")
        return Socket(Proxy.NO_PROXY).useCancellable { socket ->
            socket.connect(InetSocketAddress(address, url.port), connectMs)
            socket.soTimeout = readMs
            val output = socket.getOutputStream()
            output.write(requestHeader(url, body, authorization, upload).toByteArray())
            if (body != null) output.write(body.toByteArray())
            if (upload != null) {
                val sink = output.sink().buffer()
                upload.writeTo(sink)
                sink.flush()
            }
            output.flush()
            val input = socket.source().buffer()
            input.timeout().deadline(readMs.toLong(), TimeUnit.MILLISECONDS)
            val line = input.readUtf8LineStrict(STATUS_LINE_LIMIT)
            val status = line.takeIf { it.startsWith("HTTP/1.") }
                ?.split(' ')?.getOrNull(1)?.toIntOrNull()
                ?: throw IOException("Invalid HTTP status")
            read(status, input)
        }
    }

    private fun requestHeader(
        url: HttpUrl,
        body: String?,
        authorization: String?,
        upload: MultipartBody?,
    ) = buildString {
        val method = if (body == null && upload == null) "GET" else "POST"
        val host = if (':' in url.host) "[${url.host}]" else url.host
        val query = url.encodedQuery?.let { "?$it" }.orEmpty()
        append("$method ${url.encodedPath}$query HTTP/1.0\r\n")
        if (rangeHeader != null) {
            require('\r' !in rangeHeader && '\n' !in rangeHeader)
            append("Range: $rangeHeader\r\n")
        }
        append("Host: $host:${url.port}\r\nConnection: close\r\n")
        if (authorization != null) {
            require('\r' !in authorization && '\n' !in authorization)
            append("Authorization: $authorization\r\n")
        }
        if (upload != null) {
            append("Content-Type: ${upload.contentType()}\r\n")
            append("Content-Length: ${upload.contentLength()}\r\n")
        }
        if (body != null) {
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ${body.toByteArray().size}\r\n")
        }
        append("\r\n")
    }
}
