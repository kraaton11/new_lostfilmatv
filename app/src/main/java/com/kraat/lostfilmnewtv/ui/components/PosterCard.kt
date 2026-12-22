package com.kraat.lostfilmnewtv.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Glow
import coil3.request.ImageRequest
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.network.PREFER_SERIES_PORTRAIT
import com.kraat.lostfilmnewtv.ui.theme.FocusBorder
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGold
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGoldGlow
import com.kraat.lostfilmnewtv.ui.theme.HomePanelBorder
import com.kraat.lostfilmnewtv.ui.theme.HomePanelSurfaceStrong
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.PosterTextColor
import com.kraat.lostfilmnewtv.ui.theme.PosterTextScrim
import kotlin.math.roundToInt

private val POSTER_CARD_WIDTH = 112.dp
private val POSTER_CARD_HEIGHT = 172.dp
private const val POSTER_FOCUSED_SCALE = 1.065f

@Composable
fun PosterCard(
    item: ReleaseSummary,
    onClick: () -> Unit,
    isFocused: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    preferSeriesPortrait: Boolean = false,
    showReleaseLabel: Boolean = false,
) {
    val shape = LostFilmShapes.Medium
    val borderColor = if (isFocused) FocusBorder else HomePanelBorder.copy(alpha = 0.14f)
    val highlightWatchedBadge = showReleaseLabel || isFocused
    val watchedBadgeColor = when {
        showReleaseLabel -> HomeAccentGold
        isFocused -> HomeAccentGoldGlow.copy(alpha = 0.86f)
        else -> HomePanelSurfaceStrong.copy(alpha = 0.86f)
    }
    val posterRequest = resolveArtworkForDisplay(item.posterUrl)?.let {
        rememberPosterImageRequest(it, preferSeriesPortrait)
    }

    Card(
        onClick = onClick,
        onLongClick = null,
        modifier = modifier
            .tvLongPressClickable(onLongClick = onLongClick, onClick = onClick)
            .size(width = POSTER_CARD_WIDTH, height = POSTER_CARD_HEIGHT),
        shape = CardDefaults.shape(shape),
        scale = CardDefaults.scale(focusedScale = POSTER_FOCUSED_SCALE),
        glow = CardDefaults.glow(
            focusedGlow = Glow(
                elevationColor = HomeAccentGoldGlow.copy(alpha = 0.42f),
                elevation = 20.dp,
            ),
        ),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(0.5.dp, HomePanelBorder.copy(alpha = 0.14f)),
                shape = shape,
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, FocusBorder),
                shape = shape,
            ),
        ),
        colors = CardDefaults.colors(
            containerColor = HomePanelSurfaceStrong,
            focusedContainerColor = HomePanelSurfaceStrong,
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            PosterImage(
                model = posterRequest,
                contentDescription = item.titleRu,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.42f to Color.Transparent,
                            1f to PosterTextScrim,
                        ),
                    ),
            )

            PlaybackIndicator(
                item.detailsUrl,
                Modifier.align(Alignment.BottomCenter).padding(
                    start = 10.dp,
                    end = 10.dp,
                    bottom = 9.dp,
                ),
            )
            val releaseLabel = if (showReleaseLabel) {
                if (item.kind ==
                    ReleaseKind.MOVIE
                ) {
                    stringResource(R.string.poster_movie_label)
                } else {
                    item.episodeNumber?.let { stringResource(R.string.poster_episode_label, it) }
                }
            } else {
                null
            }
            if (!showReleaseLabel && isFocused) {
                seasonEpisodeLabel(item)?.let { label ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .testTag("poster-meta:${item.detailsUrl}")
                            .background(PosterTextScrim)
                            .padding(horizontal = 13.dp, vertical = 12.dp),
                    ) {
                        Text(
                            text = label,
                            color = PosterTextColor,
                            fontSize = 13.sp,
                            lineHeight = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (releaseLabel != null) {
                    Text(
                        text = releaseLabel,
                        color = PosterTextColor,
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .widthIn(max = POSTER_CARD_WIDTH - 44.dp)
                            .testTag("poster-meta:${item.detailsUrl}")
                            .background(PosterTextScrim, LostFilmShapes.Pill)
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
                Box(
                    modifier = Modifier.fillMaxWidth().padding(
                        top = if (releaseLabel !=
                            null
                        ) {
                            5.dp
                        } else {
                            0.dp
                        },
                    ),
                ) {
                    item.availabilityLabel?.takeIf { it.isNotBlank() }?.let { label ->
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(horizontal = 8.dp)
                                .background(
                                    HomeAccentGold.copy(alpha = 0.94f),
                                    LostFilmShapes.Pill,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                color = LocalLostFilmColors.current.onAccent,
                                fontSize = 11.sp,
                                lineHeight = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }

            if (item.isWatched) {
                val badgeModifier = if (showReleaseLabel) Modifier.size(15.dp) else Modifier
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(
                            top = if (showReleaseLabel) 10.dp else 8.dp,
                            end = if (showReleaseLabel) 6.dp else 8.dp,
                        )
                        .then(badgeModifier)
                        .testTag("poster-watched:${item.detailsUrl}")
                        .background(watchedBadgeColor, LostFilmShapes.Pill),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "✓",
                        color = if (highlightWatchedBadge) {
                            LocalLostFilmColors.current.onAccent
                        } else {
                            HomeAccentGoldGlow
                        },
                        fontSize = if (showReleaseLabel) 10.sp else 11.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = if (showReleaseLabel) {
                            Modifier
                        } else {
                            Modifier.padding(
                                horizontal = 6.dp,
                                vertical = 3.dp,
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberPosterImageRequest(
    posterUrl: String,
    preferSeriesPortrait: Boolean,
): ImageRequest {
    val context = LocalContext.current
    val density = LocalDensity.current
    val targetWidthPx =
        with(density) {
            (POSTER_CARD_WIDTH.toPx() * POSTER_FOCUSED_SCALE).roundToInt().coerceAtLeast(1)
        }
    val targetHeightPx =
        with(density) {
            (POSTER_CARD_HEIGHT.toPx() * POSTER_FOCUSED_SCALE).roundToInt().coerceAtLeast(1)
        }

    return remember(context, posterUrl, targetWidthPx, targetHeightPx, preferSeriesPortrait) {
        ImageRequest.Builder(context)
            .data(posterUrl)
            .apply {
                if (preferSeriesPortrait) {
                    extras.set(PREFER_SERIES_PORTRAIT, true)
                }
            }
            // Decode near the rendered card size instead of the full remote poster.
            .size(targetWidthPx, targetHeightPx)
            .build()
    }
}

@Composable
private fun seasonEpisodeLabel(item: ReleaseSummary): String? {
    val seasonNumber = item.seasonNumber
    val episodeNumber = item.episodeNumber
    return if (
        item.kind == ReleaseKind.SERIES && seasonNumber != null && episodeNumber != null
    ) {
        stringResource(R.string.poster_season_episode, seasonNumber, episodeNumber)
    } else {
        null
    }
}
