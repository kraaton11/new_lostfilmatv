package com.kraat.lostfilmnewtv.ui.home

import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.FavoriteMutationResult
import com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.model.WatchHistoryEntry
import com.kraat.lostfilmnewtv.data.model.WatchHistoryFilter
import com.kraat.lostfilmnewtv.data.repository.DetailsResult
import com.kraat.lostfilmnewtv.data.repository.EpisodeWatchedChange
import com.kraat.lostfilmnewtv.data.repository.RepositoryFake
import com.kraat.lostfilmnewtv.data.repository.ScheduleResult
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flow

internal class FakeHomeLostFilmRepository(
    private val pageResults: Map<Int, PageState> = emptyMap(),
    val movieResults: MutableMap<Int, PageState> = mutableMapOf(
        1 to
            PageState.Content(
                pageNumber = 1,
                items = emptyList(),
                hasNextPage = false,
                isStale = false,
            ),
    ),
    private val favoriteReleaseResults: MutableList<FavoriteReleasesResult> = mutableListOf(
        FavoriteReleasesResult.Unavailable(),
    ),
    /**
     * Кастомные flow для [observePage] (для тестов stale-while-revalidate).
     * Если для pageNumber нет записи, [observePage] возвращает однократный
     * вызов [loadPage] (как default-метод интерфейса).
     */
    val observePageFlows: Map<Int, Flow<PageState>> = emptyMap(),
    /**
     * Список эмиссий для [observePage] (для простых тестов с фиксированной
     * последовательностью cache → fresh). Удобнее [observePageFlows] когда не нужен
     * контроль тайминга между эмиссиями.
     */
    val observePageEmissions: Map<Int, List<PageState>> = emptyMap(),
    val seriesResults: MutableMap<Int, PageState> = mutableMapOf(),
    private val favoriteSeriesPaths: Set<String>? = null,
    private val favoritePathsGate: CompletableDeferred<Unit>? = null,
) : RepositoryFake() {
    override suspend fun loadFavoriteSeriesPaths(): Set<String>? {
        favoritePathsGate?.await()
        return favoriteSeriesPaths
    }

    val historyRequests = CopyOnWriteArrayList<WatchHistoryFilter>()
    val scheduleRequests = mutableListOf<Boolean>()

    override suspend fun loadWatchHistory(filter: WatchHistoryFilter): List<WatchHistoryEntry> {
        historyRequests += filter
        return emptyList()
    }

    override suspend fun loadSchedule(favoritesOnly: Boolean): ScheduleResult {
        scheduleRequests += favoritesOnly
        return ScheduleResult.Error("not needed")
    }

    val watchedChanges = MutableSharedFlow<EpisodeWatchedChange>(replay = 1)

    override fun observeEpisodeWatchedChanges(): Flow<EpisodeWatchedChange> = watchedChanges

    val pageRequests = mutableListOf<Int>()
    val movieRequests = mutableListOf<Int>()
    val movieSorts = mutableListOf<CatalogSort>()
    val seriesRequests = mutableListOf<Pair<Int, CatalogSort>>()
    val seriesStatuses = mutableListOf<SeriesStatus>()
    val favoriteReleaseRequests = mutableListOf<Int>()
    var favoriteReleaseCalls = 0
    val observePageCalls = mutableListOf<Int>()

    var seriesEntryUrl: String? = null

    override suspend fun resolveSeriesEntryUrl(seriesUrl: String): String? = seriesEntryUrl

    override suspend fun loadPage(pageNumber: Int): PageState {
        pageRequests += pageNumber
        return checkNotNull(pageResults[pageNumber]) {
            "Missing fake result for page $pageNumber"
        }
    }

    override fun observePage(pageNumber: Int): Flow<PageState> {
        observePageCalls += pageNumber
        return observePageFlows[pageNumber]
            ?: observePageEmissions[pageNumber]?.asFlow()
            // Fallback: однократный вызов loadPage, имитируя default-метод интерфейса.
            ?: flow { emit(loadPage(pageNumber)) }
    }

    override suspend fun loadMovies(pageNumber: Int, sort: CatalogSort): PageState {
        movieRequests += pageNumber
        movieSorts += sort
        return checkNotNull(movieResults[pageNumber]) {
            "Missing fake movie result for page $pageNumber"
        }
    }

    override suspend fun loadSeriesCatalog(
        pageNumber: Int,
        sort: CatalogSort,
        status: SeriesStatus,
    ): PageState {
        seriesRequests += pageNumber to sort
        seriesStatuses += status
        return seriesResults[pageNumber]
            ?: PageState.Error(pageNumber, "Каталог сериалов недоступен")
    }

    override suspend fun loadDetails(detailsUrl: String): DetailsResult = DetailsResult.Success(
        details = ReleaseDetails(
            detailsUrl = detailsUrl,
            kind = ReleaseKind.MOVIE,
            titleRu = "stub",
            seasonNumber = null,
            episodeNumber = null,
            releaseDateRu = "14 марта 2026",
            posterUrl = "",
            fetchedAt = 0L,
        ),
        isStale = false,
    )

    override suspend fun loadSeriesGuide(
        detailsUrl: String,
    ): com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult =
        com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult.Error("not needed")

    override suspend fun loadWatchedState(detailsUrl: String): Boolean? = null

    override suspend fun setEpisodeWatched(
        detailsUrl: String,
        playEpisodeId: String,
        targetWatched: Boolean,
    ): Boolean? = targetWatched

    override suspend fun setFavorite(
        detailsUrl: String,
        targetFavorite: Boolean,
    ): FavoriteMutationResult = FavoriteMutationResult.RequiresLogin

    override fun observeFavoriteReleases(
        pageNumber: Int,
        filter: ReleaseWatchFilter,
    ): Flow<FavoriteReleasesResult> {
        favoriteReleaseCalls += 1
        favoriteReleaseRequests += pageNumber
        return flow {
            emit(
                favoriteReleaseResults.removeFirstOrNull() ?: FavoriteReleasesResult.Unavailable(),
            )
        }
    }

    override suspend fun invalidateCache() = Unit
}
