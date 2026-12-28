package com.kraat.lostfilmnewtv.tvchannel

import com.kraat.lostfilmnewtv.data.db.ReleaseDao
import com.kraat.lostfilmnewtv.data.db.ReleaseSummaryEntity
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.parser.lostFilmArtworkUrl
import com.kraat.lostfilmnewtv.data.parser.lostFilmPortraitUrl
import kotlinx.coroutines.withTimeoutOrNull

private const val MINUTES_PER_HOUR = 60
private const val MOVIE_DETAILS_BUDGET_MS = 4_000L

class HomeChannelContentRepository(
    private val reader: HomeChannelSummaryReader,
    private val loadFavoriteReleases: suspend () -> FavoriteReleasesResult = {
        FavoriteReleasesResult.Unavailable()
    },
    private val mirror: LostFilmBaseUrl = LostFilmBaseUrl(),
    private val sessionRevision: () -> Long = { 0L },
    private val loadMovieDetails: suspend (String) -> ReleaseDetails? = { null },
) : HomeChannelProgramSource {
    constructor(
        releaseDao: ReleaseDao,
        loadFavoriteReleases: suspend () -> FavoriteReleasesResult = {
            FavoriteReleasesResult.Unavailable()
        },
        mirror: LostFilmBaseUrl = LostFilmBaseUrl(),
        sessionRevision: () -> Long = { 0L },
        loadMovieDetails: suspend (String) -> ReleaseDetails? = { null },
    ) : this(
        reader = DaoHomeChannelSummaryReader(releaseDao),
        loadFavoriteReleases = loadFavoriteReleases,
        mirror = mirror,
        sessionRevision = sessionRevision,
        loadMovieDetails = loadMovieDetails,
    )

    override suspend fun loadPrograms(
        mode: AndroidTvChannelMode,
        limit: Int,
    ): List<HomeChannelProgram> {
        val session = sessionRevision()
        val rows = when (mode) {
            AndroidTvChannelMode.ALL_NEW -> reader.latest(limit)
            AndroidTvChannelMode.UNWATCHED -> reader.latestUnwatched(limit)
            AndroidTvChannelMode.DISABLED -> return emptyList()
        }

        return mapPrograms(
            rows.map {
                it.toModel()
            },
        ).takeIf { session == sessionRevision() }.orEmpty()
    }

    override suspend fun loadFavoritePrograms(limit: Int): List<HomeChannelProgram> {
        val session = sessionRevision()
        val items = when (val result = loadFavoriteReleases()) {
            is FavoriteReleasesResult.Success -> result.items.take(limit)
            is FavoriteReleasesResult.Partial -> result.items.take(limit)
            is FavoriteReleasesResult.Unavailable -> return emptyList()
        }

        return mapPrograms(items).takeIf { session == sessionRevision() }.orEmpty()
    }

    private suspend fun mapPrograms(items: List<ReleaseSummary>): List<HomeChannelProgram> {
        val baseUrl = mirror.get()
        // Keep completed lookups if a slow mirror exhausts the budget for the entire row.
        val details = mutableMapOf<String, ReleaseDetails?>()
        withTimeoutOrNull(MOVIE_DETAILS_BUDGET_MS) {
            for (item in items) {
                if (item.kind == ReleaseKind.MOVIE && item.detailsUrl !in details) {
                    details[item.detailsUrl] = loadMovieDetails(item.detailsUrl)
                }
            }
        }
        return buildList {
            for (item in items) {
                add(
                    HomeChannelProgram(
                        detailsUrl = item.detailsUrl,
                        title = if (item.isWatched) "${item.titleRu} ✓" else item.titleRu,
                        description = when (item.kind) {
                            ReleaseKind.SERIES -> item.episodeDescription()
                            ReleaseKind.MOVIE -> item.movieDescription(
                                details[item.detailsUrl],
                            )
                        },
                        posterUrl = (
                            lostFilmPortraitUrl(
                                item.posterUrl,
                                baseUrl,
                                episodeSeason = item.seasonNumber,
                            )
                                ?: lostFilmArtworkUrl(item.posterUrl, baseUrl)
                            ).orEmpty(),
                        internalProviderId = item.detailsUrl,
                        isMovie = item.kind == ReleaseKind.MOVIE,
                    ),
                )
            }
        }
    }
}

interface HomeChannelProgramSource {
    suspend fun loadPrograms(mode: AndroidTvChannelMode, limit: Int): List<HomeChannelProgram>

    suspend fun loadFavoritePrograms(limit: Int): List<HomeChannelProgram> = emptyList()
}

interface HomeChannelSummaryReader {
    suspend fun latest(limit: Int): List<ReleaseSummaryEntity>

    suspend fun latestUnwatched(limit: Int): List<ReleaseSummaryEntity>
}

class DaoHomeChannelSummaryReader(private val releaseDao: ReleaseDao) : HomeChannelSummaryReader {
    override suspend fun latest(limit: Int): List<ReleaseSummaryEntity> =
        releaseDao.getLatestSummariesForChannel(limit)

    override suspend fun latestUnwatched(limit: Int): List<ReleaseSummaryEntity> =
        releaseDao.getLatestUnwatchedSummariesForChannel(limit)
}

private fun ReleaseSummary.episodeDescription(): String = listOfNotNull(
    seasonNumber?.let { "$it сезон" },
    episodeNumber?.let { "$it серия" },
    episodeTitleRu?.trim()?.takeUnless {
        it.isBlank() ||
            it.equals(titleRu, ignoreCase = true) ||
            it.equals("$episodeNumber серия", ignoreCase = true) ||
            it.equals("Серия $episodeNumber", ignoreCase = true) ||
            it.equals("Эпизод $episodeNumber", ignoreCase = true)
    },
).joinToString(" • ").ifEmpty { "Сериал" }

private fun ReleaseSummary.movieDescription(details: ReleaseDetails?): String {
    val year = originalReleaseYear ?: details?.originalReleaseYear
    val metadata = details?.movieMetadata
    val genre = metadata?.genres?.firstOrNull { it.isNotBlank() }?.trim()
    val duration = metadata?.durationMinutes?.takeIf { it > 0 }?.let { minutes ->
        listOfNotNull(
            (minutes / MINUTES_PER_HOUR).takeIf { it > 0 }?.let { "$it ч" },
            (minutes % MINUTES_PER_HOUR).takeIf { it > 0 }?.let { "$it мин" },
        ).joinToString(" ")
    }
    return listOfNotNull(
        "Фильм".takeIf { genre == null && duration == null },
        year?.toString(),
        genre,
        duration,
    ).joinToString(" • ")
}
