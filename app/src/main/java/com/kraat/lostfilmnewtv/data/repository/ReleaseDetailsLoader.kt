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
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

private const val TAG = "LostFilmRepository"

private const val FRESH_WINDOW_MS = 6 * 60 * 60 * 1000L

private fun seriesFavoritePageRegex(baseUrl: String) =
    Regex("""${Regex.escape(baseUrl)}/series/([^/]+)/season_\d+/episode_\d+/?""")

internal class ReleaseDetailsLoader(
    private val httpClient: LostFilmHttpClient,
    private val anonymousHttpClient: LostFilmHttpClient,
    private val releaseDao: ReleaseDao,
    private val detailsParser: LostFilmDetailsParser,
    private val mirror: LostFilmBaseUrl,
    private val hasAuthenticatedSession: suspend () -> Boolean,
    private val clock: () -> Long,
    private val cleanupExpiredDataIfNeeded: suspend () -> Unit,
) {
    private val moviePreviewMetadata = LruCache<String, MovieMetadata>(64)

    fun clearCache() = moviePreviewMetadata.evictAll()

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
                    refreshCachedTorrentLinksIfNeeded(currentCachedDetails.toModel()),
                ),
            )
            return DetailsResult.Success(details = cachedModel, isStale = false)
        }

        return try {
            val html = httpClient.fetchDetails(normalizedDetailsUrl)
            val parsed = enrichWithSummaryEpisodeTitle(
                refreshFavoriteMetadataIfNeeded(
                    enrichWithTorrentLinks(parseDetails(html, normalizedDetailsUrl, now)),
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
            val details = if (
                currentCachedDetails != null &&
                now - currentCachedDetails.fetchedAt < RETENTION_WINDOW_MS &&
                currentCachedDetails.needsEpisodeOverviewRefresh() &&
                !hasLegacyArtwork(
                    currentCachedDetails.posterUrl,
                    currentCachedDetails.backdropUrl,
                    mirror.get(),
                )
            ) {
                releaseDao.updateDetailsOverview(
                    normalizedDetailsUrl,
                    parsed.episodeOverviewRu,
                    LOSTFILM_OVERVIEW_SOURCE,
                )
                currentCachedDetails.toModel().copy(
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

    suspend fun refreshDetailsExtras(details: ReleaseDetails): DetailsResult {
        val normalizedDetailsUrl = resolveUrl(details.detailsUrl, mirror.get())
        return try {
            val enriched = coroutineScope {
                val torrentDetails = async {
                    try {
                        refreshCachedTorrentLinksIfNeeded(details)
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (e: IOException) {
                        Log.w(TAG, "Failed to refresh cached torrent links", e)
                        details
                    } catch (e: IllegalStateException) {
                        Log.w(TAG, "Failed to refresh cached torrent links", e)
                        details
                    } catch (e: RuntimeException) {
                        Log.w(TAG, "Failed to refresh cached torrent links", e)
                        details
                    }
                }
                val metadataDetails = async {
                    try {
                        refreshFavoriteMetadataIfNeeded(details)
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (e: IOException) {
                        Log.w(TAG, "Failed to refresh favorite metadata", e)
                        details
                    } catch (e: IllegalStateException) {
                        Log.w(TAG, "Failed to refresh favorite metadata", e)
                        details
                    } catch (e: RuntimeException) {
                        Log.w(TAG, "Failed to refresh favorite metadata", e)
                        details
                    }
                }
                details
                    .mergeTorrentLinksFrom(torrentDetails.await())
                    .mergeFavoriteMetadataFrom(metadataDetails.await())
            }
            val withSummary = enrichWithSummaryEpisodeTitle(enriched)
            releaseDao.upsertDetails(withSummary.toEntity())
            DetailsResult.Success(
                details = withSummary,
                isStale = false,
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: IOException) {
            DetailsResult.Error(
                detailsUrl = normalizedDetailsUrl,
                message = exception.message ?: "Unable to refresh details",
            )
        } catch (exception: IllegalStateException) {
            DetailsResult.Error(
                detailsUrl = normalizedDetailsUrl,
                message = exception.message ?: "Unable to refresh details",
            )
        }
    }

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

    private suspend fun enrichWithTorrentLinks(details: ReleaseDetails): ReleaseDetails {
        val cachedExpanded = expandGenericTorrentLinks(details)
        if (cachedExpanded != null) {
            return cachedExpanded
        }

        val playEpisodeId = details.playEpisodeId ?: return details
        return try {
            val redirectHtml = httpClient.fetchTorrentRedirect(playEpisodeId)
            val torrentLinks = detailsParser.parseTorrentLinks(redirectHtml)
            val expandedLinks = if (torrentLinks.size == 1 &&
                torrentLinks.first().label == "Вариант 1"
            ) {
                try {
                    val torrentPageHtml = httpClient.fetchTorrentPage(torrentLinks.first().url)
                    detailsParser.parseTorrentLinks(torrentPageHtml).ifEmpty { torrentLinks }
                } catch (e: IOException) {
                    Log.w(TAG, "Failed to expand single-variant torrent link", e)
                    torrentLinks
                }
            } else {
                torrentLinks
            }

            if (expandedLinks.isEmpty()) {
                return details
            }
            details.copy(
                torrentLinks = expandedLinks,
            )
        } catch (e: IOException) {
            Log.w(TAG, "Failed to fetch torrent redirect", e)
            details
        }
    }

    private suspend fun refreshCachedTorrentLinksIfNeeded(details: ReleaseDetails): ReleaseDetails {
        if (details.playEpisodeId == null) {
            if (!hasAuthenticatedSession()) {
                return details
            }
            val refreshed = try {
                val html = httpClient.fetchDetails(resolveUrl(details.detailsUrl, mirror.get()))
                val pid = detailsParser.parsePlayEpisodeId(html)
                if (pid != null) details.copy(playEpisodeId = pid) else null
            } catch (e: IOException) {
                Log.w(TAG, "Failed to re-fetch playEpisodeId", e)
                null
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Failed to re-fetch playEpisodeId", e)
                null
            } catch (e: RuntimeException) {
                Log.w(TAG, "Failed to re-fetch playEpisodeId", e)
                null
            }
            if (refreshed == null) {
                return details
            }
            releaseDao.upsertDetails(refreshed.toEntity())
            val enriched = enrichWithTorrentLinks(refreshed)
            if (enriched.torrentLinks.isNotEmpty()) {
                releaseDao.upsertDetails(enriched.toEntity())
            }
            return enriched
        }

        if (details.torrentLinks.isNotEmpty() &&
            details.torrentLinks.none { it.label == "Вариант 1" }
        ) {
            return details
        }

        if (details.torrentLinks.isEmpty() && !hasAuthenticatedSession()) {
            return details
        }

        val enriched = enrichWithTorrentLinks(details)
        if (enriched.torrentLinks.isNotEmpty()) {
            releaseDao.upsertDetails(enriched.toEntity())
        }
        return enriched
    }

    private fun ReleaseDetails.mergeTorrentLinksFrom(other: ReleaseDetails): ReleaseDetails {
        var merged = this
        if (other.torrentLinks.isNotEmpty()) {
            merged = merged.copy(torrentLinks = other.torrentLinks)
        }
        if (other.playEpisodeId != null) {
            merged = merged.copy(playEpisodeId = other.playEpisodeId)
        }
        return merged
    }

    private fun ReleaseDetails.mergeFavoriteMetadataFrom(other: ReleaseDetails): ReleaseDetails =
        copy(
            seriesStatusRu = other.seriesStatusRu ?: seriesStatusRu,
            favoriteTargetId = other.favoriteTargetId ?: favoriteTargetId,
            favoriteTargetKind = other.favoriteTargetKind ?: favoriteTargetKind,
            isFavorite = other.isFavorite ?: isFavorite,
        )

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
            releaseDao.upsertDetails(enriched.toEntity())
        }
        return enriched
    }

    private suspend fun expandGenericTorrentLinks(details: ReleaseDetails): ReleaseDetails? {
        val singleGenericLink = details.torrentLinks.singleOrNull()
            ?.takeIf { it.label == "Вариант 1" && it.url.contains("/V/?") }
            ?: return null

        return try {
            val torrentPageHtml = httpClient.fetchTorrentPage(singleGenericLink.url)
            val parsedLinks = detailsParser.parseTorrentLinks(torrentPageHtml)
            if (parsedLinks.isEmpty()) {
                details
            } else {
                details.copy(torrentLinks = parsedLinks)
            }
        } catch (e: IOException) {
            Log.w(TAG, "Failed to expand generic torrent links", e)
            details
        }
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
