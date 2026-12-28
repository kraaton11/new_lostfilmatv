package com.kraat.lostfilmnewtv.data.repository

import android.util.Log
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.network.LostFilmConcurrencyLimits.FAVORITE_SERIES_LOAD_CONCURRENCY
import com.kraat.lostfilmnewtv.data.network.LostFilmHttpClient
import com.kraat.lostfilmnewtv.data.network.RequestAdmission
import com.kraat.lostfilmnewtv.data.parser.FavoriteSeriesRef
import com.kraat.lostfilmnewtv.data.parser.LostFilmDetailsParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmFavoriteSeriesParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmSeasonEpisodesParser
import com.kraat.lostfilmnewtv.data.parser.resolveUrl
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val TAG = "FavoritesRepository"
private const val FAVORITE_RELEASES_MAX_EPISODES_PER_SEASON = Int.MAX_VALUE
private const val FAVORITE_RELEASES_MAX_SEASONS_PER_SERIES = 1
private const val FAVORITE_PUBLISHED_TODAY_CACHE_TTL_MS = 30 * 60 * 1000L
private const val WATCHED_MARKS_TTL_MS = 30 * 60 * 1000L
private val favoriteReleaseDateFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")

internal fun parseFavoriteReleaseDate(value: String): LocalDate? {
    if (value.isBlank()) return null
    return try {
        LocalDate.parse(value, favoriteReleaseDateFormatter)
    } catch (e: DateTimeParseException) {
        Log.w(TAG, "Failed to parse favorite release date", e)
        null
    }
}

internal data class AllFavoriteReleasesFetch(
    val allItems: List<ReleaseSummary>,
    val favoriteSeriesCount: Int,
    val isComplete: Boolean = true,
)

