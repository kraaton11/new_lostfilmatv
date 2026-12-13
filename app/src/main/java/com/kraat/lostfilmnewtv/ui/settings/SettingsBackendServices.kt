package com.kraat.lostfilmnewtv.ui.settings

import com.kraat.lostfilmnewtv.platform.torrserve.SiloServerClient
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeAvailabilityChecker
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClient
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClientResolver
import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.buffer
import okio.source

data class TorrServeEndpointCheck(
    val normalizedBaseUrl: String?,
    val isAppInstalled: Boolean,
    val isEndpointReachable: Boolean,
    val isAuthorizationRejected: Boolean = false,
    val client: TorrServeClient? = null,
)

interface TorrServeEndpointChecker {
    suspend fun isClientAvailable(): Boolean
    suspend fun installedClients(): List<TorrServeClient> =
        if (isClientAvailable()) listOf(TorrServeClient.MATRIX) else emptyList()
    suspend fun check(
        baseUrl: String,
        login: String = "",
        password: String = "",
    ): TorrServeEndpointCheck
}

class OkHttpTorrServeEndpointChecker(
    private val okHttpClient: OkHttpClient,
    private val availabilityChecker: TorrServeAvailabilityChecker,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val silo: SiloServerClient = SiloServerClient(okHttpClient),
) : TorrServeEndpointChecker {
    override suspend fun isClientAvailable(): Boolean = availabilityChecker.isAvailable()

    override suspend fun installedClients(): List<TorrServeClient> =
        (availabilityChecker as? TorrServeClientResolver)?.resolveClients()
            ?: super.installedClients()

    override suspend fun check(
        baseUrl: String,
        login: String,
        password: String,
    ): TorrServeEndpointCheck = withContext(ioDispatcher) {
        val normalized = normalizeTorrServeBaseUrl(baseUrl)
        val clients = installedClients()
        val appInstalled = clients.isNotEmpty()
        val siloAvailable = normalized != null && silo.isAvailable(normalized)
        if (siloAvailable || TorrServeClient.MATRIX !in clients) {
            return@withContext TorrServeEndpointCheck(
                normalized,
                appInstalled,
                siloAvailable,
                client = TorrServeClient.SILO,
            )
        }
        val status = normalized?.let { responseStatus(it, login, password) }
        TorrServeEndpointCheck(
            normalizedBaseUrl = normalized,
            isAppInstalled = appInstalled,
            client = TorrServeClient.MATRIX,
            isEndpointReachable = status in 200..299,
            isAuthorizationRejected = status == 401 || status == 403,
        )
    }

    private fun responseStatus(baseUrl: String, login: String, password: String): Int? {
        val echoUrl = baseUrl.toHttpUrl().newBuilder().encodedPath("/echo").build()
        val clientBuilder = okHttpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .callTimeout(3, TimeUnit.SECONDS)
        val client = clientBuilder.build()
        val request = Request.Builder().url(echoUrl).apply {
            if (login.isNotEmpty() || password.isNotEmpty()) {
                header("Authorization", Credentials.basic(login, password))
            }
        }.build()
        return try {
            if (echoUrl.isHttps) {
                client.newCall(request).execute().use { it.code }
            } else {
                localEcho(echoUrl, request.header("Authorization"))
            }
        } catch (error: IOException) {
            null
        } catch (error: IllegalArgumentException) {
            null
        }
    }

    // Connect to the validated address directly, without a proxy, redirects or a second DNS lookup.
    private fun localEcho(url: HttpUrl, authorization: String?): Int? {
        val address = okHttpClient.dns.lookup(url.host)
            .firstOrNull(InetAddress::isLocalTorrServeAddress) ?: return null
        val host = if (':' in url.host) "[${url.host}]" else url.host
        return Socket(Proxy.NO_PROXY).use { socket ->
            socket.connect(InetSocketAddress(address, url.port), ECHO_TIMEOUT_MS)
            socket.soTimeout = ECHO_TIMEOUT_MS
            val request = buildString {
                append("GET /echo HTTP/1.1\r\nHost: $host:${url.port}\r\n")
                if (authorization != null) append("Authorization: $authorization\r\n")
                append("Connection: close\r\n\r\n")
            }
            socket.getOutputStream().write(request.encodeToByteArray())
            val input = socket.source().buffer()
            input.timeout().deadline(3, TimeUnit.SECONDS)
            val line = input.readUtf8LineStrict(STATUS_LINE_LIMIT)
            line.takeIf { it.startsWith("HTTP/1.") }?.split(' ')?.getOrNull(1)?.toIntOrNull()
        }
    }
}

private const val ECHO_TIMEOUT_MS = 2_000
private const val STATUS_LINE_LIMIT = 1024L

private fun InetAddress.isLocalTorrServeAddress(): Boolean = isLoopbackAddress ||
    isSiteLocalAddress ||
    isLinkLocalAddress ||
    (this is Inet6Address && (address[0].toInt() and 0xfe) == 0xfc)

fun normalizeTorrServeBaseUrl(raw: String): String? {
    val withScheme = raw.trim()
        .takeIf { it.isNotBlank() }
        ?.let { if ("://" in it) it else "http://$it" }
        ?: return null
    val parsed = withScheme.toHttpUrlOrNull() ?: return null
    if (parsed.host.isBlank()) return null
    return parsed.newBuilder()
        .username("")
        .password("")
        .encodedPath("/")
        .query(null)
        .fragment(null)
        .build()
        .toString()
        .trimEnd('/')
}

/**
 * Normalizes a user-entered LostFilm host. Accepts a bare host or a full URL, adds the
 * `https://` scheme when it is missing and trims trailing slashes, query and fragment.
 * Returns null for empty or malformed input, or for non-HTTPS schemes (the app talks to
 * LostFilm over HTTPS only).
 */
fun normalizeLostFilmHost(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return null
    val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
    val parsed = withScheme.toHttpUrlOrNull() ?: return null
    if (parsed.scheme != "https") return null
    if (parsed.host.isBlank()) return null
    if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null
    if (parsed.encodedPath.isNotBlank() && parsed.encodedPath != "/") return null
    return parsed.newBuilder()
        .query(null)
        .fragment(null)
        .build()
        .toString()
        .trimEnd('/')
}
