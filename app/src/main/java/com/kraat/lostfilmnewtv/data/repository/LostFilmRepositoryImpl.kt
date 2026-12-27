package com.kraat.lostfilmnewtv.data.repository

import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.db.ReleaseDao
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.model.WatchHistoryEntry
import com.kraat.lostfilmnewtv.data.model.WatchHistoryFilter
import com.kraat.lostfilmnewtv.data.network.LostFilmHttpClient
import com.kraat.lostfilmnewtv.data.parser.LostFilmDetailsParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmHistoryParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmListParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmScheduleParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmSearchParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmSeasonEpisodesParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmSeriesCatalogParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmSeriesOverviewParser
import dagger.Lazy
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal const val RETENTION_WINDOW_MS = 7 * 24 * 60 * 60 * 1000L

private const val CLEANUP_INTERVAL_MS = 6 * 60 * 60 * 1000L

class LostFilmRepositoryImpl(
    private val strings: AppStrings,
    private val httpClient: LostFilmHttpClient,
    private val anonymousHttpClient: LostFilmHttpClient = httpClient,
    private val releaseDao: ReleaseDao,
    listParser: LostFilmListParser,
    detailsParser: LostFilmDetailsParser,
    private val mirror: LostFilmBaseUrl,
    seasonEpisodesParser: LostFilmSeasonEpisodesParser = LostFilmSeasonEpisodesParser(mirror::get),
    searchParser: LostFilmSearchParser = LostFilmSearchParser(mirror::get),
    scheduleParser: LostFilmScheduleParser = LostFilmScheduleParser(mirror::get),
    seriesCatalogParser: LostFilmSeriesCatalogParser = LostFilmSeriesCatalogParser(mirror::get),
    seriesOverviewParser: LostFilmSeriesOverviewParser = LostFilmSeriesOverviewParser(mirror::get),
    private val favoritesRepository: Lazy<FavoritesRepository>,
    private val hasAuthenticatedSession: suspend () -> Boolean,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : LostFilmRepository {
    @Volatile
    private var seriesEntries = SeriesEntryCache(clock)

    private val cleanupMutex = Mutex()
    private var lastCleanupAt = 0L
    private val episodeWatchStore = EpisodeWatchStore(
        httpClient,
        releaseDao,
        detailsParser,
        favoritesRepository,
        hasAuthenticatedSession,
        mirror,
    )

    private suspend fun readContext(): ReadContext = ReadContext(
        mirror.selection,
        favoritesRepository.get().readRevision(),
        hasAuthenticatedSession(),
    )

    private val feedLoader = ReleaseFeedLoader(
        strings,
        httpClient, anonymousHttpClient, releaseDao, listParser, mirror, seasonEpisodesParser,
        seriesCatalogParser, clock, ::cleanupExpiredDataIfNeeded, ::readContext,
    )
    private val detailsLoader = ReleaseDetailsLoader(
        strings,
        ReleaseDetailsLoader.Source(httpClient, mirror, hasAuthenticatedSession, ::readContext),
        releaseDao,
        detailsParser,
        clock,
        ::cleanupExpiredDataIfNeeded,
    )
    private val guideLoader = SeriesGuideLoader(
        httpClient,
        anonymousHttpClient,
        mirror,
        seasonEpisodesParser,
        seriesOverviewParser,
        hasAuthenticatedSession,
        ::readContext,
    )
    private val searchLoader = LostFilmSearch(strings, anonymousHttpClient, searchParser)
    private val scheduleLoader =
        ScheduleLoader(
            strings,
            httpClient,
            anonymousHttpClient,
            scheduleParser,
            hasAuthenticatedSession,
        )

    override suspend fun clearCache() {
        seriesEntries = SeriesEntryCache(clock)
        anonymousHttpClient.clearCache()
        cleanupMutex.withLock {
            releaseDao.clearReleaseCache()
            detailsLoader.clearCache()
            episodeWatchStore.clear()
        }
        favoritesRepository.get().invalidateCache()
    }

    override suspend fun loadPage(pageNumber: Int): PageState = feedLoader.loadPage(pageNumber)

    override fun observePage(pageNumber: Int): Flow<PageState> = feedLoader.observePage(pageNumber)

    override suspend fun loadMovies(pageNumber: Int, sort: CatalogSort): PageState =
        feedLoader.loadMovies(pageNumber, sort)

    override suspend fun loadSeriesCatalog(
        pageNumber: Int,
        sort: CatalogSort,
        status: SeriesStatus,
    ): PageState = feedLoader.loadSeriesCatalog(pageNumber, sort, status)

    override suspend fun loadDetails(detailsUrl: String): DetailsResult =
        detailsLoader.loadDetails(detailsUrl)

    override suspend fun loadDetailsPreview(detailsUrl: String): DetailsResult =
        detailsLoader.loadDetailsPreview(detailsUrl)

    override suspend fun refreshStaleDetails(detailsUrl: String): ReleaseDetails? =
        detailsLoader.refreshStaleDetails(detailsUrl)

    override suspend fun loadMovieDetailsPreview(detailsUrl: String): DetailsResult =
        detailsLoader.loadMovieDetailsPreview(detailsUrl)

    override suspend fun loadFeedPreview(detailsUrl: String): ReleaseDetails? =
        detailsLoader.loadFeedPreview(detailsUrl)

    override suspend fun refreshPlayback(details: ReleaseDetails): ReleaseDetails =
        detailsLoader.refreshPlayback(details)

    override suspend fun refreshDetailsMetadata(details: ReleaseDetails): ReleaseDetails =
        detailsLoader.refreshDetailsMetadata(details)

    override suspend fun loadSeriesGuide(detailsUrl: String): SeriesGuideResult =
        guideLoader.loadSeriesGuide(detailsUrl, strings)

    override suspend fun resolveSeriesEntryUrl(seriesUrl: String): String? {
        val root = seriesRootUrl(seriesUrl, mirror) ?: return null
        val context = readContext()
        val key = SeriesEntryCache.Key(
            root,
            context.revision,
            context.authenticated,
            context.selection.revision,
        )
        return seriesEntries.resolve(key) { guideLoader.resolveEntryEpisodeUrl(root, strings) }
    }

    override suspend fun loadSeriesOverview(detailsUrl: String): SeriesOverviewResult =
        guideLoader.loadSeriesOverview(detailsUrl, strings)

    override suspend fun search(query: String): SearchResultsResult = searchLoader.search(query)

    override suspend fun loadSchedule(favoritesOnly: Boolean): ScheduleResult =
        scheduleLoader.loadSchedule(favoritesOnly)

    override suspend fun loadWatchHistory(filter: WatchHistoryFilter): List<WatchHistoryEntry> {
        if (!hasAuthenticatedSession()) {
            throw IOException(
                strings[R.string.history_login],
            )
        }
        val path = if (filter ==
            WatchHistoryFilter.All
        ) {
            "/my/order_2"
        } else {
            "/my/order_2/type_${filter.type}"
        }
        val html = httpClient.fetchAccountPage(path)
        return withContext(Dispatchers.Default) {
            LostFilmHistoryParser(mirror::get).parse(html)
                ?: throw IOException("LostFilm history list missing")
        }
    }

    override fun observeEpisodeWatchedChanges(): Flow<EpisodeWatchedChange> =
        episodeWatchStore.observeWatchedChanges()

    override suspend fun loadWatchedState(detailsUrl: String): Boolean? =
        episodeWatchStore.loadWatchedState(detailsUrl)

    override suspend fun setEpisodeWatched(
        detailsUrl: String,
        playEpisodeId: String,
        targetWatched: Boolean,
    ): Boolean? {
        val result = episodeWatchStore.setEpisodeWatched(detailsUrl, playEpisodeId, targetWatched)
        if (result != null) seriesEntries = SeriesEntryCache(clock)
        return result
    }

    private suspend fun cleanupExpiredDataIfNeeded() {
        val now = clock()
        if (now - lastCleanupAt < CLEANUP_INTERVAL_MS) {
            return
        }

        cleanupMutex.withLock {
            val lockedNow = clock()
            if (lockedNow - lastCleanupAt < CLEANUP_INTERVAL_MS) {
                return
            }
            val threshold = lockedNow - RETENTION_WINDOW_MS
            releaseDao.deleteExpiredData(threshold)
            lastCleanupAt = lockedNow
        }
    }
}
