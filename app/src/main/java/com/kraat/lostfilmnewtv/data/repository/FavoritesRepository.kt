package com.kraat.lostfilmnewtv.data.repository

import android.content.SharedPreferences
import android.util.Log
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.db.FavoriteReleaseCacheEntity
import com.kraat.lostfilmnewtv.data.db.FavoriteReleaseCacheMetadataEntity
import com.kraat.lostfilmnewtv.data.db.ReleaseDao
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.FavoriteMetadata
import com.kraat.lostfilmnewtv.data.model.FavoriteMutationResult
import com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult
import com.kraat.lostfilmnewtv.data.model.FavoriteTargetKind
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "FavoritesRepository"
private const val FAVORITE_RELEASES_PAGE_SIZE = 30
private const val FAVORITE_REFRESH_TIMEOUT_MS = 60_000L
private const val FAVORITE_RELEASES_CACHE_TTL_MS = 2 * 60 * 1000L
private const val FAVORITE_RELEASES_ROOM_FRESH_MS = 15 * 60 * 1000L

// Only confirmed mutations in this session. Reads started later can accept fresh site data.
class FavoriteChanges internal constructor(
    private val session: Long,
    internal val revision: Long = 0,
    private val changes: Map<Pair<FavoriteTargetKind, Int>, Change> = emptyMap(),
) {
    internal data class Change(val revision: Long, val favorite: Boolean)

    internal fun updated(target: FavoriteMetadata): FavoriteChanges {
        val key = target.targetKind to target.targetId
        val change = Change(revision + 1, checkNotNull(target.isFavorite))
        return FavoriteChanges(session, change.revision, changes + (key to change))
    }

    internal fun applyTo(
        details: ReleaseDetails,
        since: Long = details.favoriteRevision,
    ): ReleaseDetails {
        if (details.accountRevision != session || since > revision) return details
        val kind = details.favoriteTargetKind
        val id = details.favoriteTargetId
        val change = if (kind != null && id != null) changes[kind to id] else null
        return if (change == null || change.revision <= details.favoriteRevision) {
            details
        } else {
            details.copy(
                isFavorite = if (change.revision > since) change.favorite else details.isFavorite,
                favoriteRevision = change.revision,
            )
        }
    }
}

