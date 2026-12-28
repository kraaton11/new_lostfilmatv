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
        val source = originalRequest.data as? String ?: return chain.proceed()
        val preferSeriesPortrait = originalRequest.getExtra(PREFER_SERIES_PORTRAIT)
        val episodeSeason = originalRequest.getExtra(EPISODE_POSTER_SEASON).takeIf { it != 0 }
        val mirror = baseUrl()
        val portraitUrl = lostFilmPortraitUrl(source, mirror, preferSeriesPortrait, episodeSeason)
            ?: return chain.proceed()

        suspend fun load(url: String): SuccessResult? {
            val request = originalRequest.newBuilder().data(url).build()
            return chain.withRequest(request).proceed() as? SuccessResult
        }

        load(portraitUrl)?.let { return it }
        if (preferSeriesPortrait || episodeSeason != null) {
            val firstSeasonUrl = if (preferSeriesPortrait) {
                lostFilmPortraitUrl(source, mirror, preferSeriesPortrait = true)
            } else {
                null
            }
            val thumbnailUrl = portraitUrl.replace(
                "/Posters/shmoster_",
                "/Posters/t_shmoster_",
                ignoreCase = true,
            )
            for (fallback in listOfNotNull(firstSeasonUrl, thumbnailUrl)) {
                if (fallback == portraitUrl || fallback == source) continue
                load(fallback)?.let { return it }
            }
        }
        return chain.proceed()
    }
}
