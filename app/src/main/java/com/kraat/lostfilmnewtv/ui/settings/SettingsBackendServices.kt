package com.kraat.lostfilmnewtv.ui.settings

import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeAvailabilityChecker
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClient
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClientResolver
import com.kraat.lostfilmnewtv.platform.torrserve.TorrentServerClient
import com.kraat.lostfilmnewtv.platform.torrserve.normalizeServerBaseUrl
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
    okHttpClient: OkHttpClient,
    private val availabilityChecker: TorrServeAvailabilityChecker,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val server: TorrentServerClient = TorrentServerClient(okHttpClient),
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
        val siloAvailable = normalized != null && server.isSiloAvailable(normalized)
        if (siloAvailable) {
            return@withContext TorrServeEndpointCheck(
                normalized,
                appInstalled,
                siloAvailable,
                client = TorrServeClient.SILO,
            )
        }
        val auth = if (login.isEmpty() &&
            password.isEmpty()
        ) {
            null
        } else {
            Credentials.basic(login, password)
        }
        val probe = normalized?.let { server.probeMatrix(it, auth) }
        val status = probe?.status
        TorrServeEndpointCheck(
            normalizedBaseUrl = normalized,
            isAppInstalled = appInstalled,
            client = TorrServeClient.MATRIX,
            isEndpointReachable = status in 200..299,
            upgradedToHttps = status in 200..299 && probe?.baseUrl != normalized,
            isAuthorizationRejected = status == 401 || status == 403,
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
