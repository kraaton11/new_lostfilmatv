package com.kraat.lostfilmnewtv.data.repository

import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.model.WatchHistoryEntry
import com.kraat.lostfilmnewtv.data.model.WatchHistoryFilter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow

internal abstract class RepositoryFake :
    LostFilmRepository,
    FavoritesRepository {
    override suspend fun clearCache() = Unit

    override fun observePage(pageNumber: Int): Flow<PageState> = flow { emit(loadPage(pageNumber)) }

    override suspend fun loadMovies(pageNumber: Int, sort: CatalogSort): PageState =
        error("Unexpected loadMovies call")

    override suspend fun loadSeriesCatalog(
        pageNumber: Int,
        sort: CatalogSort,
        status: SeriesStatus,
    ): PageState = error("Unexpected loadSeriesCatalog call")

    override suspend fun loadDetailsPreview(detailsUrl: String): DetailsResult =
        loadDetails(detailsUrl)

    override suspend fun loadMovieDetailsPreview(detailsUrl: String): DetailsResult =
        loadDetailsPreview(detailsUrl)

    override suspend fun loadFeedPreview(detailsUrl: String): ReleaseDetails? = null

    override suspend fun refreshPlayback(details: ReleaseDetails): ReleaseDetails = details

    override suspend fun refreshDetailsMetadata(details: ReleaseDetails): ReleaseDetails = details

    override suspend fun loadSeriesOverview(detailsUrl: String): SeriesOverviewResult =
        error("Unexpected loadSeriesOverview call")

    override suspend fun resolveSeriesEntryUrl(seriesUrl: String): String? = null

    override suspend fun search(query: String): SearchResultsResult =
        error("Unexpected search call")

    override suspend fun loadSchedule(favoritesOnly: Boolean): ScheduleResult =
        error("Unexpected loadSchedule call")

    override suspend fun loadWatchHistory(filter: WatchHistoryFilter): List<WatchHistoryEntry> =
        error("Unexpected loadWatchHistory call")

    override fun observeEpisodeWatchedChanges(): Flow<EpisodeWatchedChange> = emptyFlow()

    override val sessionRevision: Long = 0L

    override suspend fun loadFavoriteSeriesPaths(): Set<String>? = null

    override suspend fun changeSession(change: suspend () -> Unit) = change()
}
