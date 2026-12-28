package com.kraat.lostfilmnewtv.data.repository

import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.LostFilmSearchItem
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ScheduleMonth
import com.kraat.lostfilmnewtv.data.model.SeriesGuide
import com.kraat.lostfilmnewtv.data.model.SeriesOverview
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.model.WatchHistoryEntry
import com.kraat.lostfilmnewtv.data.model.WatchHistoryFilter
import kotlinx.coroutines.flow.Flow

sealed interface DetailsResult {
    data class Success(
        val details: ReleaseDetails,
        val isStale: Boolean,
        val watchedOnOpen: Boolean? = null,
    ) : DetailsResult

    data class Error(val detailsUrl: String, val message: String) : DetailsResult
}

sealed interface SeriesGuideResult {
    data class Success(val guide: SeriesGuide) : SeriesGuideResult

    data class Error(val message: String) : SeriesGuideResult
}

sealed interface SeriesOverviewResult {
    data class Success(val overview: SeriesOverview) : SeriesOverviewResult

    data class Error(val message: String) : SeriesOverviewResult
}

sealed interface SearchResultsResult {
    data class Success(val query: String, val items: List<LostFilmSearchItem>) :
        SearchResultsResult

    data class Error(val query: String, val message: String) : SearchResultsResult
}

sealed interface ScheduleResult {
    data class Success(val schedule: ScheduleMonth) : ScheduleResult

    data class Error(val message: String) : ScheduleResult
}

interface LostFilmRepository {
    suspend fun clearCache()

    suspend fun loadPage(pageNumber: Int): PageState

    /**
     * Возвращает кэш из Room, если он есть, затем обновляет устаревшую страницу.
     * Каждая эмиссия [PageState.Content] содержит полный список до запрошенной страницы.
     */
    fun observePage(pageNumber: Int = 1): Flow<PageState>

    suspend fun loadMovies(pageNumber: Int = 1, sort: CatalogSort = CatalogSort.Added): PageState

    suspend fun loadSeriesCatalog(
        pageNumber: Int = 1,
        sort: CatalogSort = CatalogSort.Added,
        status: SeriesStatus = SeriesStatus.All,
    ): PageState

    suspend fun loadDetails(detailsUrl: String): DetailsResult

    suspend fun loadDetailsPreview(detailsUrl: String): DetailsResult

    suspend fun openDetailsPreview(detailsUrl: String): DetailsResult =
        loadDetailsPreview(detailsUrl)

    suspend fun refreshOpenDetails(detailsUrl: String): DetailsResult.Success? =
        refreshStaleDetails(detailsUrl)?.let { DetailsResult.Success(it, isStale = false) }

    suspend fun refreshStaleDetails(detailsUrl: String): ReleaseDetails? = null

    suspend fun loadMovieDetailsPreview(detailsUrl: String): DetailsResult

    suspend fun loadFeedPreview(detailsUrl: String): ReleaseDetails?

    suspend fun refreshPlayback(details: ReleaseDetails): ReleaseDetails

    suspend fun refreshDetailsMetadata(details: ReleaseDetails): ReleaseDetails

    suspend fun loadSeriesGuide(detailsUrl: String): SeriesGuideResult

    /** Серия для открытия сериала из каталога: первая непросмотренная, иначе последняя. */
    suspend fun resolveSeriesEntryUrl(seriesUrl: String): String?

    suspend fun loadSeriesOverview(detailsUrl: String): SeriesOverviewResult

    suspend fun search(query: String): SearchResultsResult

    suspend fun loadSchedule(favoritesOnly: Boolean = false): ScheduleResult

    suspend fun loadWatchHistory(filter: WatchHistoryFilter): List<WatchHistoryEntry>

    /**
     * Все подтверждённые изменения отметок просмотра за время жизни репозитория.
     * Эмиссии не replay'ятся новым подписчикам с нуля, кроме последнего значения,
     * поэтому экраны должны накладывать события на уже загруженное состояние.
     */
    fun observeEpisodeWatchedChanges(): Flow<EpisodeWatchedChange>

    suspend fun loadWatchedState(detailsUrl: String): Boolean?

    suspend fun setEpisodeWatched(
        detailsUrl: String,
        playEpisodeId: String,
        targetWatched: Boolean,
    ): Boolean?
}
