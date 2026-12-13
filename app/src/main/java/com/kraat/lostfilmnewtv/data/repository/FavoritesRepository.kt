package com.kraat.lostfilmnewtv.data.repository

import android.content.SharedPreferences
import android.util.Log
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.db.FavoriteReleaseCacheEntity
import com.kraat.lostfilmnewtv.data.db.FavoriteReleaseCacheMetadataEntity
import com.kraat.lostfilmnewtv.data.db.ReleaseDao
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.FavoriteMutationResult
import com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.network.LostFilmConcurrencyLimits.FAVORITE_SERIES_LOAD_CONCURRENCY
import com.kraat.lostfilmnewtv.data.network.LostFilmHttpClient
import com.kraat.lostfilmnewtv.data.parser.LostFilmDetailsParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmFavoriteSeriesParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmSeasonEpisodesParser
import com.kraat.lostfilmnewtv.data.parser.hasLegacyArtwork
import com.kraat.lostfilmnewtv.data.parser.resolveUrl
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "FavoritesRepository"
private const val FAVORITE_RELEASES_MAX_EPISODES_PER_SEASON = Int.MAX_VALUE
private const val FAVORITE_RELEASES_PAGE_SIZE = 30
private const val FAVORITE_REFRESH_TIMEOUT_MS = 60_000L
private const val FAVORITE_RELEASES_MAX_SEASONS_PER_SERIES = 1
private const val FAVORITE_RELEASES_CACHE_TTL_MS = 2 * 60 * 1000L
private const val FAVORITE_RELEASES_ROOM_FRESH_MS = 15 * 60 * 1000L
private const val FAVORITE_PUBLISHED_TODAY_CACHE_TTL_MS = 30 * 60 * 1000L

interface FavoritesRepository {
    val sessionRevision: Long
    fun observeFavoriteReleases(
        pageNumber: Int = 1,
        filter: ReleaseWatchFilter = ReleaseWatchFilter.All,
    ): Flow<FavoriteReleasesResult>
    suspend fun loadFavoriteSeriesPaths(): Set<String>?
    suspend fun setFavorite(detailsUrl: String, targetFavorite: Boolean): FavoriteMutationResult
    suspend fun invalidateCache()
    suspend fun changeSession(change: suspend () -> Unit)
}

