package com.kraat.lostfilmnewtv.platform.torrserve

import com.kraat.lostfilmnewtv.data.network.LanAddressPolicy
import java.net.InetAddress
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal data class ServerAddress(val baseUrl: String, val externalHttp: Boolean)

internal fun parseServerAddress(raw: String): ServerAddress? {
    val value = raw.trim()
    val explicit = "://" in value
    val parsed = (if (explicit) value else "https://$value").toHttpUrlOrNull() ?: return null
    val local = isLocalHost(parsed.host)
    // Parse again with the chosen scheme so an explicit port (including 443) is preserved.
    val url = if (explicit || !local) parsed else "http://$value".toHttpUrlOrNull() ?: return null
    val base = url.newBuilder().username("").password("")
        .encodedPath("/").query(null).fragment(null).build().toString().trimEnd('/')
    return ServerAddress(base, !local && !url.isHttps)
}

fun normalizeServerBaseUrl(raw: String): String? = parseServerAddress(raw)?.baseUrl

private fun isLocalHost(host: String): Boolean {
    val name = host.trimEnd('.')
    // OkHttp has already validated colon-containing hosts as IPv6 literals.
    // Never resolve a hostname while the user is typing.
    if (':' in name) return LanAddressPolicy.acceptsServer(InetAddress.getByName(name))
    if (name == "localhost" || name.endsWith(".local") || name.endsWith(".home.arpa")) return true
    val parts = name.split('.')
    if (parts.size != 4) return false
    val bytes = parts.map { part ->
        val octet = part.toIntOrNull()?.takeIf { it in 0..255 && it.toString() == part } ?: return false
        octet.toByte()
    }
    return LanAddressPolicy.acceptsServer(InetAddress.getByAddress(bytes.toByteArray()))
}
