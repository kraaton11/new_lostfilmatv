package com.kraat.lostfilmnewtv.data.network

import java.net.Socket
import org.junit.Assert.assertEquals
import org.junit.Test

class LanHttpServerTest {
    @Test
    fun rejectsFifthConnectionWhileFourClientsAreSilent() {
        val server = object : LanHttpServer("127.0.0.1", 0) {
            override suspend fun serve(request: Request) = response(Status.OK, "text/plain", "ok")
        }
        server.start()
        val clients = mutableListOf<Socket>()
        try {
            repeat(4) { clients.add(Socket("127.0.0.1", server.listeningPort)) }
            Socket("127.0.0.1", server.listeningPort).use { overflow ->
                overflow.soTimeout = 2000
                assertEquals(-1, overflow.getInputStream().read())
            }
        } finally {
            clients.forEach { it.close() }
            server.stop()
        }
    }
}
