package com.kraat.lostfilmnewtv.platform.torrserve

import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.kraat.lostfilmnewtv.data.network.LanAddressPolicy
import java.net.Inet6Address
import kotlin.coroutines.resume
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.toSet
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl

private const val TORRSERVE_SERVICE = "_torrserver._tcp"
private const val DISCOVERY_MS = 4_000L
private const val RESOLVE_MS = 2_000L
private const val PROBE_MS = 3_000L
private const val SEARCH_MS = 10_000L
private const val MAX_PORT = 65535

internal data class DiscoveredServer(val addresses: List<String>)

internal fun discoverTorrServe(manager: NsdManager): Flow<DiscoveredServer> =
    manager.services().mapNotNull { service ->
        // Older Android versions allow just one outstanding resolve request.
        val resolved = withTimeoutOrNull(RESOLVE_MS) { manager.resolve(service) }
        resolved?.serverUrls()?.takeIf { it.isNotEmpty() }?.let(::DiscoveredServer)
    }

private fun NsdManager.services() = callbackFlow {
    val listener = object : NsdManager.DiscoveryListener {
        override fun onServiceFound(service: NsdServiceInfo) {
            trySend(service)
        }

        override fun onStartDiscoveryFailed(type: String, code: Int) {
            close()
        }

        override fun onDiscoveryStopped(type: String) {
            close()
        }

        override fun onDiscoveryStarted(type: String) = Unit
        override fun onStopDiscoveryFailed(type: String, code: Int) = Unit
        override fun onServiceLost(service: NsdServiceInfo) = Unit
    }
    runCatching { discoverServices(TORRSERVE_SERVICE, NsdManager.PROTOCOL_DNS_SD, listener) }
        .onFailure {
            close()
            return@callbackFlow
        }
    val timer = launch {
        delay(DISCOVERY_MS)
        close()
    }
    awaitClose {
        timer.cancel()
        runCatching { stopServiceDiscovery(listener) }
    }
}

@Suppress("DEPRECATION")
private suspend fun NsdManager.resolve(service: NsdServiceInfo): NsdServiceInfo? =
    suspendCancellableCoroutine { continuation ->
        val listener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo, code: Int) {
                continuation.resume(null)
            }

            override fun onServiceResolved(info: NsdServiceInfo) {
                continuation.resume(info)
            }
        }
        runCatching { resolveService(service, listener) }
            .onFailure { continuation.resume(null) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            continuation.invokeOnCancellation { runCatching { stopServiceResolution(listener) } }
        }
    }

@Suppress("DEPRECATION")
private fun NsdServiceInfo.serverUrls(): List<String> {
    if (port !in 1..MAX_PORT) return emptyList()
    val addresses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        hostAddresses
    } else {
        listOfNotNull(host)
    }
    // Use the resolved LAN endpoint only. TXT records can contain arbitrary URLs or credentials.
    val https = attributes["https"]?.decodeToString()?.toIntOrNull() == port
    return addresses.mapNotNull { address ->
        val linkLocalV6 = address is Inet6Address && address.isLinkLocalAddress
        if (address.isLoopbackAddress || linkLocalV6 || !LanAddressPolicy.acceptsServer(address)) {
            return@mapNotNull null
        }
        val ip = address.hostAddress ?: return@mapNotNull null
        HttpUrl.Builder().scheme(if (https) "https" else "http")
            .host(ip.substringBefore('%')).port(port).build().toString().trimEnd('/')
    }
}

internal suspend fun Flow<DiscoveredServer>.workingServers(
    client: TorrentServerClient,
): List<String> = withTimeoutOrNull(SEARCH_MS) {
    // IPv4 and IPv6 addresses of one announcement belong to the same server.
    val services = toSet()
    val probes = services.flatMap { it.addresses }.distinct().associateWith { base ->
        async {
            withTimeoutOrNull(PROBE_MS) { client.detect(base)?.baseUrl }
        }
    }
    services.mapNotNull { service ->
        service.addresses.firstNotNullOfOrNull { probes.getValue(it).await() }
    }.distinct().sorted()
}.orEmpty()
