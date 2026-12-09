package com.kraat.lostfilmnewtv.data.network

import com.kraat.lostfilmnewtv.data.parser.LostFilmBaseUrl
import java.io.IOException
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

private val accountHosts = LostFilmBaseUrl.selectableMirrors
    .mapNotNull { it.toHttpUrlOrNull()?.host }
    .flatMap { listOf(it, it.removePrefix("www.")) }
    .toSet()

internal fun requireLostFilmAccountUrl(url: HttpUrl?) {
    if (url == null ||
        !url.isHttps ||
        url.port != 443 ||
        url.host !in accountHosts ||
        url.username.isNotEmpty() ||
        url.password.isNotEmpty()
    ) {
        throw IOException("LostFilm accounts require a known HTTPS mirror")
    }
}

internal fun Request.Builder.addLostFilmSessionCookie(url: HttpUrl, cookie: String?) {
    if (cookie.isNullOrBlank()) return
    requireLostFilmAccountUrl(url)
    header("Cookie", cookie)
}

internal fun OkHttpClient.withLostFilmAccountRedirectGuard(): OkHttpClient = newBuilder()
    .addNetworkInterceptor { chain ->
        val request = chain.request()
        if (request.header("Cookie") != null) requireLostFilmAccountUrl(request.url)
        chain.proceed(request)
    }
    .build()
