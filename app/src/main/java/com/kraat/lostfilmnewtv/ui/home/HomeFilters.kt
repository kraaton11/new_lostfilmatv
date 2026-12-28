package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter

/** Единый доступ к параметрам экрана без копирования состояния лент и локального прогресса. */
internal class HomeFilters(
    val state: HomeUiState,
    private val actions: HomeActions,
    continueFilter: MutableState<ContinueFilter>,
    allEpisodes: MutableState<Boolean>,
) {
    var continueFilter by continueFilter
        private set
    var allEpisodes by allEpisodes
        private set

    fun selectCategory(category: ContinueFilter) {
        if (category == continueFilter) return
        continueFilter = category
        actions.onContinueOptionsSelected(category, allEpisodes)
    }

    fun selectAllEpisodes(value: Boolean) {
        if (value == allEpisodes) return
        allEpisodes = value
        actions.onContinueOptionsSelected(continueFilter, value)
    }

    fun selectReleaseFilter(mode: HomeFeedMode, filter: ReleaseWatchFilter) =
        actions.onModeFilterSelected(mode, filter)

    fun selectSort(mode: HomeFeedMode, sort: CatalogSort) {
        if (state.modeData(mode).catalogSort != sort) actions.onModeSortSelected(mode, sort)
    }

    fun selectLatestOnly(latestOnly: Boolean) {
        if (state.latestFavoriteEpisodesOnly != latestOnly) {
            actions.onLatestFavoriteEpisodesSelected(latestOnly)
        }
    }

    fun selectFavoriteSeries(showSeries: Boolean) {
        if (state.showFavoriteSeries != showSeries) actions.onFavoriteSeriesSelected(showSeries)
    }

    val selectSeriesStatus = actions.onSeriesStatusSelected
}

internal class FilterOption(val label: Int, val selected: Boolean, val select: () -> Unit)
