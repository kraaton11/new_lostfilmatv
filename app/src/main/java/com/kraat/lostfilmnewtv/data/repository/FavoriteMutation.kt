package com.kraat.lostfilmnewtv.data.repository

import android.util.Log
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.db.ReleaseDao
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.FavoriteMetadata
import com.kraat.lostfilmnewtv.data.model.FavoriteMutationResult
import com.kraat.lostfilmnewtv.data.model.FavoriteToggleNetworkResult
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.network.LostFilmHttpClient
import com.kraat.lostfilmnewtv.data.parser.LostFilmDetailsParser
import com.kraat.lostfilmnewtv.data.parser.resolveUrl
import com.kraat.lostfilmnewtv.data.parser.toEntity
import java.io.IOException

private const val TAG = "FavoriteMutation"

internal class FavoriteMutation(
    private val strings: AppStrings,
    private val httpClient: LostFilmHttpClient,
    private val releaseDao: ReleaseDao,
    private val detailsParser: LostFilmDetailsParser,
    private val hasAuthenticatedSession: suspend () -> Boolean,
    private val mirror: LostFilmBaseUrl,
) {
    private fun seriesFavoritePageRegex() =
        Regex("""${Regex.escape(mirror.get())}/series/([^/]+)/season_\d+/episode_\d+/?""")

    private data class FavoriteMetadataPage(
        val url: String,
        val html: String,
        val metadata: FavoriteMetadata,
    )

    suspend fun setFavorite(detailsUrl: String, targetFavorite: Boolean): FavoriteMutationResult {
        if (!hasAuthenticatedSession()) {
            return FavoriteMutationResult.RequiresLogin
        }

        val normalizedDetailsUrl = resolveUrl(detailsUrl, mirror.get())
        return try {
            val favoritePage = fetchFavoriteMetadataPage(normalizedDetailsUrl)
                ?: return FavoriteMutationResult.Error(
                    strings[R.string.details_favorite_update_failed],
                )
            val favoriteMetadata = favoritePage.metadata
            persistFavoriteMetadata(normalizedDetailsUrl, favoriteMetadata)

            if (favoriteMetadata.isFavorite == targetFavorite) {
                return FavoriteMutationResult.NoOp
            }

            val ajaxSessionToken = detailsParser.parseAjaxSessionToken(favoritePage.html)
                ?: return FavoriteMutationResult.Error(
                    strings[R.string.details_sign_in_required_short],
                )
            val toggleResult = httpClient.toggleFavorite(
                refererUrl = favoritePage.url,
                favoriteTargetId = favoriteMetadata.targetId,
                ajaxSessionToken = ajaxSessionToken,
            )

            val effectiveFavoriteState = when (toggleResult) {
                FavoriteToggleNetworkResult.ToggledOn -> true
                FavoriteToggleNetworkResult.ToggledOff -> false
                FavoriteToggleNetworkResult.Unknown -> {
                    val refreshedHtml = httpClient.fetchDetails(favoritePage.url)
                    detailsParser.parseFavoriteMetadata(refreshedHtml)?.isFavorite
                }
            }
            effectiveFavoriteState?.let { state ->
                persistFavoriteMetadata(
                    normalizedDetailsUrl,
                    favoriteMetadata.copy(isFavorite = state),
                )
            }

            if (effectiveFavoriteState == targetFavorite) {
                FavoriteMutationResult.Updated
            } else {
                FavoriteMutationResult.Error(strings[R.string.details_favorite_update_failed])
            }
        } catch (e: IOException) {
            Log.w(TAG, "Failed to toggle favorite", e)
            FavoriteMutationResult.Error(strings[R.string.details_favorite_update_failed])
        }
    }

    private suspend fun persistFavoriteMetadata(
        detailsUrl: String,
        favoriteMetadata: FavoriteMetadata,
    ) {
        val cachedDetails = releaseDao.getReleaseDetails(detailsUrl)?.toModel() ?: return
        releaseDao.upsertDetails(
            cachedDetails.withFavoriteMetadata(favoriteMetadata).toEntity(),
        )
    }

    private fun favoriteMetadataPageUrl(detailsUrl: String): String {
        val normalizedDetailsUrl = resolveUrl(detailsUrl, mirror.get())
        val seriesMatch = seriesFavoritePageRegex().matchEntire(normalizedDetailsUrl)
        return if (seriesMatch != null) {
            "${mirror.get()}/series/${seriesMatch.groupValues[1]}/"
        } else {
            normalizedDetailsUrl
        }
    }

    private suspend fun fetchFavoriteMetadataPage(detailsUrl: String): FavoriteMetadataPage? {
        var lastException: IOException? = null
        for (candidateUrl in listOf(favoriteMetadataPageUrl(detailsUrl), detailsUrl).distinct()) {
            try {
                val html = httpClient.fetchDetails(candidateUrl)
                val metadata = detailsParser.parseFavoriteMetadata(html) ?: continue
                return FavoriteMetadataPage(
                    url = candidateUrl,
                    html = html,
                    metadata = metadata,
                )
            } catch (exception: IOException) {
                lastException = exception
            }
        }
        lastException?.let { throw it }
        return null
    }

    private fun ReleaseDetails.withFavoriteMetadata(
        favoriteMetadata: FavoriteMetadata,
    ): ReleaseDetails = copy(
        favoriteTargetId = favoriteMetadata.targetId,
        favoriteTargetKind = favoriteMetadata.targetKind,
        isFavorite = favoriteMetadata.isFavorite,
    )
}
