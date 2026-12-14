package com.kraat.lostfilmnewtv.data.repository

import android.util.Log
import android.util.LruCache
import com.kraat.lostfilmnewtv.data.db.ReleaseDao
import com.kraat.lostfilmnewtv.data.db.ReleaseDetailsEntity
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.FavoriteMetadata
import com.kraat.lostfilmnewtv.data.model.MovieMetadata
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.network.LostFilmHttpClient
import com.kraat.lostfilmnewtv.data.parser.LOSTFILM_OVERVIEW_SOURCE
import com.kraat.lostfilmnewtv.data.parser.LostFilmDetailsParser
import com.kraat.lostfilmnewtv.data.parser.hasLegacyArtwork
import com.kraat.lostfilmnewtv.data.parser.lostFilmArtworkPath
import com.kraat.lostfilmnewtv.data.parser.resolveUrl
import com.kraat.lostfilmnewtv.data.parser.toEntity
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val TAG = "LostFilmRepository"

private const val FRESH_WINDOW_MS = 6 * 60 * 60 * 1000L

private const val DETAILS_RETRY_DELAY_MS = 15 * 60 * 1000L
private const val DETAILS_REFRESH_LOCK_COUNT = 32

private fun seriesFavoritePageRegex(baseUrl: String) =
    Regex("""${Regex.escape(baseUrl)}/series/([^/]+)/season_\d+/episode_\d+/?""")

