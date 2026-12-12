package com.kraat.lostfilmnewtv.data.settings

import com.kraat.lostfilmnewtv.data.network.LanHttpServer
import com.kraat.lostfilmnewtv.data.network.findLanIpv4
import java.io.IOException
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
        val token = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") {
            "%02x".format(it)
        }
        val server = Session(ip, token, form, normalize)
        try {
            server.start()
            onReady("http://$ip:${server.listeningPort}/#t=$token")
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
    ) : LanHttpServer(ip, 0) {
        val address = CompletableDeferred<String>()
        private val accepted = AtomicBoolean()

        override suspend fun serve(request: Request): Response = when {
            request.method == Method.GET && request.path == "/" ->
                response(Status.OK, "text/html; charset=utf-8", form()).withHeaders()
            request.method == Method.GET && request.path == "/form.js" ->
                response(Status.OK, "text/javascript; charset=utf-8", FORM_SCRIPT).withHeaders()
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
            val normalized =
                params["address"]?.singleOrNull()?.takeIf { it.length <= 512 }?.let(normalize)
                    ?: return text(
                        Status.BAD_REQUEST,
                        "Введите корректный адрес, например ${form.example}.",
                    )
            if (!accepted.compareAndSet(
                    false,
                    true,
                )
            ) {
                return text(Status.GONE, "QR-код уже использован.")
            }

            val body = "Адрес отправлен. Проверьте адрес и нажмите «Сохранить» на телевизоре.".toByteArray()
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

        private fun form() = """<!doctype html><html lang="ru"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>${form.title}</title>
            <style>
            body{font:1rem system-ui,sans-serif;margin:1.5rem}
            main{max-width:25rem;margin:auto}
            form,label{display:grid;gap:.75rem}
            input,button{box-sizing:border-box;width:100%;min-height:3rem;padding:.5rem;font:inherit}
            </style><script src="/form.js" defer></script></head><body><main>
            <h1>${form.title}</h1>
            <form method="post" action="/address">
            <label>Адрес <input name="address" placeholder="${form.example}" maxlength="512"
                autocapitalize="off" autocomplete="off" spellcheck="false" required></label>
            <button type="submit" disabled>Отправить на ТВ</button>
            </form><p id="status" role="status">Отсканируйте QR-код на телевизоре.</p>
            </main></body></html>"""
    }

    private companion object {
        const val FORM_SCRIPT = """
            const form = document.querySelector('form');
            const submit = form.querySelector('button');
            const status = document.getElementById('status');
            let token = '';

            function readQr() {
                const supplied = new URLSearchParams(location.hash.slice(1)).get('t') || '';
                if (!/^[a-f0-9]{32}$/.test(supplied)) return;
                token = supplied;
                history.replaceState(null, '', location.pathname);
                submit.disabled = false;
                status.textContent = '';
            }

            window.addEventListener('hashchange', readQr);
            readQr();
            form.addEventListener('submit', async event => {
                event.preventDefault();
                if (!token || submit.disabled) return;
                submit.disabled = true;
                const body = new URLSearchParams(new FormData(form));
                body.set('t', token);
                try {
                    const response = await fetch('/address', { method: 'POST', body });
                    status.textContent = await response.text();
                    if (response.ok) {
                        form.remove();
                        return;
                    }
                } catch {
                    status.textContent = 'Не удалось отправить адрес. Проверьте подключение и попробуйте ещё раз.';
                }
                submit.disabled = false;
            });
        """
    }
}
