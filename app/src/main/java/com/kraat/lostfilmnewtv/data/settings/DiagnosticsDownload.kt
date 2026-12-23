package com.kraat.lostfilmnewtv.data.settings

import com.kraat.lostfilmnewtv.data.network.LanHttpServer
import com.kraat.lostfilmnewtv.data.network.findLanIpv4
import com.kraat.lostfilmnewtv.data.network.newLanSessionToken
import java.io.IOException
import kotlinx.coroutines.awaitCancellation

internal suspend fun serveDiagnostics(
    report: String,
    ip: String? = findLanIpv4(),
    onReady: (String) -> Unit,
) {
    if (ip == null) throw IOException("No LAN address")
    val path = "/${newLanSessionToken()}"
    val server = object : LanHttpServer(ip, 0) {
        override suspend fun serve(request: Request): Response {
            if (request.method != Method.GET || request.path != path || request.hasQuery) {
                return response(Status.NOT_FOUND, "text/plain", "Not found")
            }
            return response(Status.OK, "text/plain; charset=utf-8", report).apply {
                headers["Content-Disposition"] = "attachment; filename=lostfilm-diagnostics.txt"
                headers["X-Content-Type-Options"] = "nosniff"
            }
        }
    }
    try {
        server.start()
        onReady("http://$ip:${server.listeningPort}$path")
        awaitCancellation()
    } finally {
        server.stop()
    }
}
