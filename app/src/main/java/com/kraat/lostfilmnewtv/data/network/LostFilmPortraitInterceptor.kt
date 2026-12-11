package com.kraat.lostfilmnewtv.data.network

import coil3.Extras
import coil3.getExtra
import coil3.intercept.Interceptor
import coil3.request.ImageResult
import coil3.request.SuccessResult
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.parser.lostFilmPortraitUrl

internal val PREFER_SERIES_PORTRAIT = Extras.Key(false)
internal val EPISODE_POSTER_SEASON = Extras.Key(0)

internal class LostFilmPortraitInterceptor(
    private val baseUrl: () -> String = { LostFilmBaseUrl.DEFAULT },
) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val originalRequest = chain.request
        val preferSeriesPortrait = originalRequest.getExtra(PREFER_SERIES_PORTRAIT)
        val episodeSeason = originalRequest.getExtra(EPISODE_POSTER_SEASON).takeIf { it != 0 }
        val portraitUrl = (originalRequest.data as? String)
            ?.let {
                lostFilmPortraitUrl(
                    it,
                    baseUrl(),
                    preferSeriesPortrait = preferSeriesPortrait,
                    episodeSeason = episodeSeason,
                )
            }
            ?: return chain.proceed()

        val portraitRequest = originalRequest.newBuilder().data(portraitUrl).build()
        val result = chain.withRequest(portraitRequest).proceed()
        if (result is SuccessResult) return result

        if (preferSeriesPortrait || episodeSeason != null) {
            val thumbnailUrl = portraitUrl.replace(
                "/Posters/shmoster_",
                "/Posters/t_shmoster_",
                ignoreCase = true,
            )
            if (thumbnailUrl != portraitUrl) {
                val thumbnailResult = chain.withRequest(
                    originalRequest.newBuilder().data(thumbnailUrl).build(),
                ).proceed()
                if (thumbnailResult is SuccessResult) return thumbnailResult
            }
        }
        return chain.proceed()
    }
}
