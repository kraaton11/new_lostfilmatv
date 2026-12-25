package com.kraat.lostfilmnewtv.ui.overview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails

private val movieOverviewWhitespaceRegex = Regex("""\s+""")
private val moviePlotHeadingRegex = Regex("""(?:^|(?<=[.!?…])\s+)Сюжет(?:\s*:\s*|\s+(?=[А-ЯЁ]))""")

@Composable
fun MovieOverviewScreen(state: MovieOverviewUiState, onRetry: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(overviewBackgroundBrush()),
    ) {
        when {
            state.isLoading && state.details == null -> MovieOverviewLoadingState()
            state.errorMessage != null && state.details == null -> OverviewErrorState(
                message = state.errorMessage,
                onRetry = onRetry,
            )
            state.details == null -> OverviewEmptyState(
                stringResource(R.string.overview_movie_unavailable),
            )
            else -> MovieOverviewContent(details = state.details)
        }
    }
}

@Composable
private fun MovieOverviewLoadingState() {
    OverviewLoadingLayout(tag = "movie-overview-loading", showSubtitle = false)
}

@Composable
private fun MovieOverviewContent(details: ReleaseDetails?) {
    val safeDetails = details ?: return
    val descriptionHeading = stringResource(R.string.overview_description_label)
    val plotHeading = stringResource(R.string.overview_movie_plot_heading)
    val blocks = remember(safeDetails.episodeOverviewRu, descriptionHeading, plotHeading) {
        movieOverviewReadingBlocks(
            rawDescription = safeDetails.episodeOverviewRu.orEmpty(),
            descriptionHeading = descriptionHeading,
            plotHeading = plotHeading,
        )
    }
    OverviewReadingLayout(
        header = ReadingHeader(
            title = safeDetails.titleRu,
            subtitle = null,
            artwork = safeDetails.backdropUrl ?: safeDetails.posterUrl,
            tag = "movie-overview-hero",
            emptyMessage = stringResource(R.string.overview_movie_unavailable),
            facts = listOfNotNull(
                safeDetails.originalReleaseYear?.toString(),
                safeDetails.movieMetadata?.genres?.joinToString(", "),
                safeDetails.movieMetadata?.durationMinutes?.let {
                    stringResource(R.string.release_duration_minutes, it)
                },
                safeDetails.movieMetadata?.imdbRating?.let { "IMDb $it" },
                safeDetails.releaseDateRu,
            ).filter { it.isNotBlank() },
        ),
        paragraphs = blocks,
    )
}

internal fun movieOverviewReadingBlocks(
    rawDescription: String,
    descriptionHeading: String,
    plotHeading: String,
): List<ReadingParagraph> {
    val description = rawDescription.replace(movieOverviewWhitespaceRegex, " ").trim()
    val heading = moviePlotHeadingRegex.find(description)
    val plot = heading?.let { description.substring(it.range.last + 1).trim() }.orEmpty()
    val introduction = if (heading != null && plot.isNotEmpty()) {
        description.substring(0, heading.range.first).trim()
    } else {
        description
    }

    return listOf(
        Triple("description", descriptionHeading, introduction),
        Triple("plot", plotHeading, plot),
    ).flatMap { (section, title, body) ->
        body.readingChunks().mapIndexed { index, chunk ->
            ReadingParagraph(
                key = "$section-$index",
                title = if (index == 0) title else "",
                body = chunk,
                tag = if (index ==
                    0
                ) {
                    "movie-overview-$section"
                } else {
                    "movie-overview-$section-$index"
                },
            )
        }
    }
}
