package com.kraat.lostfilmnewtv.data.network

import coil3.intercept.Interceptor
import coil3.network.CacheStrategy
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.request.ImageResult
import coil3.request.Options
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val mirrors = LostFilmBaseUrl.selectableMirrors.map { it.toHttpUrl() }

private fun sharedKey(address: String): String? {
    val url = address.toHttpUrlOrNull() ?: return null
    val knownMirror = mirrors.any {
        it.scheme == url.scheme && it.host == url.host && it.port == url.port
    }
    return if (knownMirror && url.encodedPath.startsWith("/Static/Images/")) {
        LostFilmBaseUrl.DEFAULT + url.encodedPath + (url.encodedQuery?.let { "?$it" } ?: "")
    } else {
        null
    }
}

// Run after portrait selection so each fallback gets its own key.
internal object ArtworkDiskKey : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        val key = (request.data as? String)?.let(::sharedKey) ?: return chain.proceed()
        return chain.withRequest(request.newBuilder().diskCacheKey(key).build()).proceed()
    }
}

internal object ArtworkCacheStrategy : CacheStrategy {
    private val successCodes = 200..299

    override suspend fun read(
        cacheResponse: NetworkResponse,
        networkRequest: NetworkRequest,
        options: Options,
    ): CacheStrategy.ReadResult {
        // Older versions could store a 404 under the primary mirror's URL.
        if (cacheResponse.code !in successCodes && sharedKey(networkRequest.url) != null) {
            return CacheStrategy.ReadResult(networkRequest)
        }
        return CacheStrategy.DEFAULT.read(cacheResponse, networkRequest, options)
    }

    override suspend fun write(
        cacheResponse: NetworkResponse?,
        networkRequest: NetworkRequest,
        networkResponse: NetworkResponse,
        options: Options,
    ): CacheStrategy.WriteResult {
        if (networkResponse.code !in successCodes && sharedKey(networkRequest.url) != null) {
            return CacheStrategy.WriteResult.DISABLED
        }
        return CacheStrategy.DEFAULT.write(cacheResponse, networkRequest, networkResponse, options)
    }
}
