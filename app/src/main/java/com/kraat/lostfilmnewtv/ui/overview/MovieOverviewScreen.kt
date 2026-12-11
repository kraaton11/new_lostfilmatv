package com.kraat.lostfilmnewtv.ui.overview

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.ui.components.TvStatePanel
import com.kraat.lostfilmnewtv.ui.components.resolveArtworkForDisplay
import com.kraat.lostfilmnewtv.ui.theme.BackgroundPrimary
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGold
import com.kraat.lostfilmnewtv.ui.theme.DetailsBackgroundMid
import com.kraat.lostfilmnewtv.ui.theme.DetailsBackgroundTop
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.ScreenHorizontalPadding
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

private val movieOverviewWhitespaceRegex = Regex("""\s+""")
private val movieOverviewSentenceSplitRegex = Regex("""(?<=[.!?…])\s+""")
private val moviePlotHeadingRegex = Regex("""(?:^|(?<=[.!?…])\s+)Сюжет(?:\s*:\s*|\s+(?=[А-ЯЁ]))""")

internal data class MovieOverviewBlock(
    val key: String,
    val title: String,
    val body: String,
    val tag: String,
)

@Composable
fun MovieOverviewScreen(state: MovieOverviewUiState, onRetry: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(movieOverviewBackgroundBrush()),
    ) {
        MovieOverviewBackgroundPoster(state.details)

        when {
            state.isLoading && state.details == null -> MovieOverviewLoadingState()
            state.errorMessage != null && state.details == null -> MovieOverviewErrorState(
                message = state.errorMessage,
                onRetry = onRetry,
            )
            state.details == null -> MovieOverviewEmptyState()
            else -> MovieOverviewContent(details = state.details)
        }
    }
}

@Composable
private fun MovieOverviewBackgroundPoster(details: ReleaseDetails?) {
    val context = LocalContext.current
    val imageUrl = resolveArtworkForDisplay(details?.backdropUrl)
        ?: resolveArtworkForDisplay(details?.posterUrl)
        ?: return
    val request = remember(context, imageUrl) {
        ImageRequest.Builder(context)
            .data(imageUrl)
            .size(1280, 720)
            .build()
    }

    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
        alpha = 0.14f,
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.3f to DetailsBackgroundMid.copy(alpha = 0.74f),
                    1f to BackgroundPrimary,
                ),
            ),
    )
}

@Composable
private fun MovieOverviewLoadingState() {
    OverviewLoadingLayout(tag = "movie-overview-loading", showSubtitle = false)
}

@Composable
private fun MovieOverviewErrorState(message: String, onRetry: () -> Unit) {
    MovieOverviewCenteredStatePanel {
        Text(
            text = message,
            color = DetailsTextSecondary,
            style = LostFilmTypography.StateMessage,
        )
        Button(
            onClick = onRetry,
            colors = ButtonDefaults.buttonColors(
                containerColor = DetailsAccentGold,
                contentColor = LocalLostFilmColors.current.onAccent,
            ),
        ) {
            Text(
                text = stringResource(R.string.overview_retry_label),
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun MovieOverviewEmptyState() {
    MovieOverviewCenteredStatePanel {
        Text(
            text = stringResource(R.string.overview_movie_unavailable),
            color = TextPrimary,
            style = LostFilmTypography.StateMessage,
        )
    }
}

@Composable
private fun MovieOverviewCenteredStatePanel(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = ScreenHorizontalPadding),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TvStatePanel(horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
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
    val heroRequester = remember { FocusRequester() }

    LaunchedEffect(safeDetails.detailsUrl) {
        withFrameNanos { }
        heroRequester.requestFocus()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = ScreenHorizontalPadding,
                top = 22.dp,
                end = ScreenHorizontalPadding,
                bottom = 22.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "hero") {
            OverviewHeader(
                title = safeDetails.titleRu,
                subtitle = null,
                artwork = safeDetails.posterUrl,
                facts = listOfNotNull(
                    safeDetails.originalReleaseYear?.toString(),
                    safeDetails.movieMetadata?.genres?.joinToString(", "),
                    safeDetails.movieMetadata?.durationMinutes?.let {
                        stringResource(R.string.release_duration_minutes, it)
                    },
                    safeDetails.movieMetadata?.imdbRating?.let { "IMDb $it" },
                    safeDetails.releaseDateRu,
                ).filter { it.isNotBlank() },
                modifier = Modifier
                    .focusRequester(heroRequester)
                    .focusable()
                    .testTag("movie-overview-hero"),
            )
        }

        if (blocks.isEmpty()) {
            item(key = "empty-description") {
                Text(
                    text = stringResource(R.string.overview_movie_unavailable),
                    color = DetailsTextSecondary,
                    fontSize = 18.sp,
                    modifier = Modifier.testTag("movie-overview-description-empty"),
                )
            }
        }

        items(
            items = blocks,
            key = { block -> block.key },
        ) { block ->
            OverviewReadingBlock(
                title = block.title,
                body = block.body,
                tag = block.tag,
            )
        }
    }
}

internal fun movieOverviewReadingBlocks(
    rawDescription: String,
    descriptionHeading: String = "Описание",
    plotHeading: String = "Сюжет",
): List<MovieOverviewBlock> {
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
        body.chunkForMovieReading(maxChars = 520).mapIndexed { index, chunk ->
            MovieOverviewBlock(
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

private fun String.chunkForMovieReading(maxChars: Int): List<String> {
    val normalized = trim()
    if (normalized.isBlank()) return emptyList()
    if (normalized.length <= maxChars) return listOf(normalized)

    val chunks = mutableListOf<String>()
    val sentences = normalized
        .split(movieOverviewSentenceSplitRegex)
        .filter { it.isNotBlank() }
    var current = StringBuilder()

    fun flushCurrent() {
        val value = current.toString().trim()
        if (value.isNotBlank()) chunks += value
        current = StringBuilder()
    }

    sentences.forEach { sentence ->
        if (current.length + sentence.length + 1 > maxChars && current.isNotBlank()) {
            flushCurrent()
        }
        if (sentence.length > maxChars) {
            sentence.splitByWords(maxChars).forEach { part ->
                if (current.isNotBlank()) flushCurrent()
                chunks += part
            }
        } else {
            if (current.isNotBlank()) current.append(' ')
            current.append(sentence)
        }
    }
    flushCurrent()

    return chunks.ifEmpty { listOf(normalized) }
}

private fun String.splitByWords(maxChars: Int): List<String> {
    val parts = mutableListOf<String>()
    var current = StringBuilder()
    split(movieOverviewWhitespaceRegex).filter { it.isNotBlank() }.forEach { word ->
        if (current.length + word.length + 1 > maxChars && current.isNotBlank()) {
            parts += current.toString().trim()
            current = StringBuilder()
        }
        if (current.isNotBlank()) current.append(' ')
        current.append(word)
    }
    val tail = current.toString().trim()
    if (tail.isNotBlank()) parts += tail
    return parts
}

@Composable
private fun movieOverviewBackgroundBrush(): Brush = Brush.verticalGradient(
    0f to DetailsBackgroundTop,
    0.35f to DetailsBackgroundMid,
    1f to BackgroundPrimary,
)
