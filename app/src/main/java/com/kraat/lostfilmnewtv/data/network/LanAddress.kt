package com.kraat.lostfilmnewtv.data.network

import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.SocketException

internal fun findLanIpv4(): String? = try {
    NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback }
        .flatMap { it.inetAddresses.toList() }
        .filterIsInstance<Inet4Address>()
        .firstOrNull { it.isSiteLocalAddress }
        ?.hostAddress
} catch (_: SocketException) {
    null
}
