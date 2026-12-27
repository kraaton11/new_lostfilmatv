package com.kraat.lostfilmnewtv.data.repository

import android.util.Log
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.db.PageCacheMetadataEntity
import com.kraat.lostfilmnewtv.data.db.ReleaseDao
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.network.LostFilmConcurrencyLimits.WATCHED_MARKS_LOAD_CONCURRENCY
import com.kraat.lostfilmnewtv.data.network.LostFilmHttpClient
import com.kraat.lostfilmnewtv.data.network.MOVIES_PAGE_SIZE
import com.kraat.lostfilmnewtv.data.network.SERIES_CATALOG_PAGE_SIZE
import com.kraat.lostfilmnewtv.data.parser.LostFilmListParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmSeasonEpisodesParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmSeriesCatalogParser
import com.kraat.lostfilmnewtv.data.parser.ReleaseWatchMarker
import com.kraat.lostfilmnewtv.data.parser.hasLegacyArtwork
import com.kraat.lostfilmnewtv.data.parser.toSummaryEntities
import com.kraat.lostfilmnewtv.data.parser.toSummaryModels
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

private const val TAG = "LostFilmRepository"

// How long a Room-persisted new releases page stays fresh. While the cache is fresh,
// observePage skips the network request and serves data directly from Room.
private const val NEW_RELEASES_ROOM_FRESH_MS = 30 * 60 * 1000L

private data class FetchedPage(val items: List<ReleaseSummary>, val hasNextPage: Boolean)

