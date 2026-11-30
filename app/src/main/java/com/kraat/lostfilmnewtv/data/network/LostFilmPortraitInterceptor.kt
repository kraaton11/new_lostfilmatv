package com.kraat.lostfilmnewtv.data.network

import coil.intercept.Interceptor
import coil.request.ImageResult
import coil.request.SuccessResult
import com.kraat.lostfilmnewtv.data.parser.lostFilmPortraitUrl

internal const val PREFER_SERIES_PORTRAIT = "lostfilm.preferSeriesPortrait"

internal class LostFilmPortraitInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val originalRequest = chain.request
        val preferSeriesPortrait = originalRequest.parameters.value<Boolean>(PREFER_SERIES_PORTRAIT) == true
        val portraitUrl = (originalRequest.data as? String)
            ?.let { lostFilmPortraitUrl(it, preferSeriesPortrait = preferSeriesPortrait) }
            ?: return chain.proceed(originalRequest)

        val portraitRequest = originalRequest.newBuilder().data(portraitUrl).build()
        val result = chain.proceed(portraitRequest)
        if (result is SuccessResult) return result

        if (preferSeriesPortrait) {
            val thumbnailUrl = portraitUrl.replace("/Posters/shmoster_", "/Posters/t_shmoster_", ignoreCase = true)
            if (thumbnailUrl != portraitUrl) {
                val thumbnailResult = chain.proceed(originalRequest.newBuilder().data(thumbnailUrl).build())
                if (thumbnailResult is SuccessResult) return thumbnailResult
            }
        }
        return chain.proceed(originalRequest)
    }
}
