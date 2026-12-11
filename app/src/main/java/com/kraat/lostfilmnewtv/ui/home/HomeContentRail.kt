package com.kraat.lostfilmnewtv.ui.home

import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary

const val HOME_RAIL_ALL_NEW = "all-new"
const val HOME_RAIL_FAVORITES = "favorites"
const val HOME_RAIL_MOVIES = "movies"
const val HOME_RAIL_SERIES = "series"

private const val HOME_ITEM_KEY_SEPARATOR = "::"

data class HomeContentRail(
    val id: String,
    @androidx.annotation.StringRes val titleRes: Int,
    val items: List<ReleaseSummary>,
)

fun homeItemKey(railId: String, detailsUrl: String): String =
    "$railId$HOME_ITEM_KEY_SEPARATOR$detailsUrl"

internal fun fallbackHomeRails(items: List<ReleaseSummary>): List<HomeContentRail> {
    if (items.isEmpty()) return emptyList()
    return listOf(
        HomeContentRail(
            id = HOME_RAIL_ALL_NEW,
            titleRes = R.string.home_new_releases,
            items = items,
        ),
    )
}

internal fun buildHomeRails(
    items: List<ReleaseSummary>,
    favoriteItems: List<ReleaseSummary>,
    movieItems: List<ReleaseSummary> = emptyList(),
    seriesItems: List<ReleaseSummary> = emptyList(),
    isFavoritesRailVisible: Boolean,
    isMoviesVisible: Boolean = true,
    isSeriesVisible: Boolean = true,
): List<HomeContentRail> {
    val rails = mutableListOf<HomeContentRail>()
    if (items.isNotEmpty()) {
        rails += HomeContentRail(
            id = HOME_RAIL_ALL_NEW,
            titleRes = R.string.home_new_releases,
            items = items,
        )
    }
    if (isFavoritesRailVisible && favoriteItems.isNotEmpty()) {
        rails += HomeContentRail(
            id = HOME_RAIL_FAVORITES,
            titleRes = R.string.watch_filter_favorites,
            items = favoriteItems,
        )
    }
    if (isMoviesVisible && movieItems.isNotEmpty()) {
        rails += HomeContentRail(
            id = HOME_RAIL_MOVIES,
            titleRes = R.string.home_movies,
            items = movieItems,
        )
    }
    if (isSeriesVisible && seriesItems.isNotEmpty()) {
        rails += HomeContentRail(
            id = HOME_RAIL_SERIES,
            titleRes = R.string.settings_home_series_title,
            items = seriesItems,
        )
    }
    return rails
}

internal fun railIdFromItemKey(itemKey: String?): String? {
    if (itemKey.isNullOrBlank() || !itemKey.contains(HOME_ITEM_KEY_SEPARATOR)) return null
    return itemKey.substringBefore(HOME_ITEM_KEY_SEPARATOR)
}
