package com.kraat.lostfilmnewtv.data.model

enum class FavoriteTargetKind {
    SERIES,
    MOVIE,
}

data class FavoriteMetadata(
    val targetId: Int,
    val targetKind: FavoriteTargetKind,
    val isFavorite: Boolean?,
)

sealed interface FavoriteToggleNetworkResult {
    data object ToggledOn : FavoriteToggleNetworkResult
    data object ToggledOff : FavoriteToggleNetworkResult
    data object Unknown : FavoriteToggleNetworkResult
}

sealed interface FavoriteMutationResult {
    data object Updated : FavoriteMutationResult
    data object NoOp : FavoriteMutationResult
    data object RequiresLogin : FavoriteMutationResult
    data class Error(val message: String) : FavoriteMutationResult
}

private val favoriteSeriesSlugRegex = Regex("""/series/([^/]+)""")

internal fun favoriteSeriesSlug(detailsUrl: String): String? =
    favoriteSeriesSlugRegex.find(detailsUrl)?.groupValues?.getOrNull(1)

// The fetch timestamp affects cache retention but does not change a card.
internal fun List<ReleaseSummary>.sameFavoriteCards(other: List<ReleaseSummary>): Boolean =
    this === other ||
        (
            size == other.size &&
                indices.all { index ->
                    val item = this[index]
                    val next = other[index]
                    item == next ||
                        (
                            item.detailsUrl == next.detailsUrl &&
                                item.fetchedAt != next.fetchedAt &&
                                item.copy(fetchedAt = next.fetchedAt) == next
                            )
                }
            )

enum class ReleaseWatchFilter(private val watched: Boolean?) {
    All(null),
    Unwatched(false),
    Watched(true),
    Favorites(null),
    ;

    internal fun matches(item: ReleaseSummary): Boolean =
        watched == null || item.isWatched == watched

    fun apply(items: List<ReleaseSummary>): List<ReleaseSummary> =
        if (watched == null) items else items.filter(::matches)
}

sealed interface FavoriteReleasesResult {
    data class Success(
        val items: List<ReleaseSummary>,
        val pageNumber: Int = 1,
        val hasNextPage: Boolean = false,
        val favoriteSeriesCount: Int? = null,
    ) : FavoriteReleasesResult

    /**
     * Cached or batched results while favorite series are being refreshed.
     * Includes the items loaded so far. The complete page arrives with [Success].
     */
    data class Partial(val items: List<ReleaseSummary>, val favoriteSeriesCount: Int) :
        FavoriteReleasesResult

    data class Unavailable(val message: String? = null, val requiresLogin: Boolean = false) :
        FavoriteReleasesResult
}
