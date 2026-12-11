package com.kraat.lostfilmnewtv.data.network

import java.io.IOException
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * A session cookie may only be sent to the mirror the user explicitly configured
 * (via [com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl]) or to a built-in mirror.
 * The configured mirror is not restricted to the built-in list: users pick whichever
 * LostFilm mirror works for them. The check still rejects anything that is not https,
 * uses a non-default port, embeds credentials, or points at a different host than the
 * configured/built-in mirrors — e.g. a redirect or a poisoned link in fetched HTML.
 */
internal fun requireLostFilmAccountUrl(url: HttpUrl?, allowedHosts: Set<String>) {
    if (url == null ||
        !url.isHttps ||
        url.port != 443 ||
        url.host !in allowedHosts ||
        url.username.isNotEmpty() ||
        url.password.isNotEmpty()
    ) {
        throw IOException("LostFilm accounts require the configured HTTPS mirror")
    }
}

internal fun Request.Builder.addLostFilmSessionCookie(
    url: HttpUrl,
    cookie: String?,
    allowedHosts: Set<String>,
) {
    if (cookie.isNullOrBlank()) return
    requireLostFilmAccountUrl(url, allowedHosts)
    header("Cookie", cookie)
}

internal fun OkHttpClient.withLostFilmAccountRedirectGuard(
    allowedHosts: () -> Set<String>,
): OkHttpClient = newBuilder()
    .addNetworkInterceptor { chain ->
        val request = chain.request()
        if (request.header("Cookie") != null) requireLostFilmAccountUrl(request.url, allowedHosts())
        chain.proceed(request)
    }
    .build()
