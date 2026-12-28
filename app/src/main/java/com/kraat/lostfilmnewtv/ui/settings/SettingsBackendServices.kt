package com.kraat.lostfilmnewtv.ui.settings

import com.kraat.lostfilmnewtv.platform.torrserve.MatrixSpeed
import com.kraat.lostfilmnewtv.platform.torrserve.ServerEndpoint
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeAvailabilityChecker
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClient
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClientResolver
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeTrace
import com.kraat.lostfilmnewtv.platform.torrserve.TorrentServerClient
import com.kraat.lostfilmnewtv.platform.torrserve.measureDownload
import com.kraat.lostfilmnewtv.platform.torrserve.normalizeServerBaseUrl
import com.kraat.lostfilmnewtv.platform.torrserve.probeServer
import java.io.IOException
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient

data class TorrServeEndpointCheck(
    val normalizedBaseUrl: String?,
    val isAppInstalled: Boolean,
    val isEndpointReachable: Boolean,
    val isAuthorizationRejected: Boolean = false,
    val client: TorrServeClient? = null,
    val upgradedToHttps: Boolean = false,
)

interface TorrServeEndpointChecker {
    suspend fun findServers(): List<String> = emptyList()
    suspend fun speed(baseUrl: String, login: String, password: String): MatrixSpeed? = null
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
    private val server: TorrentServerClient = TorrentServerClient(okHttpClient),
    private val search: suspend () -> List<String> = { emptyList() },
) : TorrServeEndpointChecker {
    override suspend fun findServers(): List<String> = search()

    override suspend fun isClientAvailable(): Boolean = availabilityChecker.isAvailable()

    override suspend fun installedClients(): List<TorrServeClient> =
        (availabilityChecker as? TorrServeClientResolver)?.resolveClients()
            ?: super.installedClients()

    override suspend fun speed(baseUrl: String, login: String, password: String): MatrixSpeed? =
        withContext(ioDispatcher) {
            val base = normalizeTorrServeBaseUrl(baseUrl) ?: return@withContext null
            val auth = if (login.isEmpty() && password.isEmpty()) {
                null
            } else {
                Credentials.basic(login, password)
            }
            val start = TimeSource.Monotonic.markNow()
            val probe = server.probeMatrix(base, auth)
            if (!probe.available) return@withContext null
            val latency = start.elapsedNow().inWholeMilliseconds
            val endpoint = ServerEndpoint(probe.baseUrl, TorrServeClient.MATRIX, auth)
            try {
                MatrixSpeed(latency, okHttpClient.measureDownload(endpoint))
            } catch (_: IOException) {
                null
            }
        }

    override suspend fun check(
        baseUrl: String,
        login: String,
        password: String,
    ): TorrServeEndpointCheck = withContext(ioDispatcher) {
        val normalized = normalizeTorrServeBaseUrl(baseUrl)
        if (normalized == null) coroutineContext[TorrServeTrace]?.event("Invalid address")
        val clients = installedClients()
        val appInstalled = clients.isNotEmpty()
        val auth = if (login.isEmpty() &&
            password.isEmpty()
        ) {
            null
        } else {
            Credentials.basic(login, password)
        }
        val probe = normalized?.let { server.probeServer(it, auth) }
        val matrix = probe?.matrix
        val siloAvailable = probe?.siloAvailable == true
        TorrServeEndpointCheck(
            normalizedBaseUrl = normalized,
            isAppInstalled = appInstalled,
            client = if (siloAvailable) TorrServeClient.SILO else TorrServeClient.MATRIX,
            isEndpointReachable = matrix?.available == true || siloAvailable,
            upgradedToHttps = matrix?.available == true && matrix.baseUrl != normalized,
            isAuthorizationRejected = !siloAvailable &&
                (matrix?.status == 401 || matrix?.status == 403),
        )
    }
}

fun normalizeTorrServeBaseUrl(raw: String): String? = normalizeServerBaseUrl(raw)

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