internal class ReleaseDetailsLoader(
    private val httpClient: LostFilmHttpClient,
    private val releaseDao: ReleaseDao,
    private val detailsParser: LostFilmDetailsParser,
    private val mirror: LostFilmBaseUrl,
    private val hasAuthenticatedSession: suspend () -> Boolean,
    private val clock: () -> Long,
    private val cleanupExpiredDataIfNeeded: suspend () -> Unit,
) {
    private val torrents = ReleaseTorrentLoader(
        httpClient,
        releaseDao,
        detailsParser,
        mirror,
        hasAuthenticatedSession,
    )
    private val moviePreviewMetadata = LruCache<String, MovieMetadata>(64)

    private val failedRefreshes = LruCache<String, Long>(128)
    private val refreshLocks = List(DETAILS_REFRESH_LOCK_COUNT) { Mutex() }

    fun clearCache() {
        moviePreviewMetadata.evictAll()
        failedRefreshes.evictAll()
    }

    suspend fun refreshStaleDetails(detailsUrl: String): ReleaseDetails? {
        val url = resolveUrl(detailsUrl, mirror.get())
        val lock = refreshLocks[Math.floorMod(url.hashCode(), refreshLocks.size)]
        return lock.withLock {
            val cached = releaseDao.getReleaseDetails(url)?.toModel()
            val now = clock()
            if (cached != null && now - cached.fetchedAt <= FRESH_WINDOW_MS) {
                return@withLock cached.copy(movieMetadata = moviePreviewMetadata.get(url))
            }
            val failedAt = failedRefreshes.get(url)
            if (failedAt != null && now - failedAt in 0 until DETAILS_RETRY_DELAY_MS) {
                return@withLock null
            }

            val refreshed = loadOptionalDetail("Failed to refresh episode details") {
                val html = httpClient.fetchDetails(url)
                val parsed = enrichWithSummaryEpisodeTitle(parseDetails(html, url, clock()))
                if (
                    cached != null &&
                    parsed.playEpisodeId != null &&
                    parsed.playEpisodeId == cached.playEpisodeId
                ) {
                    parsed.copy(torrentLinks = parsed.torrentLinks.ifEmpty { cached.torrentLinks })
                } else {
                    parsed
                }
            }
            if (refreshed == null) {
                failedRefreshes.put(url, clock())
            } else {
                releaseDao.upsertDetails(refreshed.toEntity())
                refreshed.movieMetadata?.let { moviePreviewMetadata.put(url, it) }
                failedRefreshes.remove(url)
            }
            refreshed
        }
    }

    suspend fun loadDetails(detailsUrl: String): DetailsResult {
        val normalizedDetailsUrl = resolveUrl(detailsUrl, mirror.get())
        cleanupExpiredDataIfNeeded()
        val currentCachedDetails = releaseDao.getReleaseDetails(normalizedDetailsUrl)
        val cachedDetails = currentCachedDetails ?: detailsUrl
            .takeIf { it != normalizedDetailsUrl }
            ?.let { releaseDao.getReleaseDetails(it) }
        val now = clock()

        if (
            currentCachedDetails != null &&
            now - currentCachedDetails.fetchedAt <= FRESH_WINDOW_MS &&
            !currentCachedDetails.needsEpisodeOverviewRefresh() &&
            !hasLegacyArtwork(
                currentCachedDetails.posterUrl,
                currentCachedDetails.backdropUrl,
                mirror.get(),
            )
        ) {
            val cachedModel = enrichWithSummaryEpisodeTitle(
                refreshFavoriteMetadataIfNeeded(
                    torrents.refreshCached(currentCachedDetails.toModel()),
                ),
            )
            return DetailsResult.Success(details = cachedModel, isStale = false)
        }

        return try {
            val html = httpClient.fetchDetails(normalizedDetailsUrl)
            val parsed = enrichWithSummaryEpisodeTitle(
                refreshFavoriteMetadataIfNeeded(
                    torrents.enrich(parseDetails(html, normalizedDetailsUrl, now)),
                ),
            )
            releaseDao.upsertDetails(parsed.toEntity())

            DetailsResult.Success(
                details = parsed,
                isStale = false,
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: IOException) {
            if (cachedDetails != null && now - cachedDetails.fetchedAt < RETENTION_WINDOW_MS) {
                DetailsResult.Success(
                    details = enrichWithSummaryEpisodeTitle(cachedDetails.toModel()),
                    isStale = true,
                )
            } else {
                DetailsResult.Error(
                    detailsUrl = normalizedDetailsUrl,
                    message = exception.message ?: "Unable to load details",
                )
            }
        } catch (exception: IllegalStateException) {
            if (cachedDetails != null && now - cachedDetails.fetchedAt < RETENTION_WINDOW_MS) {
                DetailsResult.Success(
                    details = enrichWithSummaryEpisodeTitle(cachedDetails.toModel()),
                    isStale = true,
                )
            } else {
                DetailsResult.Error(
                    detailsUrl = normalizedDetailsUrl,
                    message = exception.message ?: "Unable to load details",
                )
            }
        }
    }

    suspend fun loadDetailsPreview(detailsUrl: String): DetailsResult =
        loadDetailsPreview(detailsUrl, includeMovieMetadata = false)

    suspend fun loadMovieDetailsPreview(detailsUrl: String): DetailsResult =
        loadDetailsPreview(detailsUrl, includeMovieMetadata = true)

    private suspend fun loadDetailsPreview(
        detailsUrl: String,
        includeMovieMetadata: Boolean,
    ): DetailsResult {
        val normalizedDetailsUrl = resolveUrl(detailsUrl, mirror.get())
        cleanupExpiredDataIfNeeded()
        val currentCachedDetails = releaseDao.getReleaseDetails(normalizedDetailsUrl)
        val cachedDetails = currentCachedDetails ?: detailsUrl
            .takeIf { it != normalizedDetailsUrl }
            ?.let { releaseDao.getReleaseDetails(it) }
        val now = clock()
        val metadata = moviePreviewMetadata.get(normalizedDetailsUrl)
        if (
            !includeMovieMetadata &&
            currentCachedDetails != null &&
            now - currentCachedDetails.fetchedAt in (FRESH_WINDOW_MS + 1) until RETENTION_WINDOW_MS
        ) {
            return DetailsResult.Success(
                details = enrichWithSummaryEpisodeTitle(currentCachedDetails.toModel())
                    .copy(movieMetadata = metadata),
                isStale = true,
            )
        }

        val needsMovieMetadata =
            includeMovieMetadata &&
                currentCachedDetails?.kind == ReleaseKind.MOVIE.name &&
                metadata == null

        val reusableDetails = currentCachedDetails?.takeIf {
            now - it.fetchedAt < RETENTION_WINDOW_MS &&
                !it.needsEpisodeOverviewRefresh() &&
                !hasLegacyArtwork(it.posterUrl, it.backdropUrl, mirror.get())
        }
        if (reusableDetails != null && !needsMovieMetadata) {
            return DetailsResult.Success(
                details = enrichWithSummaryEpisodeTitle(
                    reusableDetails.toModel(),
                ).copy(movieMetadata = metadata),
                isStale = now - reusableDetails.fetchedAt > FRESH_WINDOW_MS,
            )
        }

        return try {
            val html = httpClient.fetchDetails(normalizedDetailsUrl)
            val parsed =
                enrichWithSummaryEpisodeTitle(parseDetails(html, normalizedDetailsUrl, now))
            parsed.movieMetadata?.let { moviePreviewMetadata.put(normalizedDetailsUrl, it) }
            if (reusableDetails != null) {
                return DetailsResult.Success(
                    details = enrichWithSummaryEpisodeTitle(reusableDetails.toModel())
                        .copy(movieMetadata = parsed.movieMetadata),
                    isStale = now - reusableDetails.fetchedAt > FRESH_WINDOW_MS,
                )
            }
            val freshDetails = currentCachedDetails?.takeIf {
                now - it.fetchedAt <= FRESH_WINDOW_MS
            }
            val details = if (
                freshDetails != null &&
                freshDetails.needsEpisodeOverviewRefresh() &&
                !hasLegacyArtwork(
                    freshDetails.posterUrl,
                    freshDetails.backdropUrl,
                    mirror.get(),
                )
            ) {
                releaseDao.updateDetailsOverview(
                    normalizedDetailsUrl,
                    parsed.episodeOverviewRu,
                    LOSTFILM_OVERVIEW_SOURCE,
                )
                freshDetails.toModel().copy(
                    episodeOverviewRu = parsed.episodeOverviewRu,
                    episodeOverviewSource = LOSTFILM_OVERVIEW_SOURCE,
                    movieMetadata = parsed.movieMetadata,
                )
            } else {
                releaseDao.upsertDetails(parsed.toEntity())
                parsed
            }
            DetailsResult.Success(
                details = details,
                isStale = now - details.fetchedAt > FRESH_WINDOW_MS,
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: IOException) {
            if (cachedDetails != null && now - cachedDetails.fetchedAt < RETENTION_WINDOW_MS) {
                DetailsResult.Success(
                    details = enrichWithSummaryEpisodeTitle(cachedDetails.toModel()),
                    isStale = true,
                )
            } else {
                DetailsResult.Error(
                    detailsUrl = normalizedDetailsUrl,
                    message = exception.message ?: "Unable to load details",
                )
            }
        } catch (exception: IllegalStateException) {
            if (cachedDetails != null && now - cachedDetails.fetchedAt < RETENTION_WINDOW_MS) {
                DetailsResult.Success(
                    details = enrichWithSummaryEpisodeTitle(cachedDetails.toModel()),
                    isStale = true,
                )
            } else {
                DetailsResult.Error(
                    detailsUrl = normalizedDetailsUrl,
                    message = exception.message ?: "Unable to load details",
                )
            }
        }
    }

    suspend fun loadFeedPreview(detailsUrl: String): ReleaseDetails? {
        val url = resolveUrl(detailsUrl, mirror.get())
        val summary = releaseDao.getSummary(url)?.toModel() ?: return null
        return ReleaseDetails(
            detailsUrl = url,
            kind = summary.kind,
            titleRu = summary.titleRu,
            episodeTitleRu = summary.episodeTitleRu,
            seasonNumber = summary.seasonNumber,
            episodeNumber = summary.episodeNumber,
            releaseDateRu = summary.releaseDateRu,
            posterUrl = summary.posterUrl,
            backdropUrl = summary.backdropUrl,
            fetchedAt = summary.fetchedAt,
            episodeOverviewRu = summary.episodeOverviewRu,
            episodeOverviewSource = summary.episodeOverviewSource,
            originalReleaseYear = summary.originalReleaseYear,
        )
    }

    suspend fun refreshPlayback(details: ReleaseDetails): ReleaseDetails =
        loadOptionalDetail("Failed to refresh cached torrent links") {
            torrents.refreshCached(details)
        } ?: details

    suspend fun refreshDetailsMetadata(details: ReleaseDetails): ReleaseDetails =
        loadOptionalDetail("Failed to refresh favorite metadata") {
            refreshFavoriteMetadataIfNeeded(details)
        } ?: details

    private suspend fun parseDetails(
        html: String,
        detailsUrl: String,
        fetchedAt: Long,
    ): ReleaseDetails {
        val summaryKind = releaseDao.getSummary(detailsUrl)?.kind
        val resolvedKind = when {
            summaryKind != null -> ReleaseKind.valueOf(summaryKind)
            detailsUrl.contains("/movies/") -> ReleaseKind.MOVIE
            else -> ReleaseKind.SERIES
        }

        return withContext(Dispatchers.Default) {
            when (resolvedKind) {
                ReleaseKind.SERIES -> detailsParser.parseSeries(html, detailsUrl, fetchedAt)
                ReleaseKind.MOVIE -> detailsParser.parseMovie(html, detailsUrl, fetchedAt)
            }
        }
    }

    private suspend fun enrichWithSummaryEpisodeTitle(details: ReleaseDetails): ReleaseDetails {
        if (
            details.kind != ReleaseKind.SERIES ||
            (
                details.posterUrl.isNotBlank() &&
                    !details.episodeTitleRu.isNullOrBlank() &&
                    !details.episodeOverviewRu.isNullOrBlank()
                )
        ) {
            return details
        }

        val summary = releaseDao.getSummary(details.detailsUrl) ?: return details

        return details.copy(
            episodeTitleRu = details.episodeTitleRu
                ?: summary.episodeTitleRu?.takeIf { it.isNotBlank() },
            posterUrl = details.posterUrl.ifBlank {
                lostFilmArtworkPath(summary.posterUrl, mirror.get()).orEmpty()
            },
            episodeOverviewRu = details.episodeOverviewRu
                ?: summary.episodeOverviewRu?.takeIf {
                    summary.episodeOverviewSource == null &&
                        it.isNotBlank()
                },
        )
    }

    private suspend fun refreshFavoriteMetadataIfNeeded(details: ReleaseDetails): ReleaseDetails {
        val needsFavoriteMetadata = hasAuthenticatedSession() &&
            (details.favoriteTargetId == null || details.isFavorite == null)
        val needsSeriesStatus =
            details.kind == ReleaseKind.SERIES && details.seriesStatusRu.isNullOrBlank()

        if (!needsFavoriteMetadata && !needsSeriesStatus) {
            return details
        }

        val metadataPageUrls = favoriteMetadataPageUrls(details.detailsUrl, details.kind)

        var enriched = details
        for (metadataPageUrl in metadataPageUrls) {
            val metadataHtml = try {
                httpClient.fetchDetails(metadataPageUrl)
            } catch (e: IOException) {
                Log.w(TAG, "Failed to fetch favorite metadata page", e)
                continue
            }
            enriched = enriched.withSeriesStatus(detailsParser.parseSeriesStatus(metadataHtml))
            if (needsFavoriteMetadata) {
                val favoriteMetadata = detailsParser.parseFavoriteMetadata(metadataHtml)
                if (favoriteMetadata != null) {
                    enriched = enriched.withFavoriteMetadata(favoriteMetadata)
                    break
                }
            } else {
                break
            }
        }
        if (enriched != details) {
            releaseDao.updateMetadata(enriched.toEntity())
        }
        return enriched
    }

    private fun favoriteMetadataPageUrl(detailsUrl: String): String {
        val normalizedDetailsUrl = resolveUrl(detailsUrl, mirror.get())
        val seriesMatch = seriesFavoritePageRegex(mirror.get()).matchEntire(normalizedDetailsUrl)
        return if (seriesMatch != null) {
            "${mirror.get()}/series/${seriesMatch.groupValues[1]}/"
        } else {
            normalizedDetailsUrl
        }
    }

    private fun favoriteMetadataPageUrls(
        detailsUrl: String,
        kind: ReleaseKind? = null,
    ): List<String> {
        val normalizedDetailsUrl = resolveUrl(detailsUrl, mirror.get())
        val primaryUrl = when (kind) {
            ReleaseKind.SERIES -> seriesRootUrl(normalizedDetailsUrl, mirror)
                ?: favoriteMetadataPageUrl(normalizedDetailsUrl)
            ReleaseKind.MOVIE -> favoriteMetadataPageUrl(normalizedDetailsUrl)
            null -> favoriteMetadataPageUrl(normalizedDetailsUrl)
        }
        return listOf(primaryUrl, normalizedDetailsUrl).distinct()
    }

    private fun ReleaseDetails.withFavoriteMetadata(
        favoriteMetadata: FavoriteMetadata,
    ): ReleaseDetails = copy(
        favoriteTargetId = favoriteMetadata.targetId,
        favoriteTargetKind = favoriteMetadata.targetKind,
        isFavorite = favoriteMetadata.isFavorite,
    )

    private fun ReleaseDetails.withSeriesStatus(seriesStatusRu: String?): ReleaseDetails =
        if (seriesStatusRu.isNullOrBlank()) {
            this
        } else {
            copy(seriesStatusRu = seriesStatusRu)
        }
}

private fun ReleaseDetailsEntity.needsEpisodeOverviewRefresh(): Boolean =
    kind == ReleaseKind.SERIES.name && episodeOverviewSource != LOSTFILM_OVERVIEW_SOURCE

internal suspend fun <T> loadOptionalDetail(message: String, load: suspend () -> T): T? = try {
    load()
} catch (exception: CancellationException) {
    throw exception
} catch (e: IOException) {
    Log.w(TAG, message, e)
    null
} catch (e: RuntimeException) {
    Log.w(TAG, message, e)
    null
}