class FavoritesRepositoryImpl(
    private val strings: AppStrings,
    private val httpClient: LostFilmHttpClient,
    private val releaseDao: ReleaseDao,
    private val hasAuthenticatedSession: suspend () -> Boolean,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val cachePreferences: SharedPreferences? = null,
    private val mirror: LostFilmBaseUrl = LostFilmBaseUrl(),
    private val refreshTimeoutMillis: Long = FAVORITE_REFRESH_TIMEOUT_MS,
) : FavoritesRepository {

    private val favoriteSeriesParser = LostFilmFavoriteSeriesParser(mirror::get)
    private val seasonEpisodesParser = LostFilmSeasonEpisodesParser(mirror::get)
    private val detailsParser = LostFilmDetailsParser(mirror::get)
    private val favoriteMutation =
        FavoriteMutation(
            strings,
            httpClient,
            releaseDao,
            detailsParser,
            hasAuthenticatedSession,
            mirror,
        )

    private val favoriteReleasesCacheMutex = Mutex()
    private val favoriteRefreshRequests = Semaphore(FAVORITE_SERIES_LOAD_CONCURRENCY)
    private var favoriteReleasesCache: FavoriteReleasesCache? = null

    @Volatile
    private var sessionGeneration = 0L
    override val sessionRevision: Long get() = sessionGeneration

    private val favoriteSeriesRoute = "/my/type_1"
    private val favoriteReleaseDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern(
        "dd.MM.yyyy",
    )

    // Watched marks cache in memory to avoid repetitive AJAX network hits

    private val watchedMarksCache = ConcurrentHashMap<String, WatchedMarksCacheEntry>()

    private data class WatchedMarksCacheEntry(val watchedIds: Set<String>, val fetchedAt: Long)

    // Cache of "released today" checks to avoid repetitive detail requests on every refresh
    private val publishedTodayCache = ConcurrentHashMap<String, PublishedTodayCacheEntry>()

    private data class PublishedTodayCacheEntry(
        val published: Boolean,
        val checkedDate: LocalDate,
        val fetchedAt: Long,
    )

    private data class FavoriteReleasesCache(
        val allItems: List<ReleaseSummary>,
        val favoriteSeriesCount: Int,
        val fetchedAt: Long,
    )

    private data class AllFavoriteReleasesFetch(
        val allItems: List<ReleaseSummary>,
        val favoriteSeriesCount: Int,
        val isComplete: Boolean = true,
    )

    override fun observeFavoriteReleases(
        pageNumber: Int,
        filter: ReleaseWatchFilter,
    ): Flow<FavoriteReleasesResult> = channelFlow {
        val generation = favoriteReleasesCacheMutex.withLock {
            discardLegacyCache()
            if (hasAuthenticatedSession()) sessionGeneration else null
        }
        if (generation == null) {
            val message = strings[R.string.details_sign_in_required]
            send(FavoriteReleasesResult.Unavailable(message, requiresLogin = true))
            return@channelFlow
        }

        val normalizedPageNumber = pageNumber.coerceAtLeast(1)

        try {
            val cached = favoriteReleasesCacheMutex.withLock {
                if (generation != sessionGeneration) return@channelFlow
                favoriteReleasesCache
            }
            val canReuseInMemoryCache = normalizedPageNumber > 1 &&
                cached != null &&
                (clock() - cached.fetchedAt) < FAVORITE_RELEASES_CACHE_TTL_MS

            val (allItems, favoriteSeriesCount) = if (canReuseInMemoryCache) {
                cached.allItems to cached.favoriteSeriesCount
            } else {
                val (roomMetadata, roomItems) = favoriteReleasesCacheMutex.withLock {
                    if (generation != sessionGeneration) return@channelFlow
                    val metadata = releaseDao.getFavoriteReleaseCacheMetadata()
                    metadata to
                        if (metadata ==
                            null
                        ) {
                            emptyList()
                        } else {
                            releaseDao.getFavoriteReleasesCache().map { it.toModel() }
                        }
                }
                if (roomMetadata != null) {
                    val hasLegacyImages = roomItems.any {
                        hasLegacyArtwork(it.posterUrl, it.backdropUrl, mirror.get())
                    }
                    val roomCacheFresh = !hasLegacyImages &&
                        (clock() - roomMetadata.fetchedAt) < FAVORITE_RELEASES_ROOM_FRESH_MS
                    val pageOffset = (normalizedPageNumber - 1) * FAVORITE_RELEASES_PAGE_SIZE
                    val eligibleRoomItems = filter.apply(roomItems)
                    val pageItems = eligibleRoomItems
                        .drop(pageOffset)
                        .take(FAVORITE_RELEASES_PAGE_SIZE)
                        .mapIndexed { index, item ->
                            item.copy(positionInPage = pageOffset + index)
                        }

                    if (!hasLegacyImages) {
                        favoriteReleasesCacheMutex.withLock {
                            if (generation != sessionGeneration) return@channelFlow
                            favoriteReleasesCache = FavoriteReleasesCache(
                                allItems = roomItems,
                                favoriteSeriesCount = roomMetadata.favoriteSeriesCount,
                                fetchedAt = roomMetadata.fetchedAt,
                            )
                        }
                    }

                    if (roomCacheFresh) {
                        send(
                            FavoriteReleasesResult.Success(
                                items = pageItems,
                                pageNumber = normalizedPageNumber,
                                hasNextPage =
                                eligibleRoomItems.size > pageOffset + FAVORITE_RELEASES_PAGE_SIZE,
                                favoriteSeriesCount = roomMetadata.favoriteSeriesCount,
                            ),
                        )
                        return@channelFlow
                    }

                    send(
                        FavoriteReleasesResult.Partial(
                            items = pageItems,
                            favoriteSeriesCount = roomMetadata.favoriteSeriesCount,
                        ),
                    )
                }

                val partialFetch = AtomicReference<AllFavoriteReleasesFetch?>(null)
                val fetched = withContext(Dispatchers.IO) {
                    withTimeoutOrNull(refreshTimeoutMillis) {
                        fetchAllFavoriteReleasesStreaming(generation) { items, total ->
                            partialFetch.set(AllFavoriteReleasesFetch(items, total))
                            favoriteReleasesCacheMutex.withLock {
                                if (generation == sessionGeneration) {
                                    val mergedItems = mergeFavoriteReleases(items)
                                    persistPartialFavoriteReleases(mergedItems, total)
                                    val page = favoriteReleasePage(
                                        mergedItems,
                                        normalizedPageNumber,
                                        filter,
                                    )
                                    trySend(FavoriteReleasesResult.Partial(page, total))
                                }
                            }
                        }
                    }
                }
                if (fetched == null || !fetched.isComplete) {
                    val completed = fetched ?: partialFetch.get()
                    val partial = favoriteReleasesCacheMutex.withLock {
                        if (generation != sessionGeneration) return@channelFlow
                        val metadata = releaseDao.getFavoriteReleaseCacheMetadata()
                        val mergedItems = mergeFavoriteReleases(completed?.allItems.orEmpty())
                        if (mergedItems.isEmpty()) return@withLock null

                        val count =
                            completed?.favoriteSeriesCount ?: metadata?.favoriteSeriesCount ?: 0
                        if (!completed?.allItems.isNullOrEmpty()) {
                            persistPartialFavoriteReleases(mergedItems, count)
                        }
                        val page = favoriteReleasePage(mergedItems, normalizedPageNumber, filter)
                        FavoriteReleasesResult.Partial(page, count)
                    }
                    send(partial ?: FavoriteReleasesResult.Unavailable())
                    return@channelFlow
                }
                val now = clock()
                favoriteReleasesCacheMutex.withLock {
                    if (generation != sessionGeneration) return@channelFlow
                    favoriteReleasesCache = FavoriteReleasesCache(
                        allItems = fetched.allItems,
                        favoriteSeriesCount = fetched.favoriteSeriesCount,
                        fetchedAt = now,
                    )
                }
                fetched.allItems to fetched.favoriteSeriesCount
            }

            val pageOffset = (normalizedPageNumber - 1) * FAVORITE_RELEASES_PAGE_SIZE
            val eligibleItems = filter.apply(allItems)
            val items = eligibleItems
                .drop(pageOffset)
                .take(FAVORITE_RELEASES_PAGE_SIZE)
                .mapIndexed { index, item -> item.copy(positionInPage = pageOffset + index) }

            favoriteReleasesCacheMutex.withLock {
                if (generation != sessionGeneration) return@channelFlow
                persistFavoriteReleasesToRoom(
                    allItems = allItems,
                    favoriteSeriesCount = favoriteSeriesCount,
                )
            }

            send(
                FavoriteReleasesResult.Success(
                    items = items,
                    pageNumber = normalizedPageNumber,
                    hasNextPage = eligibleItems.size > pageOffset + FAVORITE_RELEASES_PAGE_SIZE,
                    favoriteSeriesCount = favoriteSeriesCount,
                ),
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (e: IOException) {
            Log.w(TAG, "Failed to load favorite releases", e)
            send(FavoriteReleasesResult.Unavailable())
        }
    }

    private suspend fun getOrFetchWatchedMarks(
        serialId: String,
        refererUrl: String,
        seriesUrl: String,
        generation: Long,
    ): Set<String> {
        val now = clock()
        val cacheEntry = favoriteReleasesCacheMutex.withLock {
            if (generation != sessionGeneration) return emptySet()
            watchedMarksCache[serialId]
        }
        if (cacheEntry != null && (now - cacheEntry.fetchedAt) < 30 * 60 * 1000L) {
            return cacheEntry.watchedIds
        }
        val ajaxMarks = try {
            seasonEpisodesParser.parseWatchedEpisodeIds(
                httpClient.fetchSeasonWatchedEpisodeMarks(refererUrl, serialId),
            )
        } catch (e: IOException) {
            Log.w(TAG, "Failed to fetch watched marks for serialId=$serialId", e)
            null
        }
        val watchedIds = ajaxMarks?.takeIf { it.isNotEmpty() } ?: try {
            val rootHtml = httpClient.fetchDetails(seriesUrl)
            seasonEpisodesParser.parseWatchedEpisodeIdsFromPage(rootHtml)
        } catch (e: IOException) {
            Log.w(TAG, "Failed to fetch watched state from series root page", e)
            return cacheEntry?.watchedIds.orEmpty()
        }
        favoriteReleasesCacheMutex.withLock {
            if (generation == sessionGeneration) {
                watchedMarksCache[serialId] = WatchedMarksCacheEntry(watchedIds, now)
            }
        }
        return watchedIds
    }

    private suspend fun fetchAllFavoriteReleasesStreaming(
        generation: Long,
        onPartial: suspend (items: List<ReleaseSummary>, favoriteSeriesCount: Int) -> Unit,
    ): AllFavoriteReleasesFetch? {
        val favoritesHtml = favoriteRefreshRequests.withPermit {
            httpClient.fetchAccountPage(favoriteSeriesRoute)
        }
        val favoriteSeries = favoriteSeriesParser.parse(favoritesHtml)
        if (favoriteSeries.isEmpty()) {
            return AllFavoriteReleasesFetch(allItems = emptyList(), favoriteSeriesCount = 0)
        }

        val fetchedAt = clock()
        val today = currentFavoriteReleaseDate()
        val totalSeriesCount = favoriteSeries.size

        data class SeriesLoadResult(val items: List<ReleaseSummary>, val loaded: Boolean)

        val accumulatedMutex = Mutex()
        var accumulatedItems: List<ReleaseSummary> = emptyList()

        val seriesResults = coroutineScope {
            favoriteSeries.map { series ->
                async {
                    favoriteRefreshRequests.withPermit {
                        val seasonsUrl = "${series.seriesUrl.trimEnd('/')}/seasons"
                        val seasonsHtml = try {
                            httpClient.fetchDetails(seasonsUrl)
                        } catch (e: IOException) {
                            Log.w(TAG, "Failed to fetch seasons page for favorite series", e)
                            return@withPermit SeriesLoadResult(emptyList(), loaded = false)
                        }

                        val serialId = seasonEpisodesParser.parseSerialId(seasonsHtml)

                        val parsedUncheckedEpisodes = withContext(Dispatchers.Default) {
                            seasonEpisodesParser.parse(
                                html = seasonsHtml,
                                series = series,
                                fetchedAt = fetchedAt,
                                watchedEpisodeIds = emptySet(),
                                maxEpisodesPerSeason =
                                FAVORITE_RELEASES_MAX_EPISODES_PER_SEASON,
                                maxSeasons = FAVORITE_RELEASES_MAX_SEASONS_PER_SERIES,
                            )
                        }

                        val watchedEpisodeIds = if (serialId != null &&
                            parsedUncheckedEpisodes.isNotEmpty()
                        ) {
                            getOrFetchWatchedMarks(
                                serialId,
                                seasonsUrl,
                                series.seriesUrl,
                                generation,
                            )
                        } else {
                            emptySet()
                        }

                        val seriesItems = if (watchedEpisodeIds.isNotEmpty()) {
                            withContext(Dispatchers.Default) {
                                seasonEpisodesParser.parse(
                                    html = seasonsHtml,
                                    series = series,
                                    fetchedAt = fetchedAt,
                                    watchedEpisodeIds = watchedEpisodeIds,
                                    maxEpisodesPerSeason =
                                    FAVORITE_RELEASES_MAX_EPISODES_PER_SEASON,
                                    maxSeasons = FAVORITE_RELEASES_MAX_SEASONS_PER_SERIES,
                                )
                            }
                        } else {
                            parsedUncheckedEpisodes
                        }

                        val confirmedItems = seriesItems.filter { item ->
                            item.releaseDateRu.isBlank() ||
                                parseFavoriteReleaseDate(item.releaseDateRu)?.isBefore(today) ==
                                true
                        }
                        if (confirmedItems.isNotEmpty()) {
                            accumulatedMutex.withLock {
                                accumulatedItems =
                                    (accumulatedItems + confirmedItems).distinctBy { it.detailsUrl }
                                onPartial(accumulatedItems, totalSeriesCount)
                            }
                        }

                        SeriesLoadResult(items = seriesItems, loaded = true)
                    }
                }
            }.awaitAll()
        }

        val loadedAnySeasonPage = seriesResults.any { it.loaded }
        val rawItems = seriesResults
            .flatMap { it.items }
            .distinctBy { it.detailsUrl }

        val datedItems = rawItems.map { item ->
            item to parseFavoriteReleaseDate(item.releaseDateRu)
        }
        val todaysItems = datedItems.filter { (_, date) -> date == today }
        data class TodayCheckResult(val detailsUrl: String, val published: Boolean?)
        val todayChecks = coroutineScope {
            todaysItems.map { (item, _) ->
                async {
                    favoriteRefreshRequests.withPermit {
                        TodayCheckResult(
                            detailsUrl = item.detailsUrl,
                            published = isFavoriteReleasePublishedToday(
                                item.detailsUrl,
                                today,
                                generation,
                            ),
                        )
                    }
                }
            }.awaitAll()
        }
        val publishedToday = todayChecks.filter { it.published == true }
            .map { it.detailsUrl }.toSet()
        // A failed "published today" check must not mark the pass as complete: the missing
        // verdict is retried on the next pass instead of being cached as "not published".
        val hasIncompleteTodayCheck = todayChecks.any { it.published == null }
        val allItems = datedItems
            .filter { (item, date) ->
                item.detailsUrl in publishedToday ||
                    item.releaseDateRu.isBlank() ||
                    date?.isBefore(today) == true
            }
            .sortedByDescending { (_, date) -> date ?: LocalDate.MIN }
            .mapIndexed { index, (item, _) -> item.copy(positionInPage = index) }

        if (allItems.isEmpty() && !loadedAnySeasonPage) {
            return null
        }

        return AllFavoriteReleasesFetch(
            allItems = allItems,
            favoriteSeriesCount = favoriteSeries.size,
            isComplete = seriesResults.all { it.loaded } && !hasIncompleteTodayCheck,
        )
    }

    private suspend fun invalidateFavoriteReleasesCache() = favoriteReleasesCacheMutex.withLock {
        watchedMarksCache.clear()
        publishedTodayCache.clear()
        clearFavoriteReleasesCache()
    }

    private suspend fun clearFavoriteReleasesCache() {
        favoriteReleasesCache = null
        releaseDao.deleteAllFavoriteReleasesCache()
        releaseDao.deleteAllFavoriteReleasesCacheMetadata()
    }

    override suspend fun changeSession(change: suspend () -> Unit) {
        favoriteReleasesCacheMutex.withLock {
            sessionGeneration++
            watchedMarksCache.clear()
            publishedTodayCache.clear()
            clearFavoriteReleasesCache()
            change()
        }
    }

    private suspend fun discardLegacyCache() {
        val preferences = cachePreferences ?: return
        val key = "session_cache_watched_marks_v2"
        if (preferences.getBoolean(key, false)) return
        clearFavoriteReleasesCache()
        preferences.edit().putBoolean(key, true).apply()
    }

    override suspend fun invalidateCache() {
        invalidateFavoriteReleasesCache()
    }

    private suspend fun mergeFavoriteReleases(items: List<ReleaseSummary>): List<ReleaseSummary> {
        val previousItems = releaseDao.getFavoriteReleasesCache().map { it.toModel() }
        return (items + previousItems).distinctBy { it.detailsUrl }
            .sortedByDescending { parseFavoriteReleaseDate(it.releaseDateRu) ?: LocalDate.MIN }
    }

    private suspend fun persistPartialFavoriteReleases(items: List<ReleaseSummary>, count: Int) {
        // Keep incomplete snapshots eligible for refresh on the next request.
        persistFavoriteReleasesToRoom(
            items,
            count,
            fetchedAt = clock() - FAVORITE_RELEASES_ROOM_FRESH_MS,
        )
        favoriteReleasesCache = null
    }

    private fun favoriteReleasePage(
        items: List<ReleaseSummary>,
        pageNumber: Int,
        filter: ReleaseWatchFilter,
    ): List<ReleaseSummary> {
        val offset = (pageNumber - 1) * FAVORITE_RELEASES_PAGE_SIZE
        return filter.apply(items).drop(offset).take(FAVORITE_RELEASES_PAGE_SIZE)
            .mapIndexed { index, item -> item.copy(positionInPage = offset + index) }
    }

    private suspend fun persistFavoriteReleasesToRoom(
        allItems: List<ReleaseSummary>,
        favoriteSeriesCount: Int,
        fetchedAt: Long = clock(),
    ) {
        val cacheEntities = allItems.mapIndexed { index, item ->
            FavoriteReleaseCacheEntity.fromModel(item, positionInList = index)
        }
        val metadata = FavoriteReleaseCacheMetadataEntity(
            fetchedAt = fetchedAt,
            favoriteSeriesCount = favoriteSeriesCount,
            itemCount = allItems.size,
        )
        releaseDao.replaceFavoriteReleasesCache(cacheEntities, metadata)
    }

    override suspend fun loadFavoriteSeriesPaths(): Set<String>? {
        if (!hasAuthenticatedSession()) return null
        return favoriteSeriesParser.parse(httpClient.fetchAccountPage(favoriteSeriesRoute))
            .mapTo(mutableSetOf()) { java.net.URI(it.seriesUrl).path.trimEnd('/') }
    }

    override suspend fun setFavorite(
        detailsUrl: String,
        targetFavorite: Boolean,
    ): FavoriteMutationResult {
        val result = favoriteMutation.setFavorite(detailsUrl, targetFavorite)
        if (result == FavoriteMutationResult.Updated) invalidateFavoriteReleasesCache()
        return result
    }

    private fun parseFavoriteReleaseDate(value: String): LocalDate? {
        if (value.isBlank()) return null
        return try {
            LocalDate.parse(value, favoriteReleaseDateFormatter)
        } catch (e: DateTimeParseException) {
            Log.w(TAG, "Failed to parse favorite release date", e)
            null
        }
    }

    private fun currentFavoriteReleaseDate(): LocalDate = Instant.ofEpochMilli(clock())
        .atZone(ZoneId.of("Europe/Moscow"))
        .toLocalDate()

    // Returns true/false on a successful check (result is cached for the TTL), or null when the
    // check could not be completed (network error or stale session); null is never cached.
    private suspend fun isFavoriteReleasePublishedToday(
        detailsUrl: String,
        today: LocalDate,
        generation: Long,
    ): Boolean? {
        val cacheEntry = favoriteReleasesCacheMutex.withLock {
            if (generation != sessionGeneration) return@withLock null
            publishedTodayCache[detailsUrl]
        }
        val isFreshCacheHit = cacheEntry != null &&
            cacheEntry.checkedDate == today &&
            (clock() - cacheEntry.fetchedAt) < FAVORITE_PUBLISHED_TODAY_CACHE_TTL_MS
        return if (isFreshCacheHit) {
            cacheEntry.published
        } else {
            val published = try {
                val detailsHtml = httpClient.fetchDetails(resolveUrl(detailsUrl, mirror.get()))
                detailsParser.parsePlayEpisodeId(detailsHtml) != null
            } catch (e: IOException) {
                Log.w(TAG, "Failed to check if favorite release is published today", e)
                null
            }
            if (published != null) {
                favoriteReleasesCacheMutex.withLock {
                    if (generation == sessionGeneration) {
                        publishedTodayCache[detailsUrl] =
                            PublishedTodayCacheEntry(published, today, clock())
                    }
                }
            }
            published
        }
    }
}