internal class FavoriteReleasesLoader(
    private val httpClient: LostFilmHttpClient,
    private val mirror: LostFilmBaseUrl,
    private val clock: () -> Long,
    private val cacheMutex: Mutex,
    private val parserDispatcher: CoroutineDispatcher,
    private val currentGeneration: () -> Long,
) {
    private val seasons = SingleFlight<Pair<ReadContext, String>, String>()
    private val favoriteSeriesParser = LostFilmFavoriteSeriesParser(mirror::get)
    private val seasonEpisodesParser = LostFilmSeasonEpisodesParser(mirror::get)
    private val detailsParser = LostFilmDetailsParser(mirror::get)
    private val favoriteRefreshRequests = RequestAdmission(
        limit = FAVORITE_SERIES_LOAD_CONCURRENCY,
        reserveSlots = false,
    )
    private val favoriteSeriesRoute = "/my/type_1"

    // Watched marks cache in memory to avoid repetitive AJAX network hits
    private val watchedMarksCache = ConcurrentHashMap<String, WatchedMarksCacheEntry>()

    private data class WatchedMarksCacheEntry(
        val watchedIds: Set<String>,
        val coveredIds: Set<String>,
        val removedIds: Set<String> = emptySet(),
        val fetchedAt: Long,
    )

    // Cache of "released today" checks to avoid repetitive detail requests on every refresh
    private val publishedTodayCache = ConcurrentHashMap<String, PublishedTodayCacheEntry>()

    private data class PublishedTodayCacheEntry(
        val published: Boolean,
        val checkedDate: LocalDate,
        val fetchedAt: Long,
    )

    private data class SeriesLoadResult(val items: List<ReleaseSummary>, val loaded: Boolean)

    // Called under the repository's session lock, shared with cache reads and writes.
    fun clearCaches() {
        watchedMarksCache.clear()
        publishedTodayCache.clear()
    }

    // Episode IDs are unique across series. Keep the original coverage and expiry.
    fun updateWatched(id: String, watched: Boolean) {
        watchedMarksCache.forEach { (serialId, entry) ->
            if (id in entry.coveredIds || id in entry.watchedIds || id in entry.removedIds) {
                val ids = if (watched) entry.watchedIds + id else entry.watchedIds - id
                // A season page may still contain the old checked flag after an unmark.
                val removed = if (watched) entry.removedIds - id else entry.removedIds + id
                watchedMarksCache[serialId] = entry.copy(watchedIds = ids, removedIds = removed)
            }
        }
    }

    suspend fun loadSeries(): List<FavoriteSeriesRef> {
        val html = httpClient.fetchAccountPage(favoriteSeriesRoute)
        return withContext(parserDispatcher) { favoriteSeriesParser.parse(html) }
    }

    suspend fun fetch(
        generation: Long,
        previouslyWatched: Set<String>,
        batch: FavoriteReleaseBatch,
        onPartial: suspend (AllFavoriteReleasesFetch) -> Unit,
    ): AllFavoriteReleasesFetch? = coroutineScope {
        val favoriteSeries = favoriteRefreshRequests.execute { loadSeries() }
        if (favoriteSeries.isEmpty()) {
            return@coroutineScope AllFavoriteReleasesFetch(emptyList(), 0)
        }
        val fetchedAt = clock()
        val today = currentFavoriteReleaseDate()
        launch { batch.publish(onPartial) }
        try {
            val results = favoriteSeries.map { series ->
                async {
                    val result = favoriteRefreshRequests.execute {
                        loadSeriesEpisodes(series, fetchedAt, generation, previouslyWatched)
                    }
                    batch.add(result.items, favoriteSeries.size, today)
                    result
                }
            }.awaitAll()
            buildFeed(results, today, generation, batch)
        } finally {
            batch.finish()
        }
    }

    private suspend fun loadSeriesEpisodes(
        series: FavoriteSeriesRef,
        fetchedAt: Long,
        generation: Long,
        previouslyWatched: Set<String>,
    ): SeriesLoadResult {
        if (generation != currentGeneration()) return SeriesLoadResult(emptyList(), loaded = false)
        val seasonsUrl = "${series.seriesUrl.trimEnd('/')}/seasons"
        val html = try {
            val context = ReadContext(mirror.selection, generation, authenticated = true)
            seasons.readPage(context, seasonsUrl) { httpClient.fetchDetails(seasonsUrl) }
        } catch (e: IOException) {
            Log.w(TAG, "Failed to fetch seasons page for favorite series", e)
            return SeriesLoadResult(emptyList(), loaded = false)
        }

        val page = withContext(parserDispatcher) {
            seasonEpisodesParser.parseFavoriteSeasons(
                html = html,
                series = series,
                fetchedAt = fetchedAt,
                maxEpisodesPerSeason = FAVORITE_RELEASES_MAX_EPISODES_PER_SEASON,
                maxSeasons = FAVORITE_RELEASES_MAX_SEASONS_PER_SERIES,
            )
        }

        val serialId = page.serialId
        val unchecked = page.items
        val episodeIds = page.episodeIdsByUrl
        val marks = if (serialId != null && unchecked.isNotEmpty() && episodeIds != null) {
            val requiredIds = unchecked.mapNotNull { item -> episodeIds[item.detailsUrl] }.toSet()
            getOrFetchWatchedMarks(serialId, seasonsUrl, series.seriesUrl, generation, requiredIds)
        } else {
            null
        }
        val items = when {
            marks == null -> unchecked.map { item ->
                if (item.detailsUrl in previouslyWatched) item.copy(isWatched = true) else item
            }
            else -> page.withWatchedIds(marks.watchedIds, marks.removedIds)
        }
        return SeriesLoadResult(
            items = items,
            loaded = episodeIds != null && (unchecked.isEmpty() || marks != null),
        )
    }

    private suspend fun buildFeed(
        seriesResults: List<SeriesLoadResult>,
        today: LocalDate,
        generation: Long,
        batch: FavoriteReleaseBatch,
    ): AllFavoriteReleasesFetch? {
        val loadedAnySeasonPage = seriesResults.any { it.loaded }
        val rawItems = seriesResults
            .flatMap { it.items }
            .distinctBy { it.detailsUrl }

        val todaysItems = rawItems.filter { batch.date(it) == today }
        data class TodayCheckResult(val detailsUrl: String, val published: Boolean?)
        val todayChecks = coroutineScope {
            todaysItems.map { item ->
                async {
                    favoriteRefreshRequests.execute {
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
        val allItems = rawItems.filter { item ->
            item.detailsUrl in publishedToday || batch.confirmed(item, today)
        }

        if (!loadedAnySeasonPage && rawItems.isEmpty()) {
            return null
        }

        return AllFavoriteReleasesFetch(
            allItems = allItems,
            favoriteSeriesCount = seriesResults.size,
            isComplete = seriesResults.all { it.loaded } && !hasIncompleteTodayCheck,
        )
    }

    private suspend fun getOrFetchWatchedMarks(
        serialId: String,
        refererUrl: String,
        seriesUrl: String,
        generation: Long,
        requiredIds: Set<String>,
    ): WatchedMarksCacheEntry? {
        val now = clock()
        val cacheEntry = cacheMutex.withLock {
            if (generation != currentGeneration()) return null
            watchedMarksCache[serialId]
        }
        val cacheFresh = cacheEntry != null &&
            now - cacheEntry.fetchedAt < WATCHED_MARKS_TTL_MS &&
            cacheEntry.coveredIds.containsAll(requiredIds)
        if (cacheFresh) return cacheEntry
        val fetched = fetchWatchedMarks(serialId, refererUrl, seriesUrl, requiredIds) ?: return null
        val entry = WatchedMarksCacheEntry(
            watchedIds = fetched,
            coveredIds = requiredIds,
            fetchedAt = now,
        )
        cacheMutex.withLock {
            if (generation == currentGeneration()) watchedMarksCache[serialId] = entry
        }
        return entry
    }

    private suspend fun fetchWatchedMarks(
        serialId: String,
        refererUrl: String,
        seriesUrl: String,
        requiredIds: Set<String>,
    ): Set<String>? {
        val ajaxMarks = try {
            seasonEpisodesParser.parseWatchedEpisodeIds(
                httpClient.fetchSeasonWatchedEpisodeMarks(refererUrl, serialId),
            )
        } catch (e: IOException) {
            Log.w(TAG, "Failed to fetch watched marks for serialId=$serialId", e)
            null
        }
        return ajaxMarks?.takeIf { it.isNotEmpty() } ?: try {
            val rootHtml = httpClient.fetchDetails(seriesUrl)
            val marks = withContext(parserDispatcher) {
                seasonEpisodesParser.parseWatchMarksFromPage(rootHtml)
            }
            marks.filterValues { it }.keys.takeIf {
                requiredIds.isNotEmpty() && marks.keys.containsAll(requiredIds)
            }
        } catch (e: IOException) {
            Log.w(TAG, "Failed to fetch watched state from series root page", e)
            null
        } ?: ajaxMarks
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
        val cacheEntry = cacheMutex.withLock {
            if (generation != currentGeneration()) return@withLock null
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
                withContext(parserDispatcher) {
                    detailsParser.parsePlayEpisodeId(detailsHtml) != null
                }
            } catch (e: IOException) {
                Log.w(TAG, "Failed to check if favorite release is published today", e)
                null
            }
            if (published != null) {
                cacheMutex.withLock {
                    if (generation == currentGeneration()) {
                        publishedTodayCache[detailsUrl] =
                            PublishedTodayCacheEntry(published, today, clock())
                    }
                }
            }
            published
        }
    }
}
