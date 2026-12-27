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
import com.kraat.lostfilmnewtv.data.model.favoriteSeriesSlug
import com.kraat.lostfilmnewtv.data.model.sameFavoriteCards
import com.kraat.lostfilmnewtv.data.network.LostFilmHttpClient
import com.kraat.lostfilmnewtv.data.parser.LostFilmDetailsParser
import com.kraat.lostfilmnewtv.data.parser.hasLegacyArtwork
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "FavoritesRepository"
private const val FAVORITE_RELEASES_PAGE_SIZE = 30
private const val FAVORITE_REFRESH_TIMEOUT_MS = 60_000L
private const val FAVORITE_RELEASES_CACHE_TTL_MS = 2 * 60 * 1000L
private const val FAVORITE_RELEASES_ROOM_FRESH_MS = 15 * 60 * 1000L

interface FavoritesRepository {
    val sessionRevision: Long
    suspend fun readRevision(): Long = sessionRevision
    fun observeFavoriteReleases(
        pageNumber: Int = 1,
        filter: ReleaseWatchFilter = ReleaseWatchFilter.All,
        latestOnly: Boolean = false,
    ): Flow<FavoriteReleasesResult>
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
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    parserDispatcher: CoroutineDispatcher = Dispatchers.Default,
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
        parserDispatcher,
        currentGeneration = { cacheGeneration },
    )

    private data class FavoriteReleasesCache(
        val allItems: List<ReleaseSummary>,
        val favoriteSeriesCount: Int,
        val fetchedAt: Long,
    )

    @Volatile
    private var cacheGeneration = 0L
    private var nextRequest = 0L
    private var lastWriter = 0L
    private var cacheVersion = 0L

    // Session changes increment cacheGeneration before replacing credentials under the same lock.
    override suspend fun readRevision(): Long = favoriteReleasesCacheMutex.withLock { cacheGeneration }

    private class Refresh(
        val generation: Long,
        val request: Long,
        var version: Long,
        var metadata: FavoriteReleaseCacheMetadataEntity?,
        var rows: List<FavoriteReleaseCacheEntity>,
        val memory: FavoriteReleasesCache? = null,
    ) {
        val batch by lazy { FavoriteReleaseBatch() }
        var previous = emptyList<ReleaseSummary>()

        fun sortedItems(fetch: AllFavoriteReleasesFetch): List<ReleaseSummary> {
            val items = fetch.allItems.toMutableList()
            if (!fetch.isComplete && previous.isNotEmpty()) {
                val seen = items.mapTo(hashSetOf()) { it.detailsUrl }
                previous.filterTo(items) { seen.add(it.detailsUrl) }
            }
            items.sortByDescending(batch::date)
            return items
        }
    }

    private class Page(
        private val number: Int,
        private val filter: ReleaseWatchFilter,
        private val latestOnly: Boolean,
    ) {
        fun build(items: List<ReleaseSummary>, count: Int): FavoriteReleasesResult.Success {
            val seen = if (latestOnly) hashSetOf<String>() else null
            val offset = (number - 1L) * FAVORITE_RELEASES_PAGE_SIZE
            var position = 0
            var hasNext = false
            val visible = buildList {
                for (item in items) {
                    if (!filter.matches(item)) continue
                    if (seen != null && !seen.add(favoriteSeriesSlug(item.detailsUrl) ?: item.detailsUrl)) {
                        continue
                    }
                    val index = position++
                    if (index < offset) continue
                    if (size == FAVORITE_RELEASES_PAGE_SIZE) {
                        hasNext = true
                        break
                    }
                    add(if (item.positionInPage == index) item else item.copy(positionInPage = index))
                }
            }
            return FavoriteReleasesResult.Success(visible, number, hasNext, count)
        }
    }

    override fun observeFavoriteReleases(
        pageNumber: Int,
        filter: ReleaseWatchFilter,
        latestOnly: Boolean,
    ): Flow<FavoriteReleasesResult> = channelFlow<Pair<Long, FavoriteReleasesResult>> {
        val number = pageNumber.coerceAtLeast(1)
        val page = Page(number, filter, latestOnly)
        var generation = cacheGeneration
        suspend fun emit(result: FavoriteReleasesResult) = send(generation to result)

        try {
            val refresh = favoriteReleasesCacheMutex.withLock {
                discardLegacyCache()
                generation = cacheGeneration
                if (!hasAuthenticatedSession()) return@withLock null
                val memory = favoriteReleasesCache
                if (number > 1 && memory != null &&
                    clock() - memory.fetchedAt < FAVORITE_RELEASES_CACHE_TTL_MS
                ) {
                    return@withLock Refresh(
                        generation,
                        nextRequest,
                        cacheVersion,
                        null,
                        emptyList(),
                        memory,
                    )
                }
                val metadata = releaseDao.getFavoriteReleaseCacheMetadata()
                val rows = if (metadata == null) emptyList() else releaseDao.getFavoriteReleasesCache()
                Refresh(cacheGeneration, ++nextRequest, cacheVersion, metadata, rows)
            }
            if (refresh == null) {
                val message = strings[R.string.details_sign_in_required]
                emit(FavoriteReleasesResult.Unavailable(message, requiresLogin = true))
                return@channelFlow
            }
            refresh.memory?.let {
                emit(page.build(it.allItems, it.favoriteSeriesCount))
                return@channelFlow
            }
            refresh.previous = refresh.rows.map { it.toModel() }
            refresh.metadata?.let { metadata ->
                val items = refresh.previous
                val cached = page.build(items, metadata.favoriteSeriesCount)
                if (clock() - metadata.fetchedAt < FAVORITE_RELEASES_ROOM_FRESH_MS &&
                    items.none { hasLegacyArtwork(it.posterUrl, it.backdropUrl, mirror.get()) }
                ) {
                    favoriteReleasesCacheMutex.withLock {
                        if (refresh.generation == cacheGeneration && refresh.version == cacheVersion) {
                            favoriteReleasesCache = FavoriteReleasesCache(
                                items,
                                metadata.favoriteSeriesCount,
                                metadata.fetchedAt,
                            )
                        }
                    }
                    emit(cached)
                    return@channelFlow
                }
                emit(FavoriteReleasesResult.Partial(cached.items, metadata.favoriteSeriesCount))
            }

            suspend fun publish(fetch: AllFavoriteReleasesFetch, final: Boolean = false) {
                val saved = persist(refresh, fetch)
                if (saved == null || refresh.generation != cacheGeneration) {
                    emit(FavoriteReleasesResult.Unavailable())
                    return
                }
                if (saved.isComplete && !final) return
                val result = page.build(saved.allItems, saved.favoriteSeriesCount)
                if (saved.isComplete) {
                    emit(result)
                } else {
                    emit(FavoriteReleasesResult.Partial(result.items, saved.favoriteSeriesCount))
                }
            }

            val fetched = withTimeoutOrNull(refreshTimeoutMillis) {
                val watched = refresh.previous.asSequence().filter { it.isWatched }
                    .map { it.detailsUrl }.toSet()
                loader.fetch(refresh.generation, watched, refresh.batch) {
                    if (refresh.generation == cacheGeneration) publish(it)
                }
            }
            val final = fetched ?: refresh.batch.snapshot()
            if (!final.isComplete && final.allItems.isEmpty()) {
                if (refresh.previous.isEmpty() || refresh.generation != cacheGeneration) {
                    emit(FavoriteReleasesResult.Unavailable())
                }
            } else {
                publish(final, final = true)
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (e: IOException) {
            Log.w(TAG, "Failed to load favorite releases", e)
            emit(FavoriteReleasesResult.Unavailable())
        }
    }.flowOn(ioDispatcher).map { (generation, result) ->
        if (generation == cacheGeneration) result else FavoriteReleasesResult.Unavailable()
    }.distinctUntilChanged { old, new ->
        if (old is FavoriteReleasesResult.Partial && new is FavoriteReleasesResult.Partial) {
            old.favoriteSeriesCount == new.favoriteSeriesCount && old.items.sameFavoriteCards(new.items)
        } else {
            old == new
        }
    }

    private suspend fun persist(
        refresh: Refresh,
        fetch: AllFavoriteReleasesFetch,
    ): AllFavoriteReleasesFetch? {
        while (true) {
            val items = refresh.sortedItems(fetch)
            val rows = items.mapIndexed { index, item ->
                FavoriteReleaseCacheEntity.fromModel(item, positionInList = index)
            }
            val sameRows = rows == refresh.rows
            favoriteReleasesCacheMutex.withLock {
                currentCoroutineContext().ensureActive()
                if (refresh.generation != cacheGeneration) return null
                if (lastWriter > refresh.request && refresh.version == cacheVersion) {
                    val latest = refresh.metadata ?: return null
                    // A newer collector may have published the same rows as a partial batch.
                    // Complete this reader without advancing the newer writer's metadata.
                    if (fetch.isComplete && sameRows &&
                        latest.favoriteSeriesCount == fetch.favoriteSeriesCount
                    ) {
                        return fetch.copy(allItems = items)
                    }
                    return AllFavoriteReleasesFetch(
                        refresh.previous,
                        latest.favoriteSeriesCount,
                        clock() - latest.fetchedAt < FAVORITE_RELEASES_ROOM_FRESH_MS,
                    )
                }
                if (refresh.version != cacheVersion) {
                    // A concurrent collector committed. Rebase only on conflict, never on each batch.
                    val metadata = releaseDao.getFavoriteReleaseCacheMetadata() ?: return null
                    refresh.rows = releaseDao.getFavoriteReleasesCache()
                    refresh.previous = refresh.rows.map { it.toModel() }
                    refresh.metadata = metadata
                    refresh.version = cacheVersion
                    return@withLock
                }
                val now = clock()
                val metadata = FavoriteReleaseCacheMetadataEntity(
                    fetchedAt = if (fetch.isComplete) now else now - FAVORITE_RELEASES_ROOM_FRESH_MS,
                    favoriteSeriesCount = fetch.favoriteSeriesCount,
                    itemCount = items.size,
                )
                if (!sameRows) {
                    releaseDao.replaceFavoriteReleasesCache(rows, metadata)
                } else if (fetch.isComplete ||
                    (refresh.metadata?.fetchedAt ?: Long.MIN_VALUE) > metadata.fetchedAt ||
                    refresh.metadata?.favoriteSeriesCount != metadata.favoriteSeriesCount
                ) {
                    releaseDao.upsertFavoriteReleasesCacheMetadata(metadata)
                }
                lastWriter = refresh.request
                refresh.version = ++cacheVersion
                refresh.rows = rows
                refresh.metadata = metadata
                favoriteReleasesCache = if (fetch.isComplete) {
                    FavoriteReleasesCache(items, fetch.favoriteSeriesCount, now)
                } else {
                    null
                }
                return fetch.copy(allItems = items)
            }
        }
    }

    private suspend fun invalidateFavoriteReleasesCache() = favoriteReleasesCacheMutex.withLock {
        loader.clearCaches()
        clearFavoriteReleasesCache()
    }

    private suspend fun clearFavoriteReleasesCache() {
        cacheGeneration++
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

    override suspend fun setFavorite(
        detailsUrl: String,
        targetFavorite: Boolean,
    ): FavoriteMutationResult {
        val result = favoriteMutation.setFavorite(detailsUrl, targetFavorite)
        if (result == FavoriteMutationResult.Updated) invalidateFavoriteReleasesCache()
        return result
    }
}
