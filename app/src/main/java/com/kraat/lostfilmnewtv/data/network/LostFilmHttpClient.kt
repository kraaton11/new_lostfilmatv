package com.kraat.lostfilmnewtv.data.network

import com.kraat.lostfilmnewtv.data.auth.SessionStore
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.mirror.LostFilmMirrorChecker
import com.kraat.lostfilmnewtv.data.mirror.isLostFilmReleasePage
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.FavoriteToggleNetworkResult
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.parser.BASE_URL
import com.kraat.lostfilmnewtv.data.parser.resolveUrl
import java.io.IOException
import java.net.HttpURLConnection
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

private fun schedulePageUrl(baseUrl: String = BASE_URL): String = "$baseUrl/schedule/my_0/type_0"

interface LostFilmHttpClient {
    fun clearCache() = Unit

    suspend fun fetchNewPage(pageNumber: Int): String

    suspend fun fetchMoviesPage(pageNumber: Int = 1, sort: CatalogSort = CatalogSort.Added): String

    suspend fun fetchSeriesCatalogPage(
        pageNumber: Int = 1,
        sort: CatalogSort = CatalogSort.Added,
        status: SeriesStatus = SeriesStatus.All,
    ): String

    suspend fun fetchSchedulePage(): String

    suspend fun fetchDetails(detailsUrl: String): String

    suspend fun fetchAccountPage(path: String): String

    suspend fun fetchSeasonWatchedEpisodeMarks(refererUrl: String, serialId: String): String

    suspend fun fetchTorrentRedirect(playEpisodeId: String): String

    suspend fun fetchTorrentPage(url: String): String

    suspend fun setEpisodeWatched(
        detailsUrl: String,
        playEpisodeId: String,
        ajaxSessionToken: String,
        targetWatched: Boolean,
    ): Boolean

    suspend fun toggleFavorite(
        refererUrl: String,
        favoriteTargetId: Int,
        ajaxSessionToken: String,
    ): FavoriteToggleNetworkResult
}

/**
 * Единственная реализация [LostFilmHttpClient].
 *
 * Если [sessionStore] задан — добавляет Cookie-заголовок к каждому запросу
 * (аутентифицированный режим). Если null — работает анонимно.
 *
 * До рефакторинга были два почти идентичных класса:
 * [OkHttpLostFilmHttpClient] и [AuthenticatedLostFilmHttpClient]. Они объединены здесь.
 */
