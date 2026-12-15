package com.kraat.lostfilmnewtv.data.repository

import android.util.Log
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.network.LostFilmConcurrencyLimits.FAVORITE_SERIES_LOAD_CONCURRENCY
import com.kraat.lostfilmnewtv.data.network.LostFilmHttpClient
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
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
    private val currentGeneration: () -> Long,
) {
    private val favoriteSeriesParser = LostFilmFavoriteSeriesParser(mirror::get)
    private val seasonEpisodesParser = LostFilmSeasonEpisodesParser(mirror::get)
    private val detailsParser = LostFilmDetailsParser(mirror::get)
    private val favoriteRefreshRequests = Semaphore(FAVORITE_SERIES_LOAD_CONCURRENCY)
    private val favoriteSeriesRoute = "/my/type_1"

    // Watched marks cache in memory to avoid repetitive AJAX network hits
    private val watchedMarksCache = ConcurrentHashMap<String, WatchedMarksCacheEntry>()

    private data class WatchedMarksCacheEntry(
        val watchedIds: Set<String>,
        val coveredIds: Set<String>,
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

    suspend fun loadSeries(): List<FavoriteSeriesRef> =
        favoriteSeriesParser.parse(httpClient.fetchAccountPage(favoriteSeriesRoute))

    suspend fun fetch(
        generation: Long,
        previouslyWatched: Set<String>,
        onPartial: suspend (items: List<ReleaseSummary>, favoriteSeriesCount: Int) -> Unit,
    ): AllFavoriteReleasesFetch? {
        val favoriteSeries = favoriteRefreshRequests.withPermit { loadSeries() }
        if (favoriteSeries.isEmpty()) {
            return AllFavoriteReleasesFetch(allItems = emptyList(), favoriteSeriesCount = 0)
        }
        val fetchedAt = clock()
        val today = currentFavoriteReleaseDate()
        val accumulatedMutex = Mutex()
        var accumulatedItems: List<ReleaseSummary> = emptyList()
        val seriesResults = coroutineScope {
            favoriteSeries.map { series ->
                async {
                    favoriteRefreshRequests.withPermit {
                        val result =
                            loadSeriesEpisodes(series, fetchedAt, generation, previouslyWatched)
                        val confirmed = result.items.filter {
                            it.releaseDateRu.isBlank() ||
                                parseFavoriteReleaseDate(it.releaseDateRu)?.isBefore(today) == true
                        }
                        if (confirmed.isNotEmpty()) {
                            accumulatedMutex.withLock {
                                accumulatedItems =
                                    (accumulatedItems + confirmed).distinctBy { it.detailsUrl }
                                onPartial(accumulatedItems, favoriteSeries.size)
                            }
                        }
                        result
                    }
                }
            }.awaitAll()
        }
        return buildFeed(seriesResults, today, generation)
    }

    private suspend fun loadSeriesEpisodes(
        series: FavoriteSeriesRef,
        fetchedAt: Long,
        generation: Long,
        previouslyWatched: Set<String>,
    ): SeriesLoadResult {
        val seasonsUrl = "${series.seriesUrl.trimEnd('/')}/seasons"
        val html = try {
            httpClient.fetchDetails(seasonsUrl)
        } catch (e: IOException) {
            Log.w(TAG, "Failed to fetch seasons page for favorite series", e)
            return SeriesLoadResult(emptyList(), loaded = false)
        }

        suspend fun parseEpisodes(watchedIds: Set<String>) = withContext(Dispatchers.Default) {
            seasonEpisodesParser.parse(
                html = html,
                series = series,
                fetchedAt = fetchedAt,
                watchedEpisodeIds = watchedIds,
                maxEpisodesPerSeason = FAVORITE_RELEASES_MAX_EPISODES_PER_SEASON,
                maxSeasons = FAVORITE_RELEASES_MAX_SEASONS_PER_SERIES,
            )
        }

        val serialId = seasonEpisodesParser.parseSerialId(html)
        val unchecked = parseEpisodes(emptySet())
        val episodeIds = seasonEpisodesParser.parseSeasonEpisodeIdsByUrl(html)
        val watchedIds = if (serialId != null && unchecked.isNotEmpty() && episodeIds != null) {
            val requiredIds = unchecked.mapNotNull { item -> episodeIds[item.detailsUrl] }.toSet()
            getOrFetchWatchedMarks(serialId, seasonsUrl, series.seriesUrl, generation, requiredIds)
        } else {
            null
        }
        val items = when {
            watchedIds == null -> unchecked.map { item ->
                if (item.detailsUrl in previouslyWatched) item.copy(isWatched = true) else item
            }
            watchedIds.isEmpty() -> unchecked
            else -> parseEpisodes(watchedIds)
        }
        return SeriesLoadResult(
            items = items,
            loaded = episodeIds != null && (unchecked.isEmpty() || watchedIds != null),
        )
    }

    private suspend fun buildFeed(
        seriesResults: List<SeriesLoadResult>,
        today: LocalDate,
        generation: Long,
    ): AllFavoriteReleasesFetch? {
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
    ): Set<String>? {
        val now = clock()
        val cacheEntry = cacheMutex.withLock {
            if (generation != currentGeneration()) return null
            watchedMarksCache[serialId]
        }
        val cacheFresh = cacheEntry != null &&
            now - cacheEntry.fetchedAt < WATCHED_MARKS_TTL_MS &&
            cacheEntry.coveredIds.containsAll(requiredIds)
        return if (cacheFresh) {
            cacheEntry.watchedIds
        } else {
            val fetched = fetchWatchedMarks(serialId, refererUrl, seriesUrl, requiredIds)
            if (fetched != null) {
                cacheMutex.withLock {
                    if (generation == currentGeneration()) {
                        watchedMarksCache[serialId] = WatchedMarksCacheEntry(
                            watchedIds = fetched,
                            coveredIds = requiredIds,
                            fetchedAt = now,
                        )
                    }
                }
            }
            fetched
        }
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
            val marks = seasonEpisodesParser.parseWatchMarksFromPage(rootHtml)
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
                detailsParser.parsePlayEpisodeId(detailsHtml) != null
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
