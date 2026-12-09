package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.ui.components.resolveArtworkForDisplay
import com.kraat.lostfilmnewtv.ui.theme.BackgroundPrimary
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGold
import com.kraat.lostfilmnewtv.ui.theme.HomePanelBorder
import com.kraat.lostfilmnewtv.ui.theme.HomePanelSurface
import com.kraat.lostfilmnewtv.ui.theme.HomeTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

internal val ReleaseHeroHeight = 212.dp

@Composable
internal fun HomeHeroStage(
    item: ReleaseSummary?,
    releasePreview: HomeReleasePreview,
    compactMovieMetadata: Boolean,
    modifier: Modifier = Modifier,
) {
    Crossfade(
        targetState = item,
        modifier = modifier
            .height(ReleaseHeroHeight)
            .testTag("home-hero-stage"),
        label = "homeHeroStage",
    ) { targetItem ->
        val preview = releasePreview.takeIf { targetItem?.detailsUrl == item?.detailsUrl }
        val movieYear = if (targetItem?.kind == ReleaseKind.MOVIE) {
            preview?.movieYear ?: targetItem.originalReleaseYear
        } else {
            null
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0f to BackgroundPrimary.copy(alpha = 0.68f),
                        0.54f to BackgroundPrimary.copy(alpha = 0.22f),
                        1f to Color.Transparent,
                    ),
                )
                .padding(start = 2.dp, top = 4.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            val headerPadding = Modifier.padding(end = 280.dp)
            val textWidth = Modifier.padding(end = 24.dp).width(680.dp)
            key(targetItem?.detailsUrl) {
                Text(
                    modifier = textWidth.loopingTitle(),
                    text = listOfNotNull(
                        targetItem?.titleRu,
                        movieYear?.toString(),
                    ).joinToString("  ·  "),
                    color = TextPrimary,
                    fontSize = 30.sp,
                    lineHeight = 40.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
            }

            val episodeTitle = targetItem
                ?.takeIf { it.kind == ReleaseKind.SERIES }
                ?.episodeTitleRu
            episodeTitle?.takeIf { it.isNotBlank() }?.let {
                Text(
                    modifier = headerPadding,
                    text = episodeTitle,
                    style = TextStyle(
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                    color = HomeAccentGold,
                    fontSize = 18.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (targetItem != null) {
                ReleaseHeroDetails(targetItem, preview, compactMovieMetadata, headerPadding)
            }

            targetItem?.episodeOverviewRu?.takeIf { it.isNotBlank() }?.let { description ->
                Text(
                    text = description,
                    color = HomeTextSecondary,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = textWidth,
                )
            }
        }
    }
}

@Composable
private fun ReleaseHeroDetails(
    item: ReleaseSummary,
    preview: HomeReleasePreview?,
    compactMovieMetadata: Boolean,
    modifier: Modifier = Modifier,
) {
    val movie = preview?.movieMetadata
    val facts = if (item.kind == ReleaseKind.SERIES) {
        listOfNotNull(
            item.seasonNumber?.let { stringResource(R.string.release_season_number, it) },
            item.episodeNumber?.let { stringResource(R.string.release_episode_number, it) },
            item.releaseDateRu.takeIf { it.isNotBlank() },
        )
    } else if (compactMovieMetadata) {
        listOfNotNull(
            movie?.durationMinutes?.let { stringResource(R.string.release_duration_minutes, it) },
            movie?.genres?.firstOrNull { it.isNotBlank() },
            item.releaseDateRu.takeIf { it.isNotBlank() },
        )
    } else {
        listOfNotNull(
            movie?.genres?.joinToString(", ")?.takeIf { it.isNotBlank() },
            movie?.durationMinutes?.let { stringResource(R.string.release_duration_minutes, it) },
            movie?.imdbRating?.takeIf { (it.toDoubleOrNull() ?: 0.0) > 0.0 }?.let { "IMDb $it" },
            item.releaseDateRu.takeIf { it.isNotBlank() },
        )
    }
    if (facts.isNotEmpty() || item.isWatched || !item.availabilityLabel.isNullOrBlank()) {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item.availabilityLabel?.takeIf { it.isNotBlank() }?.let { HeroMetaPill(it) }
            if (item.isWatched) HeroMetaPill(stringResource(R.string.release_watched))
            if (facts.isNotEmpty()) {
                Text(
                    text = facts.joinToString("  ·  "),
                    color = HomeTextSecondary,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun HeroMetaPill(label: String, highlighted: Boolean = false) {
    val shape = LostFilmShapes.Pill
    Text(
        text = label,
        color = TextPrimary,
        fontSize = 11.sp,
        lineHeight = 13.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .background(
                color = HomePanelSurface.copy(alpha = 0.46f),
                shape = shape,
            )
            .border(
                width = 1.dp,
                color = if (highlighted) {
                    HomeAccentGold.copy(
                        alpha = 0.62f,
                    )
                } else {
                    HomePanelBorder.copy(alpha = 0.46f)
                },
                shape = shape,
            )
            .padding(horizontal = 11.dp, vertical = 4.dp),
    )
}

@Composable
internal fun HomeRailSectionHeader(
    selectedMode: HomeFeedMode,
    favoriteSeriesCount: Int?,
    seriesStatus: SeriesStatus = SeriesStatus.All,
    newReleaseFilter: ReleaseWatchFilter = ReleaseWatchFilter.All,
    showFavoriteSeries: Boolean = false,
) {
    val title = when (selectedMode) {
        HomeFeedMode.AllNew -> if (newReleaseFilter == ReleaseWatchFilter.Favorites) {
            stringResource(R.string.home_new_favorites_window, NEW_FAVORITES_WINDOW_DAYS)
        } else {
            stringResource(R.string.home_new_releases)
        }
        HomeFeedMode.Favorites -> stringResource(
            if (showFavoriteSeries) R.string.home_favorites_by_series else R.string.home_favorites_by_episode,
        )
        HomeFeedMode.Movies -> stringResource(R.string.home_movies)
        HomeFeedMode.Series -> stringResource(R.string.home_series_with_status, seriesStatus.label)
    }
    val countLabel = when (selectedMode) {
        HomeFeedMode.Favorites -> favoriteSeriesCount?.formatFavoriteSeriesCount()
        else -> null
    }

    Row(
        modifier = Modifier.padding(start = 2.dp).testTag("home-rail-section-header"),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = TextPrimary,
            fontSize = 20.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        )
        if (countLabel != null) {
            Text(
                text = countLabel,
                color = HomeTextSecondary,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Int.formatFavoriteSeriesCount(): String {
    val absCount = kotlin.math.abs(this)
    val lastTwoDigits = absCount % 100
    val lastDigit = absCount % 10
    val label = when {
        lastTwoDigits in 11..14 -> R.string.home_favorite_series_count_many
        lastDigit == 1 -> R.string.home_favorite_series_count_one
        lastDigit in 2..4 -> R.string.home_favorite_series_count_few
        else -> R.string.home_favorite_series_count_many
    }
    return stringResource(label, this)
}

@Composable
internal fun HomeBackdrop(backdropPath: String?) {
    val scrim = LocalLostFilmColors.current.scrim
    val context = LocalContext.current
    val backdropUrl = resolveArtworkForDisplay(backdropPath)

    Crossfade(
        targetState = backdropUrl,
        label = "homeBackdrop",
    ) { targetUrl ->
        if (targetUrl != null) {
            val request = remember(context, targetUrl) {
                ImageRequest.Builder(context)
                    .data(targetUrl)
                    .size(1280, 720)
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().testTag("home-backdrop"),
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(scrim.copy(alpha = 0.5412f))
                drawRect(
                    brush = Brush.horizontalGradient(
                        0f to scrim.copy(alpha = 1f),
                        0.34f to scrim.copy(alpha = 0.88f),
                        0.62f to scrim.copy(alpha = 0.18f),
                        1f to scrim.copy(alpha = 0.28f),
                    ),
                )
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to scrim.copy(alpha = 0.2f),
                        0.38f to Color.Transparent,
                        1f to scrim.copy(alpha = 0.96f),
                    ),
                )
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to scrim.copy(alpha = 0.74f),
                        0.18f to scrim.copy(alpha = 0.48f),
                        0.34f to Color.Transparent,
                    ),
                )
            },
    )
}