class OkHttpLostFilmHttpClient(
    private val sessionStore: SessionStore? = null,
    private val okHttpClient: OkHttpClient,
    private val mirror: LostFilmBaseUrl = LostFilmBaseUrl(),
) : LostFilmHttpClient {

    override fun clearCache() {
        okHttpClient.cache?.evictAll()
    }

    private val mirrorChecker by lazy { LostFilmMirrorChecker(okHttpClient) }

    private fun accountOrigins(): Set<String> = accountOrigins(mirror)

    override suspend fun fetchNewPage(pageNumber: Int): String = withContext(Dispatchers.IO) {
        executeLostFilm(expectReleasePage = pageNumber <= 1) { baseUrl ->
            if (pageNumber <= 1) "$baseUrl/new/" else "$baseUrl/new/page_$pageNumber"
        }
    }

    override suspend fun fetchMoviesPage(pageNumber: Int, sort: CatalogSort): String =
        withContext(Dispatchers.IO) {
            executeLostFilm { moviesPageUrl(pageNumber, sort, it) }
        }

    override suspend fun fetchSeriesCatalogPage(
        pageNumber: Int,
        sort: CatalogSort,
        status: SeriesStatus,
    ): String = withContext(Dispatchers.IO) {
        executeSeriesCatalogSearch(pageNumber, sort, status.queryValue)
    }

    override suspend fun fetchSchedulePage(): String = withContext(Dispatchers.IO) {
        executeLostFilm(url = ::schedulePageUrl)
    }

    override suspend fun fetchDetails(detailsUrl: String): String = withContext(Dispatchers.IO) {
        executeLostFilm { resolveUrl(detailsUrl, it) }
    }

    override suspend fun fetchAccountPage(path: String): String = withContext(Dispatchers.IO) {
        executeLostFilm(publicPage = false) { resolveUrl(path, it) }
    }

    override suspend fun fetchSeasonWatchedEpisodeMarks(
        refererUrl: String,
        serialId: String,
    ): String = withContext(Dispatchers.IO) {
        ajaxPost(mirror.get(), refererUrl, "getmarks") {
            add("id", serialId)
        }
    }

    override suspend fun fetchTorrentRedirect(playEpisodeId: String): String =
        withContext(Dispatchers.IO) {
            executeLostFilm(publicPage = false) { "$it/v_search.php?a=$playEpisodeId" }
        }

    override suspend fun fetchTorrentPage(url: String): String = withContext(Dispatchers.IO) {
        executePublicTorrentPage(url)
    }

    override suspend fun setEpisodeWatched(
        detailsUrl: String,
        playEpisodeId: String,
        ajaxSessionToken: String,
        targetWatched: Boolean,
    ): Boolean = withContext(Dispatchers.IO) {
        val mode = if (targetWatched) "on" else "off"
        val body = ajaxPost(mirror.get(), detailsUrl, "markepisode") {
            add("val", playEpisodeId)
            add("auto", "0")
            add("mode", mode)
            add("session", ajaxSessionToken)
        }
        ajaxResultRegex.find(body)?.groupValues?.get(1) == mode
    }

    override suspend fun toggleFavorite(
        refererUrl: String,
        favoriteTargetId: Int,
        ajaxSessionToken: String,
    ): FavoriteToggleNetworkResult = withContext(Dispatchers.IO) {
        val body = ajaxPost(mirror.get(), refererUrl, "follow") {
            add("id", favoriteTargetId.toString())
            add("session", ajaxSessionToken)
        }
        when (ajaxResultRegex.find(body)?.groupValues?.get(1)) {
            "on" -> FavoriteToggleNetworkResult.ToggledOn
            "off" -> FavoriteToggleNetworkResult.ToggledOff
            else -> FavoriteToggleNetworkResult.Unknown
        }
    }

    private suspend fun executeLostFilm(
        publicPage: Boolean = true,
        expectReleasePage: Boolean = false,
        url: (String) -> String,
    ): String {
        val cookieHeader = sessionStore?.read()?.toCookieString()?.takeIf { it.isNotBlank() }
        val selection = mirror.selection
        val automatic = publicPage && cookieHeader == null && selection.automatic
        return withMirrorRetry(selection, automatic) { baseUrl ->
            val target = requireLostFilmUrl(url(baseUrl), baseUrl)
            val body = executeLostFilmRequest(target, cookieHeader)
            if (automatic && expectReleasePage && !isLostFilmReleasePage(body)) {
                throw IOException("Unexpected release page for ${target.redactedForError()}")
            }
            body
        }
    }

    private suspend fun <T> withMirrorRetry(
        selection: LostFilmBaseUrl.Selection,
        automatic: Boolean,
        request: suspend (String) -> T,
    ): T {
        try {
            return request(selection.activeUrl)
        } catch (failure: IOException) {
            coroutineContext.ensureActive()
            if (!automatic || !failure.allowsMirrorRetry()) throw failure
            val retryUrl = mirror.failoverMutex.withLock {
                coroutineContext.ensureActive()
                val current = mirror.selection
                if (current !== selection) {
                    current.activeUrl.takeIf { current.revision == selection.revision }
                } else {
                    val available = LostFilmBaseUrl.failoverMirrors.firstOrNull {
                        coroutineContext.ensureActive()
                        it != selection.activeUrl && mirrorChecker.isAvailable(it)
                    }
                    coroutineContext.ensureActive()
                    available?.takeIf { mirror.switchMirror(selection, it) }
                }
            } ?: throw failure
            coroutineContext.ensureActive()
            return request(retryUrl)
        }
    }

    private suspend fun executeLostFilmRequest(parsedUrl: HttpUrl, cookieHeader: String?): String {
        val requestBuilder = Request.Builder()
            .url(parsedUrl)
            .header("User-Agent", USER_AGENT_PUBLIC)

        requestBuilder.addLostFilmSessionCookie(parsedUrl, cookieHeader, accountOrigins())

        val body = okHttpClient.newCall(requestBuilder.build()).awaitBody()
        if (cookieHeader != null && lostFilmResponseLooksAnonymous(body)) {
            sessionStore?.markExpired()
        }
        return body
    }

    private suspend fun executePublicTorrentPage(url: String): String {
        val parsedUrl = requireTorrentPageUrl(url, mirror.get())
        val request = Request.Builder()
            .url(parsedUrl)
            .header("User-Agent", USER_AGENT_PUBLIC)
            .build()

        return okHttpClient.newCall(request).awaitBody()
    }

    private suspend fun executeSeriesCatalogSearch(
        pageNumber: Int,
        sort: CatalogSort,
        status: Int,
    ): String = mirror.selection.let { selection ->
        val automatic =
            selection.automatic &&
                sessionStore == null &&
                status != SeriesStatus.Favorites.queryValue
        withMirrorRetry(selection, automatic) { baseUrl ->
            executeSeriesCatalogRequest(baseUrl, pageNumber, sort, status)
        }
    }

    private suspend fun executeSeriesCatalogRequest(
        baseUrl: String,
        pageNumber: Int,
        sort: CatalogSort,
        status: Int,
    ): String {
        val offset = ((pageNumber.coerceAtLeast(1) - 1) * SERIES_CATALOG_PAGE_SIZE).coerceAtLeast(0)
        return ajaxPost(baseUrl, "/series/", "search", includeAjaxHeaders = false) {
            add("o", offset.toString())
            add("s", sort.queryValue.toString())
            add("t", status.toString())
        }
    }

    private suspend fun ajaxPost(
        baseUrl: String,
        refererUrl: String,
        type: String,
        includeAjaxHeaders: Boolean = true,
        fields: FormBody.Builder.() -> Unit,
    ): String {
        val ajaxUrl = requireLostFilmUrl("$baseUrl/ajaxik.php", baseUrl)
        val safeRefererUrl = requireLostFilmUrl(resolveUrl(refererUrl, baseUrl), baseUrl)
        val requestBuilder = Request.Builder()
            .url(ajaxUrl)
            .header("User-Agent", USER_AGENT_PUBLIC)
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .header("Referer", safeRefererUrl.toString())
            .post(FormBody.Builder().add("act", "serial").add("type", type).apply(fields).build())
        if (includeAjaxHeaders) {
            requestBuilder.header("Origin", baseUrl)
            requestBuilder.header("X-Requested-With", "XMLHttpRequest")
        }
        requestBuilder.addLostFilmSessionCookie(
            ajaxUrl,
            sessionStore?.read()?.toCookieString(),
            accountOrigins(),
        )
        return okHttpClient.newCall(requestBuilder.build()).awaitBody()
    }

    companion object {
        const val USER_AGENT_PUBLIC =
            "Mozilla/5.0 (Android TV; LostFilmNewTV) AppleWebKit/537.36 Chrome/132.0.0.0 Safari/537.36"
    }
}

