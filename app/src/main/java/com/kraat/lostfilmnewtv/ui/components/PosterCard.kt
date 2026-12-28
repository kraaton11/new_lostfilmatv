package com.kraat.lostfilmnewtv.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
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
import com.kraat.lostfilmnewtv.data.model.SPECIAL_EPISODES_SEASON_NUMBER
import com.kraat.lostfilmnewtv.data.network.EPISODE_POSTER_SEASON
import com.kraat.lostfilmnewtv.data.network.PREFER_SERIES_PORTRAIT
import com.kraat.lostfilmnewtv.ui.theme.FocusBorder
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGold
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGoldGlow
import com.kraat.lostfilmnewtv.ui.theme.HomePanelSurfaceStrong
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmFocus
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.PosterTextColor
import com.kraat.lostfilmnewtv.ui.theme.PosterTextScrim
import kotlin.math.roundToInt

internal val PosterCardSize = DpSize(112.dp, 172.dp)
private const val POSTER_FOCUSED_SCALE = 1.065f

internal class CardFrame(shape: Shape, focusedScale: Float, focusColor: Color) {
    val cardShape = CardDefaults.shape(shape)
    val scale = CardDefaults.scale(focusedScale = focusedScale)
    val focusedBorder = Border(BorderStroke(LostFilmFocus.Width, focusColor), shape = shape)
}

@Composable
internal fun rememberCardFrame(shape: Shape, focusedScale: Float): CardFrame {
    val focusColor = FocusBorder
    return remember(shape, focusedScale, focusColor) { CardFrame(shape, focusedScale, focusColor) }
}

@Composable
fun PosterCard(
    item: ReleaseSummary,
    onClick: () -> Unit,
    isFocused: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    preferSeriesPortrait: Boolean = false,
    showReleaseLabel: Boolean = false,
    episodeCount: Int = 0,
) {
    val shape = LostFilmShapes.Medium
    val frame = rememberCardFrame(shape, POSTER_FOCUSED_SCALE)
    val colors = LocalLostFilmColors.current
    val posterRequest = resolveArtworkForDisplay(item.posterUrl)?.let {
        rememberPosterImageRequest(it, preferSeriesPortrait, item.seasonNumber)
    }

    Card(
        onClick = onClick,
        onLongClick = null,
        modifier = modifier
            .tvLongPressClickable(onLongClick = onLongClick, onClick = onClick)
            .size(PosterCardSize),
        shape = frame.cardShape,
        scale = frame.scale,
        glow = remember(colors.accentGlow, colors.isAmoled) {
            CardDefaults.glow(
                focusedGlow = Glow(
                    elevationColor = colors.accentGlow.copy(alpha = 0.42f),
                    elevation = if (colors.isAmoled) 0.dp else 20.dp,
                ),
            )
        },
        border = CardDefaults.border(
            border = remember(colors.panelBorder, shape) {
                Border(
                    border = BorderStroke(0.5.dp, colors.panelBorder.copy(alpha = 0.14f)),
                    shape = shape,
                )
            },
            focusedBorder = frame.focusedBorder,
        ),
        colors = CardDefaults.colors(
            containerColor = HomePanelSurfaceStrong,
            focusedContainerColor = HomePanelSurfaceStrong,
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Coil при сравнении запросов не учитывает сезон из extras.
            key(preferSeriesPortrait, item.seasonNumber) {
                PosterImage(
                    model = posterRequest,
                    contentDescription = item.titleRu,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        remember {
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.42f to Color.Transparent,
                                1f to PosterTextScrim,
                            )
                        },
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
            val releaseLabel = if (showReleaseLabel) posterLabel(item) else null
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
                modifier = Modifier.align(Alignment.TopStart).padding(top = 8.dp, start = 8.dp),
                horizontalAlignment = Alignment.Start,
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
                            .widthIn(
                                max =
                                PosterCardSize.width - if (episodeCount > 1) 54.dp else 34.dp,
                            )
                            .testTag("poster-meta:${item.detailsUrl}")
                            .background(PosterTextScrim, LostFilmShapes.Small)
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
                                .padding(end = 8.dp)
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

            if (episodeCount > 1) {
                Row(
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 6.dp)
                        .background(Color.Black.copy(alpha = 0.72f), LostFilmShapes.Small)
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_episode_layers),
                        contentDescription = pluralStringResource(
                            R.plurals.resume_episode_count,
                            episodeCount,
                        ),
                        tint = Color.White,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = episodeCount.toString(),
                        modifier = Modifier.padding(start = 2.dp),
                        color = Color.White,
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else if (item.isWatched) {
                val badgeModifier = if (showReleaseLabel) Modifier.size(15.dp) else Modifier
                val accentBadge = colors.isAmoled && isFocused
                val badgeColor = if (accentBadge) {
                    colors.accent
                } else {
                    HomePanelSurfaceStrong.copy(
                        alpha = 0.9f,
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(
                            top = if (showReleaseLabel) 10.dp else 8.dp,
                            end = if (showReleaseLabel) 6.dp else 8.dp,
                        )
                        .then(badgeModifier)
                        .testTag("poster-watched:${item.detailsUrl}")
                        .background(badgeColor, LostFilmShapes.Pill),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "✓",
                        color = when {
                            accentBadge -> colors.onAccent
                            colors.isAmoled -> colors.textPrimary
                            else -> HomeAccentGoldGlow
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
    season: Int?,
): ImageRequest {
    val context = LocalContext.current
    val density = LocalDensity.current
    val targetWidthPx =
        with(density) {
            (PosterCardSize.width.toPx() * POSTER_FOCUSED_SCALE).roundToInt().coerceAtLeast(1)
        }
    val targetHeightPx =
        with(density) {
            (PosterCardSize.height.toPx() * POSTER_FOCUSED_SCALE).roundToInt().coerceAtLeast(1)
        }

    return remember(
        context,
        posterUrl,
        targetWidthPx,
        targetHeightPx,
        preferSeriesPortrait,
        season,
    ) {
        ImageRequest.Builder(context)
            .data(posterUrl)
            .apply {
                if (preferSeriesPortrait) {
                    extras.set(PREFER_SERIES_PORTRAIT, true)
                    season?.let { extras.set(EPISODE_POSTER_SEASON, it) }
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

@Composable
private fun posterLabel(item: ReleaseSummary): String? {
    val episode = item.episodeNumber
    val season = item.seasonNumber
    return when {
        item.kind == ReleaseKind.MOVIE -> stringResource(R.string.poster_movie_label)
        episode == null -> null
        season == null -> stringResource(R.string.poster_episode_label, episode)
        season == SPECIAL_EPISODES_SEASON_NUMBER ->
            stringResource(R.string.poster_special_label, episode)
        else -> stringResource(R.string.poster_episode_code, season, episode)
    }
}
