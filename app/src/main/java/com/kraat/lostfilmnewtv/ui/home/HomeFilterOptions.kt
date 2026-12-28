package com.kraat.lostfilmnewtv.ui.home

import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.SeriesStatus

internal fun HomeFilters.groups(mode: HomeFeedMode?) = buildMap<Int, List<FilterOption>> {
    if (mode == null) {
        putAll(continueGroups())
        return@buildMap
    }
    val favorites = mode == HomeFeedMode.Favorites
    if (favorites) {
        put(
            R.string.home_card_menu_view,
            listOf(
                FilterOption(
                    R.string.settings_favorites_by_episodes,
                    !state.showFavoriteSeries,
                ) {
                    selectFavoriteSeries(false)
                },
                FilterOption(R.string.settings_favorites_by_series, state.showFavoriteSeries) {
                    selectFavoriteSeries(true)
                },
            ),
        )
    }
    if (mode == HomeFeedMode.AllNew || favorites && !state.showFavoriteSeries) {
        put(R.string.home_card_menu_filter, watchOptions(mode))
        return@buildMap
    }
    val data = state.modeData(mode)
    if (mode == HomeFeedMode.Series) {
        put(
            R.string.home_card_menu_status,
            SeriesStatus.entries.map {
                FilterOption(it.labelRes, it == data.seriesStatus) { selectSeriesStatus(it) }
            },
        )
    }
    put(
        R.string.home_card_menu_sort,
        state.sortOptions(mode).map {
            FilterOption(it.labelRes, it.sort == data.catalogSort) { selectSort(mode, it.sort) }
        },
    )
}

private fun HomeFilters.continueGroups() = buildMap {
    put(
        R.string.home_card_menu_filter,
        ContinueFilter.entries.map {
            FilterOption(it.label, it == continueFilter) { selectCategory(it) }
        },
    )
    if (continueFilter != ContinueFilter.Movies) {
        put(
            R.string.home_card_menu_view,
            listOf(
                FilterOption(R.string.resume_one, !allEpisodes) { selectAllEpisodes(false) },
                FilterOption(R.string.resume_all_episodes, allEpisodes) { selectAllEpisodes(true) },
            ),
        )
    }
}

private fun HomeFilters.watchOptions(mode: HomeFeedMode): List<FilterOption> {
    val favorites = mode == HomeFeedMode.Favorites
    val watch = if (favorites) state.favoriteReleaseFilter else state.newReleaseFilter
    return buildList {
        favoriteFilterOptions.forEach {
            add(
                FilterOption(it.labelRes, watch == it.filter) {
                    selectReleaseFilter(mode, it.filter)
                },
            )
        }
        if (favorites) {
            val latest = state.latestFavoriteEpisodesOnly
            add(
                FilterOption(R.string.home_favorites_latest_only, latest) {
                    selectLatestOnly(!latest)
                },
            )
        }
    }
}
