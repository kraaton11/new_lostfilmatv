package com.kraat.lostfilmnewtv.ui.overview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.SeriesOverview

private val overviewParagraphSplitRegex = Regex("""\n\s*\n+""")

private data class OverviewSection(
    val key: String,
    val title: String,
    val body: String,
    val tag: String,
)

@Composable
fun SeriesOverviewScreen(state: SeriesOverviewUiState, onRetry: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(overviewBackgroundBrush()),
    ) {
        when {
            state.isLoading && state.overview == null -> OverviewLoadingState()
            state.errorMessage != null && state.overview == null -> OverviewErrorState(
                message = state.errorMessage,
                onRetry = onRetry,
                subtitle = stringResource(R.string.overview_retry_subtitle),
            )
            state.overview == null -> OverviewEmptyState(
                stringResource(R.string.overview_series_unavailable),
            )
            else -> OverviewContent(overview = state.overview)
        }
    }
}

@Composable
private fun OverviewLoadingState() {
    OverviewLoadingLayout(tag = "series-overview-loading", showSubtitle = true)
}

@Composable
private fun OverviewContent(overview: SeriesOverview?) {
    val safeOverview = overview ?: return
    val descriptionTitle = stringResource(R.string.overview_description_label)
    val plotTitle = stringResource(R.string.overview_series_plot_title)
    val sections = remember(safeOverview, descriptionTitle, plotTitle) {
        buildList {
            if (!safeOverview.descriptionRu.isNullOrBlank()) {
                add(
                    OverviewSection(
                        key = "description",
                        title = descriptionTitle,
                        body = safeOverview.descriptionRu,
                        tag = "series-overview-description",
                    ),
                )
            }
            if (!safeOverview.plotRu.isNullOrBlank()) {
                add(
                    OverviewSection(
                        key = "plot",
                        title = plotTitle,
                        body = safeOverview.plotRu,
                        tag = "series-overview-plot",
                    ),
                )
            }
        }
    }
    val sectionBlocks = remember(sections) {
        sections.flatMap { section ->
            val paragraphs = section.body
                .split(overviewParagraphSplitRegex)
                .map { it.trim() }
                .filter { it.isNotBlank() }
            val chunks = paragraphs.flatMap { it.readingChunks() }
            chunks.mapIndexed { index, chunk ->
                ReadingParagraph(
                    key = if (index == 0) section.key else "${section.key}-$index",
                    title = if (index == 0) section.title else "",
                    body = chunk,
                    tag = if (index == 0) section.tag else "${section.tag}-$index",
                )
            }
        }
    }

    OverviewReadingLayout(
        header = ReadingHeader(
            title = safeOverview.titleRu,
            subtitle = safeOverview.titleEn,
            artwork = safeOverview.backdropUrl ?: safeOverview.posterUrl,
            tag = "series-overview-hero",
            emptyMessage = stringResource(R.string.overview_series_unavailable),
            facts = listOfNotNull(
                safeOverview.genresRu,
                safeOverview.imdbRating?.let { "IMDb $it" },
                safeOverview.premiereDateRu,
                safeOverview.channelCountryRu,
                safeOverview.statusRu,
                safeOverview.typesRu,
            ).filter { it.isNotBlank() },
        ),
        paragraphs = sectionBlocks,
    )
}
