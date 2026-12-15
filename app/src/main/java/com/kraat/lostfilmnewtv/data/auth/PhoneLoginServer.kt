package com.kraat.lostfilmnewtv.data.auth

import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.network.LanHttpServer
import com.kraat.lostfilmnewtv.data.network.findLanIpv4
import com.kraat.lostfilmnewtv.data.network.newLanSessionToken
import java.io.IOException
import java.security.MessageDigest
import java.util.Timer
import java.util.TimerTask
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Мини-сервер внутри приложения на ТВ: телефон открывает форму по локальному адресу из QR,
 * вводит логин/пароль, а сам вход в LostFilm выполняет приложение на телевизоре.
 * Никакого внешнего сервера не нужно, но телефон и ТВ должны быть в одной сети.
 *
 * Защита: одноразовый случайный токен в ссылке, только запросы из локальной сети,
 * лимит попыток, срок жизни [ttlMillis], остановка после успешного входа.
 */
class PhoneLoginServer(
    private val strings: AppStrings,
    private val login: suspend (
        email: String,
        password: String,
        captcha: String?,
    ) -> PasswordLoginResult,
    private val captcha: suspend () -> ByteArray,
    private val ttlMillis: Long = LOGIN_TTL_MS,
    private val lanAddress: () -> String? = ::findLanIpv4,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var server: Server? = null

    @Volatile
    private var token: String = ""

    @Volatile
    private var expiresAt: Long = 0L
    private val attempts = AtomicInteger(0)
    private var stopTask: TimerTask? = null
    private val timer = Timer("phone-login-timer", true)

    /** Запускает сервер и возвращает ссылку для QR. Бросает [IOException], если нет локальной сети. */
    @Synchronized
    fun start(): String {
        stop()
        val ip = lanAddress() ?: throw IOException("No LAN address")
        token = newLanSessionToken()
        expiresAt = clock() + ttlMillis
        attempts.set(0)

        var lastError: IOException? = null
        for (port in PORTS) {
            val candidate = Server(ip, port)
            try {
                candidate.start()
            } catch (e: IOException) {
                candidate.stop()
                lastError = e
                continue
            }
            server = candidate
            stopTask = stopAfter(candidate, ttlMillis)
            return "http://$ip:$port/#t=$token"
        }
        throw lastError ?: IOException("No free port")
    }

    @Synchronized
    fun stop() {
        stopTask?.cancel()
        stopTask = null
        server?.close()
        server = null
        token = ""
    }

    private fun stopAfter(expected: Server, delayMillis: Long): TimerTask = object : TimerTask() {
        override fun run() {
            synchronized(this@PhoneLoginServer) {
                if (server === expected) stop()
            }
        }
    }.also { timer.schedule(it, delayMillis) }

    private fun tokenMatches(candidate: String): Boolean {
        val expected = token
        if (expected.isEmpty()) return false
        return MessageDigest.isEqual(expected.toByteArray(), candidate.toByteArray())
    }

    private inner class Server(ip: String, port: Int) : LanHttpServer(ip, port) {
        private val requestMutex = Mutex()

        @Volatile
        private var authenticated = false

        fun close() {
            stop()
        }

        override suspend fun serve(request: Request): Response {
            if (clock() > expiresAt) {
                return plain(Status.GONE, strings[R.string.phone_login_expired])
            }
            if (request.method == Method.GET && request.path == "/") {
                val page = strings.phoneLoginPage()
                return response(Status.OK, "text/html; charset=utf-8", page).apply {
                    headers["Content-Security-Policy"] =
                        "default-src 'none'; script-src 'unsafe-inline'; " +
                        "style-src 'unsafe-inline'; connect-src 'self'; img-src blob:; " +
                        "form-action 'self'; frame-ancestors 'none'; base-uri 'none'"
                }
            }
            if (request.method != Method.POST) return plain(Status.NOT_FOUND, "Not found")
            if (request.hasQuery) return plain(Status.UNAUTHORIZED, "Unauthorized")
            val params = request.readForm() ?: return plain(Status.BAD_REQUEST, "Bad request")
            if (authenticated || !tokenMatches(params["t"]?.singleOrNull().orEmpty())) {
                return plain(Status.UNAUTHORIZED, "Unauthorized")
            }

            return when (request.path) {
                "/captcha" -> serveCaptcha()
                "/login" -> handleLogin(params)
                else -> plain(Status.NOT_FOUND, "Not found")
            }
        }

        private suspend fun serveCaptcha(): Response = try {
            val bytes = requestMutex.withLock {
                if (authenticated) return plain(Status.UNAUTHORIZED, "Unauthorized")
                captcha()
            }
            val mime = when {
                bytes.isPng() -> "image/png"
                bytes.isGif() -> "image/gif"
                else -> "image/jpeg"
            }
            Response(Status.OK, mime, bytes)
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (_: IOException) {
            plain(Status.INTERNAL_ERROR, "Captcha unavailable")
        }

        private suspend fun handleLogin(params: Map<String, List<String>>): Response {
            if (attempts.incrementAndGet() > MAX_ATTEMPTS) return json(Status.FORBIDDEN, "too_many")

            val mail = params["mail"]?.firstOrNull().orEmpty().trim()
            val pass = params["pass"]?.firstOrNull().orEmpty()
            val captchaText = params["captcha"]?.firstOrNull()?.trim()?.ifBlank { null }
            if (mail.isEmpty() || pass.isEmpty()) return json(Status.OK, "invalid")

            val result = try {
                requestMutex.withLock {
                    if (authenticated) return plain(Status.UNAUTHORIZED, "Unauthorized")
                    login(mail, pass, captchaText).also {
                        authenticated = it == PasswordLoginResult.Authenticated
                    }
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: IOException) {
                PasswordLoginResult.NetworkError
            }
            return when (result) {
                PasswordLoginResult.Authenticated -> {
                    stopAfter(this, LOGIN_RESPONSE_GRACE_MS)
                    json(Status.OK, "ok")
                }
                PasswordLoginResult.NeedCaptcha -> json(Status.OK, "need_captcha")
                PasswordLoginResult.WrongCaptcha -> json(Status.OK, "wrong_captcha")
                PasswordLoginResult.InvalidCredentials -> json(Status.OK, "invalid")
                PasswordLoginResult.VerificationFailed -> json(Status.OK, "verification_failed")
                PasswordLoginResult.NetworkError -> json(Status.OK, "network")
            }
        }
        private fun ByteArray.isPng(): Boolean =
            size >= MIN_IMAGE_BYTES && this[0] == 0x89.toByte() && this[1] == 'P'.code.toByte()

        private fun ByteArray.isGif(): Boolean =
            size >= MIN_IMAGE_BYTES && this[0] == 'G'.code.toByte() && this[1] == 'I'.code.toByte()

        private fun json(status: Status, code: String) =
            response(status, "application/json; charset=utf-8", "{\"status\":\"$code\"}")

        private fun plain(status: Status, text: String) =
            response(status, "text/plain; charset=utf-8", text)
    }

    companion object {
        const val LOGIN_TTL_MS = 10 * 60 * 1000L
        private val PORTS = 8765..8775
        private const val LOGIN_RESPONSE_GRACE_MS = 3_000L
        private const val MIN_IMAGE_BYTES = 4
        private const val MAX_ATTEMPTS = 15
    }
}