interface FavoritesRepository {
    val favoriteChanges: StateFlow<FavoriteChanges>
        get() = MutableStateFlow(FavoriteChanges(sessionRevision))
    val sessionRevision: Long
    val sessionChanges: Flow<Long> get() = flowOf(sessionRevision)
    suspend fun readRevision(): Long = sessionRevision
    suspend fun writeForSession(session: Long, write: suspend () -> Unit): Boolean {
        if (session != sessionRevision) return false
        write()
        return true
    }
    fun observeFavoriteReleases(
        pageNumber: Int = 1,
        filter: ReleaseWatchFilter = ReleaseWatchFilter.All,
        latestOnly: Boolean = false,
    ): Flow<FavoriteReleasesResult>
    suspend fun setFavorite(detailsUrl: String, targetFavorite: Boolean): FavoriteMutationResult
    suspend fun applyWatched(revision: Long, change: EpisodeWatchedChange): Boolean = false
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
            detailsParser,
            hasAuthenticatedSession,
            mirror,
            ::confirmFavorite,
        )

    // The site toggles instead of setting a value. Serialize read + toggle, without
    // holding the session/cache lock across network requests.
    private val mutationMutex = Mutex()
    private val confirmed = MutableStateFlow(FavoriteChanges(0))
    override val favoriteChanges = confirmed.asStateFlow()

    private val favoriteReleasesCacheMutex = Mutex()
    private var favoriteReleasesCache: FavoriteReleasesCache? = null

    private val sessionGeneration = MutableStateFlow(0L)
    override val sessionChanges = sessionGeneration.asStateFlow()
    override val sessionRevision: Long get() = sessionChanges.value

    override suspend fun writeForSession(session: Long, write: suspend () -> Unit): Boolean =
        favoriteReleasesCacheMutex.withLock {
            if (session != sessionRevision) return@withLock false
            write()
            true
        }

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
    ) {
        fun isFresh(now: Long): Boolean =
            now - fetchedAt in 0 until FAVORITE_RELEASES_CACHE_TTL_MS &&
                allItems.all { now - it.fetchedAt in 0 until FAVORITE_RELEASES_ROOM_FRESH_MS }
    }

    @Volatile
    private var cacheGeneration = 0L
    private var nextRequest = 0L
    private var lastWriter = 0L
    private var cacheVersion = 0L

    // Session changes increment cacheGeneration before replacing credentials under the same lock.
    override suspend fun readRevision(): Long = favoriteReleasesCacheMutex.withLock {
        cacheGeneration
    }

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

        fun readRetainedRows(now: Long) {
            previous = rows.mapNotNull {
                if (now - it.fetchedAt < RETENTION_WINDOW_MS) it.toModel() else null
            }
        }

        fun isFresh(now: Long): Boolean {
            val meta = metadata ?: return false
            return now - meta.fetchedAt in 0 until FAVORITE_RELEASES_ROOM_FRESH_MS &&
                previous.size == meta.itemCount &&
                previous.size == rows.size &&
                previous.all { now - it.fetchedAt in 0 until FAVORITE_RELEASES_ROOM_FRESH_MS }
        }

        fun latest(
            fetch: AllFavoriteReleasesFetch,
            items: List<ReleaseSummary>,
            sameRows: Boolean,
            now: Long,
        ): AllFavoriteReleasesFetch? {
            val latest = metadata ?: return null
            // A newer partial batch may have published the same rows.
            return if (fetch.isComplete &&
                sameRows &&
                latest.favoriteSeriesCount == fetch.favoriteSeriesCount
            ) {
                fetch.copy(allItems = items)
            } else {
                AllFavoriteReleasesFetch(
                    previous.filter { now - it.fetchedAt < RETENTION_WINDOW_MS },
                    latest.favoriteSeriesCount,
                    isFresh(now),
                )
            }
        }

        fun sortedItems(fetch: AllFavoriteReleasesFetch, now: Long): List<ReleaseSummary> {
            val items = fetch.allItems.toMutableList()
            if (!fetch.isComplete && previous.isNotEmpty()) {
                val seen = items.mapTo(hashSetOf()) { it.detailsUrl }
                previous.filterTo(items) {
                    now - it.fetchedAt < RETENTION_WINDOW_MS && seen.add(it.detailsUrl)
                }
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
        private fun isFirstInSeries(item: ReleaseSummary, seen: MutableSet<String>?): Boolean =
            seen == null || seen.add(favoriteSeriesSlug(item.detailsUrl) ?: item.detailsUrl)

        fun build(items: List<ReleaseSummary>, count: Int): FavoriteReleasesResult.Success {
            val seen = if (latestOnly) hashSetOf<String>() else null
            val offset = (number - 1L) * FAVORITE_RELEASES_PAGE_SIZE
            var hasNext = false
            val matching = items.asSequence().filter {
                filter.matches(it) && isFirstInSeries(it, seen)
            }
            val visible = buildList {
                for ((index, item) in matching.withIndex()) {
                    if (index >= offset) {
                        if (size == FAVORITE_RELEASES_PAGE_SIZE) {
                            hasNext = true
                            break
                        }
                        val row = if (item.positionInPage == index) {
                            item
                        } else {
                            item.copy(positionInPage = index)
                        }
                        add(row)
                    }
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
                if (number > 1 && memory != null && memory.isFresh(clock())) {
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
                val rows = if (metadata ==
                    null
                ) {
                    emptyList()
                } else {
                    releaseDao.getFavoriteReleasesCache()
                }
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
            val readAt = clock()
            refresh.readRetainedRows(readAt)
            refresh.metadata?.let { metadata ->
                val items = refresh.previous
                val cached = page.build(items, metadata.favoriteSeriesCount)
                if (refresh.isFresh(readAt) &&
                    items.none { hasLegacyArtwork(it.posterUrl, it.backdropUrl, mirror.get()) }
                ) {
                    favoriteReleasesCacheMutex.withLock {
                        if (refresh.generation == cacheGeneration &&
                            refresh.version == cacheVersion
                        ) {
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
                val retainedEmptyList = metadata.itemCount == 0 &&
                    readAt - metadata.fetchedAt < RETENTION_WINDOW_MS
                if (items.isNotEmpty() || retainedEmptyList) {
                    emit(FavoriteReleasesResult.Partial(cached.items, metadata.favoriteSeriesCount))
                }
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
            old.favoriteSeriesCount == new.favoriteSeriesCount &&
                old.items.sameFavoriteCards(new.items)
        } else {
            old == new
        }
    }

    private suspend fun persist(
        refresh: Refresh,
        fetch: AllFavoriteReleasesFetch,
    ): AllFavoriteReleasesFetch? {
        while (true) {
            val items = refresh.sortedItems(fetch, clock())
            val rows = items.mapIndexed { index, item ->
                FavoriteReleaseCacheEntity.fromModel(item, positionInList = index)
            }
            val sameRows = rows == refresh.rows
            favoriteReleasesCacheMutex.withLock {
                currentCoroutineContext().ensureActive()
                return when {
                    refresh.generation != cacheGeneration -> null
                    refresh.version != cacheVersion -> {
                        // A concurrent collector committed. Rebase only on conflict.
                        val metadata = releaseDao.getFavoriteReleaseCacheMetadata()
                        if (metadata != null) {
                            refresh.rows = releaseDao.getFavoriteReleasesCache()
                            refresh.readRetainedRows(clock())
                            refresh.metadata = metadata
                            refresh.version = cacheVersion
                            return@withLock
                        }
                        null
                    }
                    lastWriter > refresh.request -> refresh.latest(fetch, items, sameRows, clock())
                    else -> commitRefresh(refresh, fetch, items, rows, sameRows)
                }
            }
        }
    }

    private suspend fun commitRefresh(
        refresh: Refresh,
        fetch: AllFavoriteReleasesFetch,
        items: List<ReleaseSummary>,
        rows: List<FavoriteReleaseCacheEntity>,
        sameRows: Boolean,
    ): AllFavoriteReleasesFetch {
        val now = clock()
        // All episodes in a complete pass share the loader's timestamp.
        val fetchedAt = if (fetch.isComplete) {
            items.firstOrNull()?.fetchedAt ?: now
        } else {
            now - FAVORITE_RELEASES_ROOM_FRESH_MS
        }
        val metadata = FavoriteReleaseCacheMetadataEntity(
            fetchedAt = fetchedAt,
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
            FavoriteReleasesCache(items, fetch.favoriteSeriesCount, fetchedAt)
        } else {
            null
        }
        return fetch.copy(allItems = items)
    }

    override suspend fun applyWatched(revision: Long, change: EpisodeWatchedChange): Boolean =
        favoriteReleasesCacheMutex.withLock {
            if (revision != cacheGeneration) return@withLock false
            releaseDao.updateEpisodeWatched(change.detailsUrl, change.isWatched)
            // Reject older batches and marks responses without expiring existing entries.
            cacheGeneration++
            change.playEpisodeId?.let { loader.updateWatched(it, change.isWatched) }
            favoriteReleasesCache = favoriteReleasesCache?.let { cache ->
                cache.copy(
                    allItems = cache.allItems.map {
                        if (it.detailsUrl ==
                            change.detailsUrl
                        ) {
                            it.copy(isWatched = change.isWatched)
                        } else {
                            it
                        }
                    },
                )
            }
            true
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
            cacheGeneration++
            loader.clearCaches()
            favoriteReleasesCache = null
            releaseDao.clearAccountData(clock() - NEW_RELEASES_ROOM_FRESH_MS)
            try {
                change()
            } finally {
                sessionGeneration.value++
                confirmed.value = FavoriteChanges(sessionRevision)
            }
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

    private suspend fun confirmFavorite(url: String, target: FavoriteMetadata): Boolean =
        writeAccountData {
            releaseDao.updateFavorite(
                url,
                target.targetKind.name,
                target.targetId,
                checkNotNull(target.isFavorite),
            )
            confirmed.value = confirmed.value.updated(target)
            loader.clearCaches()
            clearFavoriteReleasesCache()
        }

    override suspend fun setFavorite(
        detailsUrl: String,
        targetFavorite: Boolean,
    ): FavoriteMutationResult {
        val session = sessionRevision
        return mutationMutex.withLock {
            if (session != sessionRevision) return@withLock FavoriteMutationResult.RequiresLogin
            val result = withContext(AccountRead(this, session)) {
                favoriteMutation.setFavorite(detailsUrl, targetFavorite)
            }
            if (session == sessionRevision) result else FavoriteMutationResult.RequiresLogin
        }
    }
}
