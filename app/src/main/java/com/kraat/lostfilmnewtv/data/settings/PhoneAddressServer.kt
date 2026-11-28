package com.kraat.lostfilmnewtv.data.settings

import com.kraat.lostfilmnewtv.data.network.findLanIpv4
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.Response
import fi.iki.elonen.NanoHTTPD.Response.Status
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred

class PhoneAddressServer internal constructor(private val lanAddress: () -> String?) {
    @Inject constructor() : this(::findLanIpv4)

    enum class Form(val title: String, val example: String) {
        TORRSERVE("Адрес TorrServe", "nas.local:8090"),
        MIRROR("Адрес зеркала LostFilm", "https://mirror.example.com"),
    }

    /** Listens until one response has been sent or the calling coroutine is cancelled. */
    suspend fun receive(
        normalize: (String) -> String?,
        form: Form = Form.TORRSERVE,
        onReady: suspend (String) -> Unit,
    ): String {
        val ip = lanAddress() ?: throw IOException("No LAN address")
        val token = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
        val server = Session(ip, token, form, normalize)
        try {
            server.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true)
            onReady("http://$ip:${server.listeningPort}/?t=$token")
            return server.address.await()
        } finally {
            server.stop()
        }
    }

    private class Session(
        ip: String,
        private val token: String,
        private val form: Form,
        private val normalize: (String) -> String?,
    ) : NanoHTTPD(ip, 0) {
        val address = CompletableDeferred<String>()
        private val accepted = AtomicBoolean()

        override fun serve(session: IHTTPSession): Response {
            val client = session.remoteIpAddress?.let {
                runCatching { InetAddress.getByName(it) }.getOrNull()
            }
            if (client == null || !(client.isSiteLocalAddress || client.isLoopbackAddress || client.isLinkLocalAddress)) {
                return text(Status.FORBIDDEN, "Forbidden")
            }

            return when {
                session.method == Method.GET && session.uri == "/" -> {
                    if (!matchesToken(session)) return text(Status.UNAUTHORIZED, "Unauthorized")
                    html(Status.OK, form())
                }
                session.method == Method.POST && session.uri == "/address" -> acceptAddress(session)
                else -> text(Status.NOT_FOUND, "Not found")
            }
        }

        private fun acceptAddress(session: IHTTPSession): Response {
            val length = session.headers["content-length"]?.toIntOrNull()
            val contentType = session.headers["content-type"]?.substringBefore(';')?.trim()
            if (length == null || length !in 1..4096 || contentType != "application/x-www-form-urlencoded") {
                return text(Status.BAD_REQUEST, "Bad request")
            }
            try {
                session.parseBody(HashMap())
            } catch (_: Exception) {
                return text(Status.BAD_REQUEST, "Bad request")
            }
            if (!matchesToken(session)) return text(Status.UNAUTHORIZED, "Unauthorized")
            val normalized = session.parameters["address"]?.singleOrNull()?.takeIf { it.length <= 512 }?.let(normalize)
                ?: return html(Status.BAD_REQUEST, form("Введите корректный адрес, например ${form.example}."))
            if (!accepted.compareAndSet(false, true)) return text(Status.GONE, "QR-код уже использован.")

            val body = page("<h1>Адрес отправлен</h1><p>Проверьте адрес и нажмите «Сохранить» на телевизоре.</p>").toByteArray()
            return object : Response(Status.OK, "text/html; charset=utf-8", body.inputStream(), body.size.toLong()) {
                override fun send(outputStream: OutputStream) {
                    try {
                        super.send(outputStream)
                    } finally {
                        address.complete(normalized)
                    }
                }
            }.withHeaders()
        }

        private fun matchesToken(session: IHTTPSession): Boolean {
            val supplied = session.parameters["t"]?.singleOrNull() ?: return false
            return MessageDigest.isEqual(token.toByteArray(), supplied.toByteArray())
        }

        private fun form(error: String = "") = page(
            """<h1>${form.title}</h1>
                <form method="post" action="/address">
                <input type="hidden" name="t" value="$token">
                <label>Адрес <input name="address" placeholder="${form.example}" maxlength="512"
                    autocapitalize="off" autocomplete="off" spellcheck="false" required></label>
                <button type="submit">Отправить на ТВ</button>
                </form><p>$error</p>""",
        )

        private fun text(status: Status, body: String) =
            newFixedLengthResponse(status, "text/plain; charset=utf-8", body).withHeaders()

        private fun html(status: Status, body: String) =
            newFixedLengthResponse(status, "text/html; charset=utf-8", body).withHeaders()

        private fun Response.withHeaders() = apply {
            addHeader("Cache-Control", "no-store")
            addHeader("Referrer-Policy", "no-referrer")
            addHeader("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'")
            closeConnection(true)
        }

        private fun page(body: String) = """<!doctype html><html lang="ru"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>${form.title}</title>
            <style>
            body{font:1rem system-ui,sans-serif;margin:1.5rem}
            main{max-width:25rem;margin:auto}
            form,label{display:grid;gap:.75rem}
            input,button{box-sizing:border-box;width:100%;min-height:3rem;padding:.5rem;font:inherit}
            </style></head><body><main>$body</main></body></html>"""
    }
}
