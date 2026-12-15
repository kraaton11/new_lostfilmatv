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
import com.kraat.lostfilmnewtv.data.network.LostFilmHttpClient
import com.kraat.lostfilmnewtv.data.parser.LostFilmDetailsParser
import com.kraat.lostfilmnewtv.data.parser.hasLegacyArtwork
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "FavoritesRepository"
private const val FAVORITE_RELEASES_PAGE_SIZE = 30
private const val FAVORITE_REFRESH_TIMEOUT_MS = 60_000L
private const val FAVORITE_RELEASES_CACHE_TTL_MS = 2 * 60 * 1000L
private const val FAVORITE_RELEASES_ROOM_FRESH_MS = 15 * 60 * 1000L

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
    private var favoriteReleasesCache: FavoriteReleasesCache? = null

    @Volatile
    private var sessionGeneration = 0L
    override val sessionRevision: Long get() = sessionGeneration

    private val loader = FavoriteReleasesLoader(
        httpClient,
        mirror,
        clock,
        favoriteReleasesCacheMutex,
        currentGeneration = { sessionGeneration },
    )

    private data class FavoriteReleasesCache(
        val allItems: List<ReleaseSummary>,
        val favoriteSeriesCount: Int,
        val fetchedAt: Long,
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
                        val previouslyWatched = releaseDao.getFavoriteReleasesCache()
                            .filter { it.isWatched }
                            .map { it.detailsUrl }
                            .toSet()
                        loader.fetch(generation, previouslyWatched) { items, total ->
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

    private suspend fun invalidateFavoriteReleasesCache() = favoriteReleasesCacheMutex.withLock {
        loader.clearCaches()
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
            loader.clearCaches()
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
        return loader.loadSeries()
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
}
