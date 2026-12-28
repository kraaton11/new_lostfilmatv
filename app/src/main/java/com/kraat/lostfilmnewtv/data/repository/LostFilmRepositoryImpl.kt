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
import kotlinx.coroutines.flow.flow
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
        httpClient,
        anonymousHttpClient,
        releaseDao,
        listParser,
        mirror,
        seasonEpisodesParser,
        seriesCatalogParser,
        clock,
        ::cleanupExpiredDataIfNeeded,
        ::readContext,
        favoritesRepository,
    )
    private val source = ReleaseDetailsLoader.Source(
        httpClient,
        mirror,
        hasAuthenticatedSession,
        ::readContext,
    )
    private val detailsLoader = ReleaseDetailsLoader(
        strings,
        source,
        releaseDao,
        detailsParser,
        clock,
        ::cleanupExpiredDataIfNeeded,
    )
    private val guideLoader = SeriesGuideLoader(
        source,
        anonymousHttpClient,
        seasonEpisodesParser,
        seriesOverviewParser,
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

    private val accountRevision: Long get() = favoritesRepository.get().sessionRevision

    override suspend fun loadPage(pageNumber: Int): PageState {
        val session = accountRevision
        val page = feedLoader.loadPage(pageNumber)
        if (session != accountRevision) {
            return PageState.Error(pageNumber, strings[R.string.new_releases_load_failed])
        }
        return page
    }

    override fun observePage(pageNumber: Int): Flow<PageState> = flow {
        val session = accountRevision
        feedLoader.observePage(pageNumber).collect { page ->
            if (session == accountRevision) emit(page)
        }
    }

    override suspend fun loadMovies(pageNumber: Int, sort: CatalogSort): PageState =
        feedLoader.loadMovies(pageNumber, sort)

    override suspend fun loadSeriesCatalog(
        pageNumber: Int,
        sort: CatalogSort,
        status: SeriesStatus,
    ): PageState {
        val session = accountRevision
        val page = feedLoader.loadSeriesCatalog(pageNumber, sort, status)
        if (status == SeriesStatus.Favorites && session != accountRevision) {
            return PageState.Error(pageNumber, strings[R.string.series_catalog_load_failed])
        }
        return page
    }

    private suspend fun <T> readCard(
        load: suspend (Long) -> T,
        finish: (T, AccountRead, Boolean) -> T,
    ): T {
        val favorites = favoritesRepository.get()
        val session = favorites.sessionRevision
        val read = AccountRead(favorites, session)
        val result = withContext(read) { load(session) }
        return finish(result, read, session == favorites.sessionRevision)
    }

    private fun ReleaseDetails.forAccount(read: AccountRead, current: Boolean): ReleaseDetails =
        when {
            !current -> copy(isFavorite = null, torrentLinks = emptyList())
            else -> read.reconcile(this)
        }

    private suspend fun readDetails(load: suspend () -> DetailsResult): DetailsResult =
        readCard({ load() }) { result, read, current ->
            when (result) {
                is DetailsResult.Success -> result.copy(
                    details = result.details.forAccount(read, current),
                    isStale = result.isStale || !current,
                    watchedOnOpen = result.watchedOnOpen.takeIf { current },
                )
                is DetailsResult.Error -> result
            }
        }

    override suspend fun loadDetails(detailsUrl: String): DetailsResult =
        readDetails { detailsLoader.loadDetails(detailsUrl) }

    override suspend fun loadDetailsPreview(detailsUrl: String): DetailsResult =
        readDetails { detailsLoader.loadDetailsPreview(detailsUrl) }

    override suspend fun openDetailsPreview(detailsUrl: String): DetailsResult =
        readDetails { detailsLoader.loadDetailsPreview(detailsUrl, episodeWatchStore) }

    override suspend fun refreshOpenDetails(detailsUrl: String): DetailsResult.Success? = readCard({
        detailsLoader.refreshStaleDetails(detailsUrl)?.let { page ->
            DetailsResult.Success(
                page.details,
                isStale = false,
                watchedOnOpen = episodeWatchStore.accept(page.watch),
            )
        }
    }) { result, read, current ->
        result?.copy(
            details = result.details.forAccount(read, current),
            watchedOnOpen = result.watchedOnOpen.takeIf { current },
        )
    }

    override suspend fun refreshStaleDetails(detailsUrl: String): ReleaseDetails? = readCard({
        detailsLoader.refreshStaleDetails(detailsUrl)?.details
    }) { result, read, current ->
        result?.forAccount(read, current)
    }

    override suspend fun loadMovieDetailsPreview(detailsUrl: String): DetailsResult =
        readDetails { detailsLoader.loadMovieDetailsPreview(detailsUrl) }

    override suspend fun loadFeedPreview(detailsUrl: String): ReleaseDetails? =
        readCard({ detailsLoader.loadFeedPreview(detailsUrl) }) { result, read, current ->
            result?.forAccount(read, current)
        }

    private suspend fun refreshCard(
        details: ReleaseDetails,
        refresh: suspend (ReleaseDetails) -> ReleaseDetails,
    ): ReleaseDetails = readCard({ session ->
        val input = if (details.accountRevision == session) {
            favoritesRepository.get().favoriteChanges.value.applyTo(details)
        } else {
            details.copy(accountRevision = session, isFavorite = null, torrentLinks = emptyList())
        }
        refresh(input)
    }) { result, read, current -> result.forAccount(read, current) }

    override suspend fun refreshPlayback(details: ReleaseDetails): ReleaseDetails =
        refreshCard(details, detailsLoader::refreshPlayback)

    override suspend fun refreshDetailsMetadata(details: ReleaseDetails): ReleaseDetails =
        refreshCard(details, detailsLoader::refreshDetailsMetadata)

    override suspend fun loadSeriesGuide(detailsUrl: String): SeriesGuideResult {
        val session = accountRevision
        val result = guideLoader.loadSeriesGuide(detailsUrl, strings)
        if (session !=
            accountRevision
        ) {
            return SeriesGuideResult.Error(strings[R.string.guide_failed])
        }
        return result
    }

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

    override suspend fun loadSchedule(favoritesOnly: Boolean): ScheduleResult {
        val session = accountRevision
        val result = scheduleLoader.loadSchedule(favoritesOnly)
        if (favoritesOnly && session != accountRevision) {
            return ScheduleResult.Error(strings[R.string.schedule_login])
        }
        return result
    }

    override suspend fun loadWatchHistory(filter: WatchHistoryFilter): List<WatchHistoryEntry> {
        val session = accountRevision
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
        val history = withContext(Dispatchers.Default) {
            LostFilmHistoryParser(mirror::get).parse(html)
                ?: throw IOException("LostFilm history list missing")
        }
        if (session != accountRevision) throw IOException(strings[R.string.history_login])
        return history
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
