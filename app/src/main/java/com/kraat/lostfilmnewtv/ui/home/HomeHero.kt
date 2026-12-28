package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Scale
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.network.IS_BACKDROP
import com.kraat.lostfilmnewtv.ui.components.LocalLostFilmBaseUrl
import com.kraat.lostfilmnewtv.ui.components.resolveArtworkForDisplay
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGold
import com.kraat.lostfilmnewtv.ui.theme.HomePanelBorder
import com.kraat.lostfilmnewtv.ui.theme.HomePanelSurface
import com.kraat.lostfilmnewtv.ui.theme.HomeTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary
import kotlinx.coroutines.delay

internal val ReleaseHeroHeight = 212.dp

@Composable
internal fun HomeHeroStage(
    item: ReleaseSummary?,
    releasePreview: HomeReleasePreview,
    compactMovieMetadata: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(modifier.height(ReleaseHeroHeight).testTag("home-hero-stage")) {
        val movieYear = if (item?.kind == ReleaseKind.MOVIE) {
            releasePreview.movieYear ?: item.originalReleaseYear
        } else {
            null
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 2.dp, top = 4.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            val headerPadding = Modifier.fillMaxWidth(0.72f)
            val textWidth = Modifier.fillMaxWidth(0.54f)
            key(item?.detailsUrl) {
                Text(
                    modifier = Modifier.fillMaxWidth(0.64f).loopingTitle(),
                    text = listOfNotNull(
                        item?.titleRu,
                        movieYear?.toString(),
                    ).joinToString("  ·  "),
                    color = TextPrimary,
                    fontSize = 32.sp,
                    lineHeight = 36.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                )
            }

            val episodeTitle = item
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

            if (item != null) {
                ReleaseHeroDetails(item, releasePreview, compactMovieMetadata, headerPadding)
            }

            item?.episodeOverviewRu?.takeIf { it.isNotBlank() }?.let { description ->
                Text(
                    text = description,
                    color = HomeTextSecondary,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    maxLines = 2,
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
    selectedMode: HomeFeedMode?,
    favoriteSeriesCount: Int?,
    seriesStatus: SeriesStatus = SeriesStatus.All,
    showFavoriteSeries: Boolean = false,
) {
    val title = when (selectedMode) {
        null -> stringResource(R.string.resume_title)
        HomeFeedMode.AllNew -> stringResource(R.string.home_new_releases)
        HomeFeedMode.Favorites -> stringResource(
            if (showFavoriteSeries) {
                R.string.home_favorites_by_series
            } else {
                R.string.home_favorites_by_episode
            },
        )
        HomeFeedMode.Movies -> stringResource(R.string.home_movies)
        HomeFeedMode.Series -> stringResource(
            R.string.home_series_with_status,
            stringResource(seriesStatus.labelRes),
        )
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
            style = LocalTextStyle.current.merge(LostFilmTypography.ListTitle),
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
private fun Int.formatFavoriteSeriesCount(): String = androidx.compose.ui.res.pluralStringResource(
    id = R.plurals.home_favorite_series_count,
    count = this,
    this,
)

private const val BACKDROP_SETTLE_MS = 180L
private const val BACKDROP_HOLD_MS = 800L
private const val BACKDROP_FADE_MS = 200

@Composable
internal fun HomeBackdrop(
    backdropPath: String?,
    expandedMenu: Boolean,
    selectionKey: String? = null,
    awaitingPreview: Boolean = false,
) {
    val colors = LocalLostFilmColors.current
    if (colors.isAmoled) return
    val scrim = colors.scrim
    if (colors.usesVelvetBackdrop) {
        androidx.compose.foundation.Image(
            painter = painterResource(R.drawable.red_velvet_backdrop),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().testTag("home-backdrop"),
        )
    } else {
        key(LocalLostFilmBaseUrl.current) {
            DynamicBackdrop(selectionKey, resolveArtworkForDisplay(backdropPath), awaitingPreview)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                val horizontal = if (expandedMenu) {
                    Brush.horizontalGradient(
                        0f to scrim,
                        0.22f to scrim.copy(alpha = 0.98f),
                        0.54f to scrim.copy(alpha = 0.86f),
                        0.69f to scrim.copy(alpha = 0.70f),
                        0.86f to Color.Transparent,
                    )
                } else {
                    Brush.horizontalGradient(
                        0f to scrim,
                        0.36f to scrim.copy(alpha = 0.89f),
                        0.58f to scrim.copy(alpha = 0.70f),
                        0.76f to Color.Transparent,
                    )
                }
                val vertical = Brush.verticalGradient(
                    0f to scrim.copy(alpha = 0.78f),
                    0.12f to scrim.copy(alpha = 0.54f),
                    0.28f to Color.Transparent,
                    0.46f to Color.Transparent,
                    0.69f to scrim.copy(alpha = 0.90f),
                    1f to scrim.copy(alpha = 0.96f),
                )
                onDrawBehind {
                    drawRect(horizontal)
                    drawRect(vertical)
                }
            },
    )
}

internal fun isWideBackdrop(width: Int, height: Int): Boolean = height > 0 && width > height

// Coil keeps its loading painter until the request finishes. Let it expire without restarting Coil.
private class ReadyBackdrop(val url: String, painter: Painter) : Painter() {
    private var source by mutableStateOf<Painter?>(painter)
    override val intrinsicSize = painter.intrinsicSize

    override fun DrawScope.onDraw() {
        source?.let { with(it) { draw(size) } }
    }

    fun expire() {
        source = null
    }
}

@Composable
private fun DynamicBackdrop(selectionKey: String?, url: String?, awaitingPreview: Boolean) {
    var settled by remember { mutableStateOf(selectionKey) }
    var activeUrl by remember { mutableStateOf<String?>(null) }
    val backdrop = remember { mutableStateOf<ReadyBackdrop?>(null) }
    var previous by backdrop
    LaunchedEffect(selectionKey) {
        if (settled != null && settled != selectionKey) delay(BACKDROP_SETTLE_MS)
        settled = selectionKey
    }
    // One deadline covers both the preview and Coil, even when the URL arrives late.
    val ready = previous
    if (selectionKey != null && ready != null && ready.url != url) {
        LaunchedEffect(selectionKey, ready) {
            delay(BACKDROP_HOLD_MS)
            if (previous === ready) {
                ready.expire()
                previous = null
            }
        }
    }
    val modifier = Modifier.fillMaxSize().testTag("home-backdrop")
    val settling = shouldHoldBackdrop(settled, selectionKey, activeUrl, url)
    if (!settling) SideEffect { activeUrl = url }
    if (settling || url == null) {
        if (settling || awaitingPreview) {
            if (ready != null) {
                androidx.compose.foundation.Image(
                    ready,
                    null,
                    modifier,
                    contentScale = ContentScale.Crop,
                )
            }
        } else {
            SideEffect { previous = null }
        }
        return
    }
    LoadBackdrop(url, modifier, backdrop)
}

private fun shouldHoldBackdrop(
    settled: String?,
    selectionKey: String?,
    activeUrl: String?,
    url: String?,
) = settled != null && settled != selectionKey && activeUrl != url

@Composable
private fun LoadBackdrop(url: String, modifier: Modifier, backdrop: MutableState<ReadyBackdrop?>) {
    var previous by backdrop
    val ready = previous
    val context = LocalContext.current
    val request = remember(context, url) {
        ImageRequest.Builder(context)
            .data(url)
            .size(1280, 720)
            .scale(Scale.FIT)
            .apply { extras.set(IS_BACKDROP, true) }
            .crossfade(BACKDROP_FADE_MS)
            .build()
    }
    key(url) {
        // Re-entering the last completed URL after a cancelled focus change needs no request.
        val initialUrl = remember { ready?.url }
        if (initialUrl == url && ready != null) {
            androidx.compose.foundation.Image(
                ready,
                null,
                modifier,
                contentScale = ContentScale.Crop,
            )
        } else {
            AsyncImage(
                model = request,
                transform = { state ->
                    when {
                        state is AsyncImagePainter.State.Loading -> state.copy(painter = previous)
                        state is AsyncImagePainter.State.Success &&
                            !isWideBackdrop(state.result.image.width, state.result.image.height) ->
                            AsyncImagePainter.State.Empty
                        else -> state
                    }
                },
                onState = { state ->
                    when (state) {
                        is AsyncImagePainter.State.Success ->
                            previous =
                                ReadyBackdrop(url, state.painter)
                        is AsyncImagePainter.State.Loading -> Unit
                        else -> previous = null
                    }
                },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = if (initialUrl != null &&
                    ready == null
                ) {
                    Modifier.fillMaxSize()
                } else {
                    modifier
                },
            )
        }
    }
}
