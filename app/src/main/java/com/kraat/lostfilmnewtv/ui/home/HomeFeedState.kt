package com.kraat.lostfilmnewtv.ui.home

import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary

private val favoriteSeriesSlugRegex = Regex("""/series/([^/]+)""")

internal fun applyOptimisticFavoriteChange(
    currentFavoriteItems: List<ReleaseSummary>,
    allNewItems: List<ReleaseSummary>,
    detailsUrl: String,
    isFavorite: Boolean,
): List<ReleaseSummary> {
    val favoriteSeriesSlug = favoriteSeriesSlug(detailsUrl) ?: return currentFavoriteItems
    val favoriteItemsWithoutSeries = currentFavoriteItems.filterNot {
        favoriteSeriesSlug(it.detailsUrl) ==
            favoriteSeriesSlug
    }
    if (!isFavorite) return favoriteItemsWithoutSeries
    val matchingAllNewItem =
        allNewItems.firstOrNull { favoriteSeriesSlug(it.detailsUrl) == favoriteSeriesSlug }
            ?: return currentFavoriteItems
    val matchingAllNewIndex = allNewItems.indexOfFirst {
        it.detailsUrl ==
            matchingAllNewItem.detailsUrl
    }
    val insertIndex = favoriteItemsWithoutSeries.indexOfFirst { existing ->
        val idx = allNewItems.indexOfFirst { it.detailsUrl == existing.detailsUrl }
        idx == -1 || idx > matchingAllNewIndex
    }.let { if (it >= 0) it else favoriteItemsWithoutSeries.size }
    return favoriteItemsWithoutSeries.toMutableList().apply { add(insertIndex, matchingAllNewItem) }
}

internal fun List<ReleaseSummary>.updateWatched(
    detailsUrl: String,
    isWatched: Boolean,
): List<ReleaseSummary> = if (none { it.detailsUrl == detailsUrl }) {
    this
} else {
    map { if (it.detailsUrl == detailsUrl) it.copy(isWatched = isWatched) else it }
}

internal fun List<HomeContentRail>.matchesHomeRailInputs(state: HomeUiState): Boolean {
    var index = 0

    if (!matchesRail(index, HOME_RAIL_ALL_NEW, state.items)) return false
    if (state.items.isNotEmpty()) index += 1

    if (state.isFavoritesRailVisible) {
        if (!matchesRail(index, HOME_RAIL_FAVORITES, state.favoriteItems)) return false
        if (state.favoriteItems.isNotEmpty()) index += 1
    }

    if (state.isMoviesModeVisible) {
        if (!matchesRail(index, HOME_RAIL_MOVIES, state.movieItems)) return false
        if (state.movieItems.isNotEmpty()) index += 1
    }

    if (state.isSeriesModeVisible) {
        if (!matchesRail(index, HOME_RAIL_SERIES, state.seriesItems)) return false
        if (state.seriesItems.isNotEmpty()) index += 1
    }

    return index == size
}

private fun List<HomeContentRail>.matchesRail(
    index: Int,
    railId: String,
    items: List<ReleaseSummary>,
): Boolean {
    if (items.isEmpty()) return true
    val rail = getOrNull(index) ?: return false
    return rail.id == railId && rail.items === items
}

internal fun HomeModeContentState.updateItems(items: List<ReleaseSummary>): HomeModeContentState =
    if (this is HomeModeContentState.Content) HomeModeContentState.Content(items) else this

internal fun HomeModeContentState.optimisticallyUpdateFavoriteItems(
    items: List<ReleaseSummary>,
): HomeModeContentState {
    if (items.isNotEmpty()) return HomeModeContentState.Content(items)
    return when (this) {
        HomeModeContentState.Loading -> HomeModeContentState.Loading
        HomeModeContentState.Empty -> HomeModeContentState.Empty
        is HomeModeContentState.LoginRequired -> this
        is HomeModeContentState.Error -> this
        is HomeModeContentState.Content -> HomeModeContentState.Empty
    }
}

internal fun availableModes(
    isFavoritesVisible: Boolean,
    isMoviesVisible: Boolean,
    isSeriesVisible: Boolean,
): List<HomeFeedMode> = buildList {
    add(HomeFeedMode.AllNew)
    if (isFavoritesVisible) add(HomeFeedMode.Favorites)
    if (isMoviesVisible) add(HomeFeedMode.Movies)
    if (isSeriesVisible) add(HomeFeedMode.Series)
}

internal fun resolvedInitialMode(
    initialSelectedMode: HomeFeedMode,
    isFavoritesVisible: Boolean,
    isMoviesVisible: Boolean,
    isSeriesVisible: Boolean,
): HomeFeedMode = if (initialSelectedMode in availableModes(
        isFavoritesVisible = isFavoritesVisible,
        isMoviesVisible = isMoviesVisible,
        isSeriesVisible = isSeriesVisible,
    )
) {
    initialSelectedMode
} else {
    HomeFeedMode.AllNew
}

internal fun itemMode(state: HomeUiState, itemKey: String): HomeFeedMode =
    when (railIdFromItemKey(itemKey)) {
        HOME_RAIL_FAVORITES -> HomeFeedMode.Favorites
        HOME_RAIL_MOVIES -> HomeFeedMode.Movies
        HOME_RAIL_SERIES -> HomeFeedMode.Series
        HOME_RAIL_ALL_NEW -> HomeFeedMode.AllNew
        else -> state.selectedMode
    }

internal fun preferredDetailsUrl(itemKey: String?): String? {
    if (itemKey.isNullOrBlank()) return null
    return if (itemKey.contains("::")) itemKey.substringAfter("::", "") else itemKey
}

private fun favoriteSeriesSlug(detailsUrl: String): String? =
    favoriteSeriesSlugRegex.find(detailsUrl)?.groupValues?.getOrNull(1)

internal fun Map<HomeFeedMode, String>.withDefaultRememberedKeys(
    state: HomeUiState,
): Map<HomeFeedMode, String> {
    val current = toMutableMap()
    for (mode in HomeFeedMode.entries) {
        if (mode !in current) {
            state.modeData(mode).items.firstOrNull()?.detailsUrl?.let { current[mode] = it }
        }
    }
    return current
}

internal fun HomeModeData.applyCatalogPage(
    page: PageState,
    isPagingRequest: Boolean,
    allowLoginRequired: Boolean,
): HomeModeData = when (page) {
    is PageState.Content -> {
        val updatedItems = if (isPagingRequest) {
            (items + page.items).distinctBy { it.detailsUrl }
        } else {
            page.items
        }
        copy(
            items = updatedItems,
            contentState = if (updatedItems.isEmpty()) {
                HomeModeContentState.Empty
            } else {
                HomeModeContentState.Content(updatedItems)
            },
            isPaging = false,
            pagingErrorMessage = null,
            nextPage = page.pageNumber + 1,
            hasNextPage = page.hasNextPage,
        )
    }
    is PageState.Error -> if (isPagingRequest && items.isNotEmpty()) {
        copy(isPaging = false, pagingErrorMessage = page.message)
    } else {
        copy(
            items = emptyList(),
            isPaging = false,
            pagingErrorMessage = null,
            contentState = if (allowLoginRequired && page.loginRequired) {
                HomeModeContentState.LoginRequired(page.message)
            } else {
                HomeModeContentState.Error(page.message)
            },
        )
    }
}
