package com.kraat.lostfilmnewtv.data.repository

import android.util.Log
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.db.PageCacheMetadataEntity
import com.kraat.lostfilmnewtv.data.db.ReleaseDao
import com.kraat.lostfilmnewtv.data.db.ReleaseSummaryEntity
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
import dagger.Lazy
import java.io.IOException
import java.util.TreeMap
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
internal const val NEW_RELEASES_ROOM_FRESH_MS = 30 * 60 * 1000L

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
    private val favorites: Lazy<FavoritesRepository>,
) {
    private val pageVersions = PageVersions()
    private val pages = SingleFlight<Triple<ReadContext, Int, Any>, PageState.Content>()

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
            fetchAndPersistPage(pageNumber)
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

        // Предыдущие страницы уже на экране. При промахе читаем их только
        // при сборке результата или при восстановлении после ошибки.
        val version = pageVersions.version(pageNumber)
        val info = releaseDao.getFeedPageInfo(pageNumber)
        val cachedItems = if (info != null) {
            releaseDao.getSummariesUpToPage(pageNumber).toSummaryModels()
        } else {
            emptyList()
        }
        if (cachedItems.isNotEmpty()) {
            val fetchedAt = info?.fetchedAt
            val cacheFresh = fetchedAt != null &&
                version === pageVersions.version(pageNumber) &&
                clock() - fetchedAt in 0 until NEW_RELEASES_ROOM_FRESH_MS &&
                cachedItems.none {
                    it.pageNumber == pageNumber &&
                        hasLegacyArtwork(it.posterUrl, it.backdropUrl, mirror.get())
                }
            emit(
                PageState.Content(
                    pageNumber = pageNumber,
                    items = cachedItems,
                    hasNextPage = info?.hasNextPage ?: true,
                    isStale = !cacheFresh,
                    fetchedAt = fetchedAt,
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

        emit(fetchedPage)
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
        val pageNumber = key.page
        val context = key.context
        val sort = key.sort
        val status = key.status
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

    private suspend fun fetchAndPersistPage(pageNumber: Int): PageState.Content {
        val context = readContext()
        val version = pageVersions.version(pageNumber)
        return pages.read(Triple(context, pageNumber, version)) {
            fetchPage(pageNumber, context, version)
        }
    }

    private suspend fun fetchPage(
        pageNumber: Int,
        context: ReadContext,
        version: Any,
    ): PageState.Content {
        val session = favorites.get().sessionRevision
        val fetchedAt = clock()
        val html = anonymousHttpClient.fetchNewPage(pageNumber)
        val (parsedItems, markers, pageHasNext) = withContext(Dispatchers.Default) {
            listParser.parsePage(html, pageNumber, fetchedAt, context.authenticated)
        }
        val watchedStateByUrl = fetchWatchedStateByUrl(pageNumber, markers)
        val watchedStateComplete = markers.all { it.detailsUrl in watchedStateByUrl }
        context.checkCurrent(readContext())
        var itemsToPersist = parsedItems.distinctBy { it.detailsUrl }
        var prefix = emptyList<ReleaseSummaryEntity>()
        val saved = favorites.get().writeForSession(session) {
            if (version !== pageVersions.version(pageNumber)) throw IOException("Feed changed")
            val previous = releaseDao.getPageSummaries(pageNumber)
            itemsToPersist = releaseDao.excludeEarlierPages(pageNumber, itemsToPersist)
            val changed = previous.map { it.detailsUrl } != itemsToPersist.map { it.detailsUrl }
            val watched = previous.associate { it.detailsUrl to it.isWatched }
            itemsToPersist = itemsToPersist.map { item ->
                val marked = watchedStateByUrl[item.detailsUrl]
                    ?: (item.isWatched || watched[item.detailsUrl] == true)
                item.copy(isWatched = marked)
            }
            // Не объединяем новые запросы с уже запущенными для старых границ.
            if (changed) {
                pageVersions.invalidateAfter(pageNumber)
            }
            releaseDao.replacePage(
                pageNumber = pageNumber,
                summaries = itemsToPersist.toSummaryEntities(),
                expireFollowingAt = if (changed) fetchedAt - NEW_RELEASES_ROOM_FRESH_MS else null,
                metadata = PageCacheMetadataEntity(
                    pageNumber = pageNumber,
                    fetchedAt = if (watchedStateComplete) {
                        fetchedAt
                    } else {
                        fetchedAt -
                            NEW_RELEASES_ROOM_FRESH_MS
                    },
                    itemCount = itemsToPersist.size,
                    hasNextPage = pageHasNext,
                ),
            )
            // Берём предыдущие страницы под той же блокировкой, пока другая
            // запись не сдвинула границу. Новая страница уже есть в памяти.
            if (pageNumber > 1) prefix = releaseDao.getSummariesUpToPage(pageNumber - 1)
        }
        if (!saved) throw IOException("Account changed")
        return PageState.Content(
            pageNumber = pageNumber,
            items = buildList(prefix.size + itemsToPersist.size) {
                prefix.mapTo(this) { it.toModel() }
                addAll(itemsToPersist)
            },
            hasNextPage = pageHasNext,
            fetchedAt = fetchedAt,
            isStale = false,
        )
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
                isStale = now - cachedMetadata.fetchedAt !in 0 until NEW_RELEASES_ROOM_FRESH_MS,
                fetchedAt = cachedMetadata.fetchedAt,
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
}

private class PageVersions {
    private val versions = TreeMap<Int, Any>()

    fun version(number: Int) = synchronized(versions) { versions.getOrPut(number) { Any() } }

    fun invalidateAfter(number: Int) = synchronized(versions) {
        versions.tailMap(number, false).clear()
    }
}

// При пересечении страниц не переносим карточку с уже открытой предыдущей страницы.
private suspend fun ReleaseDao.excludeEarlierPages(
    pageNumber: Int,
    items: List<ReleaseSummary>,
): List<ReleaseSummary> {
    if (pageNumber <= 1 || items.isEmpty()) return items
    val earlier = earlierPageUrls(pageNumber, items.map { it.detailsUrl })
    return items.filterNot { it.detailsUrl in earlier }
}
