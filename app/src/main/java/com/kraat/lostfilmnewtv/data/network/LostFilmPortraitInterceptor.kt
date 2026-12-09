package com.kraat.lostfilmnewtv.data.network

import coil.intercept.Interceptor
import coil.request.ImageResult
import coil.request.SuccessResult
import com.kraat.lostfilmnewtv.data.parser.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.parser.lostFilmPortraitUrl

internal const val PREFER_SERIES_PORTRAIT = "lostfilm.preferSeriesPortrait"
internal const val EPISODE_POSTER_SEASON = "lostfilm.episodePosterSeason"

internal class LostFilmPortraitInterceptor(
    private val baseUrl: () -> String = { LostFilmBaseUrl.DEFAULT },
) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val originalRequest = chain.request
        val preferSeriesPortrait =
            originalRequest.parameters.value<Boolean>(PREFER_SERIES_PORTRAIT) == true
        val episodeSeason = originalRequest.parameters.value<Int>(EPISODE_POSTER_SEASON)
        val portraitUrl = (originalRequest.data as? String)
            ?.let {
                lostFilmPortraitUrl(
                    it,
                    baseUrl(),
                    preferSeriesPortrait = preferSeriesPortrait,
                    episodeSeason = episodeSeason,
                )
            }
            ?: return chain.proceed(originalRequest)

        val portraitRequest = originalRequest.newBuilder().data(portraitUrl).build()
        val result = chain.proceed(portraitRequest)
        if (result is SuccessResult) return result

        if (preferSeriesPortrait || episodeSeason != null) {
            val thumbnailUrl = portraitUrl.replace(
                "/Posters/shmoster_",
                "/Posters/t_shmoster_",
                ignoreCase = true,
            )
            if (thumbnailUrl != portraitUrl) {
                val thumbnailResult = chain.proceed(
                    originalRequest.newBuilder().data(thumbnailUrl).build(),
                )
                if (thumbnailResult is SuccessResult) return thumbnailResult
            }
        }
        return chain.proceed(originalRequest)
    }
}
