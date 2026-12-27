package com.kraat.lostfilmnewtv.ui.home

import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.network.RequestDemand
import com.kraat.lostfilmnewtv.data.parser.LOSTFILM_OVERVIEW_SOURCE
import com.kraat.lostfilmnewtv.data.repository.DetailsResult
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.data.repository.SeriesOverviewResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Загрузка превью сфокусированного релиза для Hero на главной.
 * Вынесено из HomeViewModel без изменения поведения: чистая suspend-логика
 * без состояния, лоадер только выполняет запросы репозитория на IO-диспетчере.
 */
internal class HomeReleasePreviewLoader(
    private val strings: AppStrings,
    private val repository: LostFilmRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    internal suspend fun loadReleasePreview(detailsUrl: String): HomeReleasePreview =
        withContext(ioDispatcher + RequestDemand.preview) {
            val isSeriesOverview =
                detailsUrl.contains("/series/") && !detailsUrl.contains("/episode_")
            val result = when {
                isSeriesOverview -> null
                detailsUrl.contains("/movies/") -> repository.loadMovieDetailsPreview(detailsUrl)
                else -> repository.loadDetailsPreview(detailsUrl)
            }
            val details = (result as? DetailsResult.Success)?.details
            if (details?.kind == ReleaseKind.MOVIE) {
                // Movie pages store their synopsis in the shared details description field.
                return@withContext HomeReleasePreview(
                    description = details.episodeOverviewRu?.takeIf { it.isNotBlank() },
                    backdropUrl =
                    details.backdropUrl ?: details.posterUrl.takeIf { it.isNotBlank() },
                    movieMetadata = details.movieMetadata,
                    movieYear = details.originalReleaseYear,
                )
            }
            val episodeOverview = details
                ?.takeIf { it.episodeOverviewSource == LOSTFILM_OVERVIEW_SOURCE }
                ?.episodeOverviewRu
                ?.takeIf { it.isNotBlank() }
            if (episodeOverview !=
                null
            ) {
                return@withContext HomeReleasePreview(episodeOverview, details?.backdropUrl)
            }

            val seriesOverview = (
                repository.loadSeriesOverview(
                    detailsUrl,
                ) as? SeriesOverviewResult.Success
                )?.overview
            val description = seriesOverview?.descriptionRu?.takeIf { it.isNotBlank() }
                ?: seriesOverview?.plotRu?.takeIf { it.isNotBlank() }
            HomeReleasePreview(
                description = if (isSeriesOverview) {
                    description
                } else {
                    description?.let {
                        strings.format(R.string.home_about_series_prefix, it)
                    }
                },
                backdropUrl =
                details?.backdropUrl ?: seriesOverview?.backdropUrl ?: seriesOverview?.posterUrl,
                seriesOverview = seriesOverview.takeIf { isSeriesOverview },
            )
        }
}