internal const val MOVIES_PAGE_SIZE = 20
internal const val SERIES_CATALOG_PAGE_SIZE = 20

private fun moviesPageUrl(pageNumber: Int, sort: CatalogSort, baseUrl: String = BASE_URL): String {
    val offset = ((pageNumber.coerceAtLeast(1) - 1) * MOVIES_PAGE_SIZE).coerceAtLeast(0)
    return if (offset == 0) {
        "$baseUrl/movies/?type=search&s=${sort.queryValue}&t=0"
    } else {
        "$baseUrl/movies/?type=search&s=${sort.queryValue}&t=0&o=$offset"
    }
}

// Псевдоним для обратной совместимости мест, где явно использовался
// AuthenticatedLostFilmHttpClient (например, в тестах).
typealias AuthenticatedLostFilmHttpClient = OkHttpLostFilmHttpClient

private val ajaxResultRegex = Regex(""""result"\s*:\s*"(on|off)"""")

private const val HTTP_UNAVAILABLE_FOR_LEGAL_REASONS = 451
private const val HTTP_SERVER_ERROR_MAX = 599
private val serverErrorCodes = HttpURLConnection.HTTP_INTERNAL_ERROR..HTTP_SERVER_ERROR_MAX

private class LostFilmHttpFailure(val code: Int, url: HttpUrl) :
    IOException("HTTP $code for ${url.redactedForError()}")

private fun IOException.allowsMirrorRetry(): Boolean = when (this) {
    is RejectedLostFilmUrl -> false
    is LostFilmHttpFailure ->
        code == HttpURLConnection.HTTP_FORBIDDEN ||
            code == HTTP_UNAVAILABLE_FOR_LEGAL_REASONS ||
            code in serverErrorCodes
    else -> true
}

private class RejectedLostFilmUrl(message: String) : IOException(message)

private fun requireLostFilmUrl(url: String, baseUrl: String = BASE_URL): HttpUrl {
    val parsed = url.toHttpUrlOrNull() ?: throw RejectedLostFilmUrl("Invalid LostFilm URL")
    if (parsed.scheme != "https" || parsed.origin() !in lostFilmOrigins(baseUrl)) {
        throw RejectedLostFilmUrl("Rejected non-LostFilm URL: ${parsed.redactedForError()}")
    }
    return parsed
}

private fun requireTorrentPageUrl(url: String, baseUrl: String): HttpUrl {
    val parsed = url.toHttpUrlOrNull() ?: throw IOException("Invalid torrent URL")
    if (parsed.scheme != "https" || parsed.host !in torrentPageHosts(baseUrl)) {
        throw IOException("Rejected torrent URL: ${parsed.redactedForError()}")
    }
    return parsed
}

private fun HttpUrl.redactedForError(): String = newBuilder()
    .username("")
    .password("")
    .query(null)
    .fragment(null)
    .build()
    .toString()

private const val FALLBACK_LOSTFILM_HOST = "www.lostfilm.today"
private const val TORRENT_PAGE_HOST = "n.tracktor.site"

/**
 * Origins allowed for LostFilm requests, derived from the currently configured base URL
 * (`BASE_URL`). Changing the mirror in Settings therefore also updates this allowlist.
 * Both the `www.` and bare host forms are accepted because a custom mirror may answer
 * redirects between them, and the configured port (including a non-default one) is kept.
 */
private fun lostFilmOrigins(baseUrl: String = BASE_URL): Set<String> {
    val parsed = baseUrl.toHttpUrlOrNull()
    val host = parsed?.host?.takeIf { it.isNotBlank() } ?: FALLBACK_LOSTFILM_HOST
    val port = parsed?.port ?: HttpUrl.defaultPort("https")
    val bareHost = host.removePrefix("www.")
    return setOf(bareHost, "www.$bareHost").mapTo(mutableSetOf()) { "https://$it:$port" }
}

/**
 * Origins a session cookie may be sent to: the mirror selected by the user (any origin
 * the user configured in Settings) plus the built-in mirrors. Custom mirrors come
 * entirely from [LostFilmBaseUrl] — there is no fixed allowlist beyond that.
 */
internal fun accountOrigins(mirror: LostFilmBaseUrl): Set<String> = lostFilmOrigins(mirror.get()) +
    LostFilmBaseUrl.selectableMirrors.flatMap { mirrorUrl -> lostFilmOrigins(mirrorUrl) }

/**
 * Hosts allowed for public LostFilm requests made against [baseUrl]. The check is done
 * against the same-origin variants generated from the user-configured mirror, including
 * its port, so arbitrary mirrors (and their `www.` redirects) keep working.
 */
private fun lostFilmHosts(baseUrl: String = BASE_URL): Set<String> =
    lostFilmOrigins(baseUrl).mapNotNull { it.toHttpUrlOrNull()?.host }.toSet()

private fun torrentPageHosts(baseUrl: String): Set<String> =
    lostFilmHosts(baseUrl) + TORRENT_PAGE_HOST

internal suspend fun Call.awaitBody(): String = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            val result = runCatching {
                response.use {
                    val url = request().url
                    if (!it.isSuccessful) throw LostFilmHttpFailure(it.code, url)
                    it.body?.string()
                        ?: throw IOException(
                            "Empty response body for ${url.redactedForError()}",
                        )
                }
            }
            continuation.resumeWith(result)
        }
    })
}
