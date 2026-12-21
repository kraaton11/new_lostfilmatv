package com.kraat.lostfilmnewtv.data.settings

import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.network.LanHttpServer
import com.kraat.lostfilmnewtv.data.network.findLanIpv4
import com.kraat.lostfilmnewtv.data.network.newLanSessionToken
import com.kraat.lostfilmnewtv.platform.torrserve.parseServerAddress
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred

private const val MAX_ADDRESS_LENGTH = 512

class PhoneAddressServer internal constructor(
    private val strings: AppStrings,
    private val lanAddress: () -> String?,
) {
    @Inject constructor(strings: AppStrings) : this(strings, ::findLanIpv4)

    enum class Form(val title: Int, val example: String) {
        TORRSERVE(R.string.phone_torr_title, "nas.local:8090"),
        MIRROR(R.string.phone_mirror_title, "https://mirror.example.com"),
    }

    /** Listens until one response has been sent or the calling coroutine is cancelled. */
    suspend fun receive(
        normalize: (String) -> String?,
        form: Form = Form.TORRSERVE,
        onReady: suspend (String) -> Unit,
    ): String {
        val ip = lanAddress() ?: throw IOException("No LAN address")
        val token = newLanSessionToken()
        val server = Session(ip, token, form, normalize)
        try {
            server.start()
            onReady("http://$ip:${server.listeningPort}/#t=$token")
            return server.address.await()
        } finally {
            server.stop()
        }
    }

    private inner class Session(
        ip: String,
        private val token: String,
        private val form: Form,
        private val normalize: (String) -> String?,
    ) : LanHttpServer(ip, 0) {
        val address = CompletableDeferred<String>()
        private val accepted = AtomicBoolean()

        override suspend fun serve(request: Request): Response = when {
            request.method == Method.GET && request.path == "/" ->
                response(Status.OK, "text/html; charset=utf-8", form()).withHeaders()
            request.method == Method.GET && request.path == "/form.js" -> {
                val script = strings.rawText(R.raw.phone_address_script)
                response(Status.OK, "text/javascript; charset=utf-8", script).withHeaders()
            }
            request.method == Method.POST && request.path == "/address" -> acceptAddress(request)
            else -> text(Status.NOT_FOUND, "Not found")
        }

        private fun acceptAddress(request: Request): Response {
            if (request.hasQuery) return text(Status.UNAUTHORIZED, "Unauthorized")
            val params = request.readForm() ?: return text(Status.BAD_REQUEST, "Bad request")
            val supplied = params["t"]?.singleOrNull().orEmpty()
            if (!MessageDigest.isEqual(token.toByteArray(), supplied.toByteArray())) {
                return text(Status.UNAUTHORIZED, "Unauthorized")
            }
            val normalized = params["address"]?.singleOrNull()
                ?.takeIf { it.length <= MAX_ADDRESS_LENGTH }
                ?.let(normalize)
                ?: return text(
                    Status.BAD_REQUEST,
                    strings.format(R.string.phone_address_invalid, form.example),
                )
            if (!accepted.compareAndSet(
                    false,
                    true,
                )
            ) {
                return text(Status.GONE, strings[R.string.phone_address_used])
            }

            val body = buildString {
                append(strings[R.string.phone_address_sent])
                if (form == Form.TORRSERVE &&
                    parseServerAddress(normalized)?.externalHttp == true
                ) {
                    append(" ").append(strings[R.string.torr_http_warning])
                }
            }.toByteArray()
            return Response(Status.OK, "text/plain; charset=utf-8", body) {
                address.complete(normalized)
            }.withHeaders()
        }

        private fun text(status: Status, body: String) =
            response(status, "text/plain; charset=utf-8", body).withHeaders()

        private fun Response.withHeaders() = apply {
            headers["Content-Security-Policy"] =
                "default-src 'none'; style-src 'unsafe-inline'; script-src 'self'; connect-src 'self'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'"
        }

        private fun form() = strings.rawText(R.raw.phone_address)
            .replace("{{title}}", android.text.TextUtils.htmlEncode(strings[form.title]))
            .replace("{{example}}", android.text.TextUtils.htmlEncode(form.example))
    }
}
