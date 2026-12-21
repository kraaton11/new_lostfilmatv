package com.kraat.lostfilmnewtv.platform.torrserve

import com.kraat.lostfilmnewtv.data.network.LanAddressPolicy
import java.net.InetAddress
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val IPV4_OCTETS = 4
private const val OCTET_MAX = 255

internal data class ServerAddress(val baseUrl: String, val externalHttp: Boolean)

internal fun parseServerAddress(raw: String): ServerAddress? {
    val value = raw.trim()
    val explicit = "://" in value
    val parsed = (if (explicit) value else "https://$value").toHttpUrlOrNull() ?: return null
    val local = isLocalHost(parsed.host)
    // Parse again with the chosen scheme so an explicit port (including 443) is preserved.
    val url = if (explicit || !local) parsed else "http://$value".toHttpUrlOrNull()
    val base = url?.newBuilder()?.username("")?.password("")
        ?.encodedPath("/")?.query(null)?.fragment(null)?.build()
    return base?.let { ServerAddress(it.toString().trimEnd('/'), !local && !it.isHttps) }
}
fun normalizeServerBaseUrl(raw: String): String? = parseServerAddress(raw)?.baseUrl

private fun isLocalHost(host: String): Boolean {
    val name = host.trimEnd('.')
    // OkHttp has already validated colon-containing hosts as IPv6 literals.
    // Never resolve a hostname while the user is typing.
    return when {
        ':' in name -> LanAddressPolicy.acceptsServer(InetAddress.getByName(name))
        name == "localhost" || name.endsWith(".local") || name.endsWith(".home.arpa") -> true
        else -> isLocalIpv4(name)
    }
}

private fun isLocalIpv4(name: String): Boolean {
    val parts = name.split('.')
    val octets = parts.mapNotNull { part ->
        part.toIntOrNull()?.takeIf { it in 0..OCTET_MAX && it.toString() == part }?.toByte()
    }
    return parts.size == IPV4_OCTETS &&
        octets.size == IPV4_OCTETS &&
        LanAddressPolicy.acceptsServer(InetAddress.getByAddress(octets.toByteArray()))
}
