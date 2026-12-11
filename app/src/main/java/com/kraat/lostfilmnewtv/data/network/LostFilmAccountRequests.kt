package com.kraat.lostfilmnewtv.data.network

import java.io.IOException
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * A session cookie may only be sent to the mirror the user explicitly configured
 * (via [com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl]) or to a built-in mirror.
 * The configured mirror is not restricted to the built-in list: users pick whichever
 * LostFilm mirror works for them, including one on a non-default HTTPS port. The check
 * still rejects anything that is not https, embeds credentials, or points at a different
 * origin (host and port) than the configured/built-in mirrors — e.g. a redirect or a
 * poisoned link in fetched HTML.
 */
internal fun requireLostFilmAccountUrl(url: HttpUrl?, allowedOrigins: Set<String>) {
    if (url == null ||
        !url.isHttps ||
        url.origin() !in allowedOrigins ||
        url.username.isNotEmpty() ||
        url.password.isNotEmpty()
    ) {
        throw IOException("LostFilm accounts require the configured HTTPS mirror")
    }
}

internal fun HttpUrl.origin(): String = "https://$host:$port"

internal fun Request.Builder.addLostFilmSessionCookie(
    url: HttpUrl,
    cookie: String?,
    allowedOrigins: Set<String>,
) {
    if (cookie.isNullOrBlank()) return
    requireLostFilmAccountUrl(url, allowedOrigins)
    header("Cookie", cookie)
}

internal fun OkHttpClient.withLostFilmAccountRedirectGuard(
    allowedOrigins: () -> Set<String>,
): OkHttpClient = newBuilder()
    .addNetworkInterceptor { chain ->
        val request = chain.request()
        if (request.header("Cookie") != null) {
            requireLostFilmAccountUrl(request.url, allowedOrigins())
        }
        chain.proceed(request)
    }
    .build()
