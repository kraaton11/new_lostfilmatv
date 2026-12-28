package com.kraat.lostfilmnewtv.data.repository

import android.util.Log
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.FavoriteMetadata
import com.kraat.lostfilmnewtv.data.model.FavoriteMutationResult
import com.kraat.lostfilmnewtv.data.model.FavoriteToggleNetworkResult
import com.kraat.lostfilmnewtv.data.network.LostFilmHttpClient
import com.kraat.lostfilmnewtv.data.parser.LostFilmDetailsParser
import com.kraat.lostfilmnewtv.data.parser.resolveUrl
import java.io.IOException
import kotlin.coroutines.coroutineContext

private const val TAG = "FavoriteMutation"

internal class FavoriteMutation(
    private val strings: AppStrings,
    private val httpClient: LostFilmHttpClient,
    private val detailsParser: LostFilmDetailsParser,
    private val hasAuthenticatedSession: suspend () -> Boolean,
    private val mirror: LostFilmBaseUrl,
    private val confirm: suspend (String, FavoriteMetadata) -> Boolean,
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

        val account = checkNotNull(coroutineContext[AccountRead])
        val normalizedDetailsUrl = resolveUrl(detailsUrl, mirror.get())
        return try {
            val favoritePage = fetchFavoriteMetadataPage(normalizedDetailsUrl, account)
                ?: return FavoriteMutationResult.Error(
                    strings[R.string.details_favorite_update_failed],
                )
            if (!account.current) return FavoriteMutationResult.RequiresLogin
            val favoriteMetadata = favoritePage.metadata

            if (favoriteMetadata.isFavorite == targetFavorite) {
                return if (confirm(normalizedDetailsUrl, favoriteMetadata)) {
                    FavoriteMutationResult.NoOp
                } else {
                    FavoriteMutationResult.RequiresLogin
                }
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
                    if (!account.current) {
                        return FavoriteMutationResult.RequiresLogin
                    }
                    refreshedState(favoritePage)
                }
            }
            if (effectiveFavoriteState != targetFavorite) {
                FavoriteMutationResult.Error(strings[R.string.details_favorite_update_failed])
            } else if (confirm(
                    normalizedDetailsUrl,
                    favoriteMetadata.copy(isFavorite = targetFavorite),
                )
            ) {
                FavoriteMutationResult.Updated
            } else {
                FavoriteMutationResult.RequiresLogin
            }
        } catch (e: IOException) {
            Log.w(TAG, "Failed to toggle favorite", e)
            FavoriteMutationResult.Error(strings[R.string.details_favorite_update_failed])
        }
    }

    private suspend fun refreshedState(page: FavoriteMetadataPage): Boolean? {
        val html = httpClient.fetchDetails(page.url)
        return detailsParser.parseFavoriteMetadata(html)?.takeIf {
            it.targetKind == page.metadata.targetKind && it.targetId == page.metadata.targetId
        }?.isFavorite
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

    private suspend fun fetchFavoriteMetadataPage(
        detailsUrl: String,
        account: AccountRead,
    ): FavoriteMetadataPage? {
        var lastException: IOException? = null
        val candidates = listOf(favoriteMetadataPageUrl(detailsUrl), detailsUrl).distinct()
        val result = candidates.firstNotNullOfOrNull { candidateUrl ->
            if (!account.current) return null
            try {
                val html = httpClient.fetchDetails(candidateUrl)
                val metadata =
                    detailsParser.parseFavoriteMetadata(html) ?: return@firstNotNullOfOrNull null
                FavoriteMetadataPage(candidateUrl, html, metadata)
            } catch (exception: IOException) {
                lastException = exception
                null
            }
        }
        if (result == null) lastException?.let { throw it }
        return result
    }
}