internal class ReleaseFeedLoader(
    private val strings: AppStrings,
    private val httpClient: LostFilmHttpClient,
    private val anonymousHttpClient: LostFilmHttpClient,
    private val releaseDao: ReleaseDao,
    private val listParser: LostFilmListParser,
    private val mirror: LostFilmBaseUrl,
    private val seasonEpisodesParser: LostFilmSeasonEpisodesParser,
    private val seriesCatalogParser: LostFilmSeriesCatalogParser,
    private val clock: () -> Long,
    private val cleanupExpiredDataIfNeeded: suspend () -> Unit,
    private val readContext: suspend () -> ReadContext,
) {
    private val pages = SingleFlight<Pair<ReadContext, Int>, FetchedPage>()
    private val movies = SingleFlight<Triple<ReadContext, Int, CatalogSort>, PageState>()
    private val series = SingleFlight<CatalogKey, PageState>()

    private data class CatalogKey(
        val context: ReadContext,
        val page: Int,
        val sort: CatalogSort,
        val status: SeriesStatus,
    )

    suspend fun loadPage(pageNumber: Int): PageState {
        cleanupExpiredDataIfNeeded()

        return try {
            val fetchedPage = fetchAndPersistPage(pageNumber)

            val pageItems = if (pageNumber > 1) {
                releaseDao.getSummariesUpToPage(pageNumber).toSummaryModels()
            } else {
                fetchedPage.items
            }

            PageState.Content(
                pageNumber = pageNumber,
                items = pageItems,
                hasNextPage = fetchedPage.hasNextPage,
                isStale = false,
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: IOException) {
            fallbackPageState(pageNumber, exception)
        } catch (exception: IllegalStateException) {
            fallbackPageState(pageNumber, exception)
        }
    }

    fun observePage(pageNumber: Int): Flow<PageState> = flow {
        cleanupExpiredDataIfNeeded()

        // 1. Сначала отдаём кэш из Room (если он есть), без обращения к сети.
        //    Скелетон в HomeScreen не показывается, если items непустые и isInitialLoading=false —
        //    поэтому в HomeViewModel на cache-эмиссии нужно одновременно сбросить этот флаг
        //    и fullScreenErrorMessage, иначе UI решит, что данных нет.
        val cachedItems = releaseDao.getSummariesUpToPage(pageNumber).toSummaryModels()
        if (cachedItems.isNotEmpty()) {
            val metadata = releaseDao.getPageMetadata(pageNumber)
            val cacheFresh = metadata != null &&
                (clock() - metadata.fetchedAt) < NEW_RELEASES_ROOM_FRESH_MS &&
                cachedItems.none {
                    it.pageNumber == pageNumber &&
                        hasLegacyArtwork(it.posterUrl, it.backdropUrl, mirror.get())
                }
            emit(
                PageState.Content(
                    pageNumber = pageNumber,
                    items = cachedItems,
                    hasNextPage = metadata?.hasNextPage ?: true,
                    isStale = !cacheFresh,
                ),
            )
            // Если кэш свежий — пропускаем сетевой запрос.
            if (cacheFresh) return@flow
        }

        val fetchedPage = try {
            fetchAndPersistPage(pageNumber)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: IOException) {
            emit(fallbackPageState(pageNumber, exception))
            return@flow
        } catch (exception: IllegalStateException) {
            emit(fallbackPageState(pageNumber, exception))
            return@flow
        }

        val currentItems = releaseDao.getSummariesUpToPage(pageNumber).toSummaryModels()
        emit(
            PageState.Content(
                pageNumber = pageNumber,
                items = currentItems,
                hasNextPage = fetchedPage.hasNextPage,
                isStale = false,
            ),
        )
    }

    suspend fun loadMovies(pageNumber: Int, sort: CatalogSort): PageState =
        movies.read(Triple(readContext(), pageNumber, sort)) { fetchMovies(pageNumber, sort) }

    private suspend fun fetchMovies(pageNumber: Int, sort: CatalogSort): PageState {
        cleanupExpiredDataIfNeeded()

        return try {
            val fetchedAt = clock()
            val html = anonymousHttpClient.fetchMoviesPage(pageNumber, sort)
            val parsedItems = withContext(Dispatchers.Default) {
                listParser.parse(
                    html = html,
                    pageNumber = pageNumber,
                    fetchedAt = fetchedAt,
                )
            }
            PageState.Content(
                pageNumber = pageNumber,
                items = parsedItems,
                hasNextPage = parsedItems.size >= MOVIES_PAGE_SIZE,
                isStale = false,
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: IOException) {
            PageState.Error(
                pageNumber = pageNumber,
                message = strings.loadError(exception, R.string.movies_load_failed),
            )
        } catch (exception: IllegalStateException) {
            PageState.Error(
                pageNumber = pageNumber,
                message = strings.loadError(exception, R.string.movies_load_failed),
            )
        }
    }

    suspend fun loadSeriesCatalog(
        pageNumber: Int,
        sort: CatalogSort,
        status: SeriesStatus,
    ): PageState {
        val key = CatalogKey(readContext(), pageNumber, sort, status)
        return series.read(key) { fetchCatalog(key) }
    }

    private suspend fun fetchCatalog(key: CatalogKey): PageState {
        val (context, pageNumber, sort, status) = key
        return try {
            val fetchedAt = clock()
            if (status == SeriesStatus.Favorites && !context.authenticated) {
                return PageState.Error(
                    pageNumber = pageNumber,
                    message = strings[R.string.favorites_login],
                    retryable = false,
                    loginRequired = true,
                )
            }
            val client = if (status == SeriesStatus.Favorites) httpClient else anonymousHttpClient
            val json = client.fetchSeriesCatalogPage(pageNumber, sort, status)
            if (status == SeriesStatus.Favorites) context.checkCurrent(readContext())
            val parsedItems = withContext(Dispatchers.Default) {
                seriesCatalogParser.parseSearchJson(
                    json = json,
                    pageNumber = pageNumber,
                    fetchedAt = fetchedAt,
                    favoritesOnly = status == SeriesStatus.Favorites,
                )
            }
            PageState.Content(
                pageNumber = pageNumber,
                items = parsedItems,
                hasNextPage = parsedItems.size >= SERIES_CATALOG_PAGE_SIZE,
                isStale = false,
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: IOException) {
            PageState.Error(
                pageNumber = pageNumber,
                message = strings.loadError(exception, R.string.series_catalog_load_failed),
            )
        } catch (exception: IllegalStateException) {
            PageState.Error(
                pageNumber = pageNumber,
                message = strings.loadError(exception, R.string.series_catalog_load_failed),
            )
        } catch (_: RuntimeException) {
            // Парсинг JSON каталога кидает runtime-исключения на битой вёрстке:
            // это не сетевая ошибка, повтор бессмысленен.
            PageState.Error(
                pageNumber = pageNumber,
                message = strings[R.string.series_catalog_load_failed],
                retryable = false,
            )
        }
    }

    private suspend fun fetchAndPersistPage(pageNumber: Int): FetchedPage {
        val context = readContext()
        return pages.read(context to pageNumber) { fetchPage(pageNumber, context) }
    }

    private suspend fun fetchPage(pageNumber: Int, context: ReadContext): FetchedPage {
        val fetchedAt = clock()
        val html = anonymousHttpClient.fetchNewPage(pageNumber)
        val (parsedItems, markers, pageHasNext) = withContext(Dispatchers.Default) {
            listParser.parsePage(html, pageNumber, fetchedAt, context.authenticated)
        }
        val watchedStateByUrl = fetchWatchedStateByUrl(pageNumber, markers)
        val itemsToPersist = mergeWatchedState(pageNumber, parsedItems, watchedStateByUrl)
        val watchedStateComplete = markers.all { it.detailsUrl in watchedStateByUrl }
        context.checkCurrent(readContext())
        releaseDao.replacePage(
            pageNumber = pageNumber,
            summaries = itemsToPersist.toSummaryEntities(),
            metadata = PageCacheMetadataEntity(
                pageNumber = pageNumber,
                fetchedAt = if (watchedStateComplete) {
                    fetchedAt
                } else {
                    fetchedAt -
                        NEW_RELEASES_ROOM_FRESH_MS
                },
                itemCount = parsedItems.size,
                hasNextPage = pageHasNext,
            ),
        )
        return FetchedPage(items = itemsToPersist, hasNextPage = pageHasNext)
    }

    private suspend fun fallbackPageState(pageNumber: Int, exception: Exception): PageState {
        val now = clock()
        val cachedMetadata = releaseDao.getPageMetadata(pageNumber)
        val message = strings.loadError(
            exception,
            if (pageNumber > 1) {
                R.string.next_page_load_failed
            } else {
                R.string.new_releases_load_failed
            },
        )

        if (cachedMetadata != null && now - cachedMetadata.fetchedAt < RETENTION_WINDOW_MS) {
            val cachedItems = releaseDao.getSummariesUpToPage(pageNumber).toSummaryModels()
            return PageState.Content(
                pageNumber = pageNumber,
                items = cachedItems,
                hasNextPage = cachedMetadata.hasNextPage,
                isStale = now - cachedMetadata.fetchedAt >= NEW_RELEASES_ROOM_FRESH_MS,
                pagingErrorMessage = message.takeIf { pageNumber > 1 },
                refreshErrorMessage = message.takeIf { pageNumber == 1 },
            )
        }

        if (pageNumber > 1) {
            val previousItems = releaseDao.getSummariesUpToPage(pageNumber - 1).toSummaryModels()
            if (previousItems.isNotEmpty()) {
                return PageState.Content(
                    pageNumber = pageNumber - 1,
                    items = previousItems,
                    hasNextPage = true,
                    isStale = false,
                    pagingErrorMessage = message,
                )
            }
        }

        return PageState.Error(
            pageNumber = pageNumber,
            message = message,
        )
    }

    private suspend fun mergeWatchedState(
        pageNumber: Int,
        parsedItems: List<ReleaseSummary>,
        watchedStateByUrl: Map<String, Boolean>,
    ): List<ReleaseSummary> {
        val itemsWithRemoteState = parsedItems.map { item ->
            watchedStateByUrl[item.detailsUrl]
                ?.let { isWatched -> item.copy(isWatched = isWatched) }
                ?: item
        }

        return preserveWatchedState(
            pageNumber = pageNumber,
            parsedItems = itemsWithRemoteState,
            skipDetailsUrls = watchedStateByUrl.keys,
        )
    }

    private suspend fun fetchWatchedStateByUrl(
        pageNumber: Int,
        watchMarkers: List<ReleaseWatchMarker>,
    ): Map<String, Boolean> {
        if (watchMarkers.isEmpty()) {
            return emptyMap()
        }

        val refererUrl = if (pageNumber <= 1) {
            "${mirror.get()}/new/"
        } else {
            "${mirror.get()}/new/page_$pageNumber"
        }
        // Watched-marker AJAX calls are per serial id, so cap them independently.
        val watchedMarksSemaphore = Semaphore(WATCHED_MARKS_LOAD_CONCURRENCY)
        val watchedIdsBySerialId = coroutineScope {
            watchMarkers
                .map { it.serialId }
                .distinct()
                .map { serialId ->
                    async {
                        watchedMarksSemaphore.withPermit {
                            serialId to try {
                                seasonEpisodesParser.parseWatchedEpisodeIds(
                                    httpClient.fetchSeasonWatchedEpisodeMarks(
                                        refererUrl = refererUrl,
                                        serialId = serialId,
                                    ),
                                )
                            } catch (e: IOException) {
                                Log.w(TAG, "Failed to fetch watched marks for new releases page", e)
                                null
                            }
                        }
                    }
                }
                .awaitAll()
                .toMap()
        }

        return watchMarkers.mapNotNull { marker ->
            watchedIdsBySerialId[marker.serialId]?.let { watchedIds ->
                marker.detailsUrl to watchedIds.contains(marker.episodeId)
            }
        }.toMap()
    }

    private suspend fun preserveWatchedState(
        pageNumber: Int,
        parsedItems: List<com.kraat.lostfilmnewtv.data.model.ReleaseSummary>,
        skipDetailsUrls: Set<String> = emptySet(),
    ): List<com.kraat.lostfilmnewtv.data.model.ReleaseSummary> {
        val existingWatchedByUrl = releaseDao.getPageSummaries(pageNumber)
            .associate { entity -> entity.detailsUrl to entity.isWatched }
        return parsedItems.map { item ->
            if (item.detailsUrl !in skipDetailsUrls &&
                existingWatchedByUrl[item.detailsUrl] == true
            ) {
                item.copy(isWatched = true)
            } else {
                item
            }
        }
    }
}
