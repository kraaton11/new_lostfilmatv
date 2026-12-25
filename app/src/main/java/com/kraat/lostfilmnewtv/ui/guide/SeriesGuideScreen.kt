package com.kraat.lostfilmnewtv.ui.guide

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.SPECIAL_EPISODES_SEASON_NUMBER
import com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode
import com.kraat.lostfilmnewtv.data.model.SeriesGuideSeason
import com.kraat.lostfilmnewtv.ui.components.FEATURE_SHIMMER_MILLIS
import com.kraat.lostfilmnewtv.ui.components.LocalViewing
import com.kraat.lostfilmnewtv.ui.components.PositionBar
import com.kraat.lostfilmnewtv.ui.components.ShimmerSkeletonBox
import com.kraat.lostfilmnewtv.ui.components.TvLoadError
import com.kraat.lostfilmnewtv.ui.components.TvRemoteInstruction
import com.kraat.lostfilmnewtv.ui.components.TvStateMessage
import com.kraat.lostfilmnewtv.ui.components.TvStatePanel
import com.kraat.lostfilmnewtv.ui.components.rememberShimmerSkeletonBrush
import com.kraat.lostfilmnewtv.ui.home.HomeBackdrop
import com.kraat.lostfilmnewtv.ui.home.LostFilmWordmark
import com.kraat.lostfilmnewtv.ui.home.loopingTitle
import com.kraat.lostfilmnewtv.ui.theme.BackgroundPrimary
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentBlue
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGold
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGoldFocus
import com.kraat.lostfilmnewtv.ui.theme.DetailsBackgroundMid
import com.kraat.lostfilmnewtv.ui.theme.DetailsBackgroundTop
import com.kraat.lostfilmnewtv.ui.theme.DetailsBorderDefault
import com.kraat.lostfilmnewtv.ui.theme.DetailsSurfaceFocused
import com.kraat.lostfilmnewtv.ui.theme.DetailsSurfaceSoft
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextMuted
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmFocus
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.ScreenPadding
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

@Composable
fun SeriesGuideScreen(
    state: SeriesGuideUiState,
    onRetry: () -> Unit,
    onSeasonSelected: (Int) -> Unit,
    onEpisodeClick: (String) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(guideBackgroundBrush()),
    ) {
        HomeBackdrop(backdropPath = state.posterUrl, expandedMenu = true)
        when {
            state.isLoading && state.seasons.isEmpty() -> {
                GuideLoadingState()
            }

            state.errorMessage != null -> {
                GuideErrorState(
                    message = state.errorMessage,
                    onRetry = onRetry,
                )
            }

            state.seasons.isEmpty() -> {
                GuideEmptyState(onRetry = onRetry)
            }

            else -> {
                GuideContent(
                    title = state.title,
                    seasons = state.seasons,
                    selectedSeasonIndex = state.selectedSeasonIndex,
                    selectedEpisodeDetailsUrl = state.selectedEpisodeDetailsUrl,
                    onSeasonSelected = onSeasonSelected,
                    onEpisodeClick = onEpisodeClick,
                )
            }
        }
    }
}

@Composable
private fun GuideLoadingState() {
    val shimmerBrush = rememberShimmerSkeletonBrush(
        label = "guideSkeleton",
        baseAlpha = 0.56f,
        highlightAlpha = 0.66f,
        endOffset = 1_300f,
        verticalOffset = 240f,
        durationMillis = FEATURE_SHIMMER_MILLIS,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(ScreenPadding)
            .testTag("series-guide-loading"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ShimmerSkeletonBox(
            brush = shimmerBrush,
            modifier = Modifier.size(width = 360.dp, height = 38.dp),
            shape = LostFilmShapes.Medium,
        )

        Row(Modifier.fillMaxWidth().weight(1f)) {
            Column(
                modifier = Modifier
                    .width(130.dp)
                    .fillMaxHeight()
                    .background(DetailsBackgroundMid.copy(alpha = 0.72f), LostFilmShapes.Large)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                repeat(3) {
                    ShimmerSkeletonBox(shimmerBrush, Modifier.fillMaxWidth().height(52.dp))
                }
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(DetailsBorderDefault))
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight().padding(start = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ShimmerSkeletonBox(
                    shimmerBrush,
                    Modifier.fillMaxWidth().height(46.dp),
                    LostFilmShapes.Large,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(8) {
                        ShimmerSkeletonBox(
                            shimmerBrush,
                            Modifier.fillMaxWidth().height(48.dp),
                            LostFilmShapes.Large,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideErrorState(message: String, onRetry: () -> Unit) {
    TvLoadError(
        message,
        onRetry,
        modifier = Modifier.fillMaxSize(),
        label = stringResource(R.string.guide_retry_label),
        subtitle = stringResource(R.string.guide_retry_subtitle),
    )
}

@Composable
private fun GuideEmptyState(onRetry: () -> Unit) {
    val retryRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { retryRequester.requestFocus() }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        GuideCenteredStatePanel {
            TvStateMessage(stringResource(R.string.guide_episodes_unavailable))
            GuideActionButton(
                label = stringResource(R.string.guide_retry_label),
                subtitle = stringResource(R.string.guide_retry_subtitle),
                onClick = onRetry,
                modifier = Modifier.focusRequester(retryRequester),
                isPrimary = true,
            )
        }
    }
}

@Composable
private fun GuideCenteredStatePanel(content: @Composable () -> Unit) {
    TvStatePanel(horizontalAlignment = Alignment.CenterHorizontally) {
        content()
    }
}

@Composable
private fun GuideContent(
    title: String,
    seasons: List<SeriesGuideSeason>,
    selectedSeasonIndex: Int,
    selectedEpisodeDetailsUrl: String?,
    onSeasonSelected: (Int) -> Unit,
    onEpisodeClick: (String) -> Unit,
) {
    val activeIndex = selectedSeasonIndex.coerceIn(seasons.indices)
    val season = seasons[activeIndex]
    val seasonFocus = remember(seasons.size) { List(seasons.size) { FocusRequester() } }
    val seasonList = rememberLazyListState((activeIndex - 2).coerceAtLeast(0))
    var sidebarFocused by remember { mutableStateOf(false) }
    var positions by rememberSaveable { mutableStateOf(emptyMap<Int, Pair<String, Int>>()) }
    val rowIndex = positions[season.seasonNumber]?.let { (url, index) ->
        season.episodes.indexOfFirst { it.detailsUrl == url }.takeIf { it >= 0 }
            ?: index.coerceAtMost(season.episodes.lastIndex)
    } ?: season.initialRow(selectedEpisodeDetailsUrl)
    val episodeList = key(season.seasonNumber) {
        rememberLazyListState((rowIndex - 2).coerceAtLeast(0))
    }
    val rows = remember(season.seasonNumber, season.episodes.size) {
        List(season.episodes.size) { FocusRequester() }
    }
    val target = rows.getOrNull(rowIndex)
    LaunchedEffect(Unit) {
        withFrameNanos { }
        val visible = episodeList.layoutInfo.visibleItemsInfo.any { it.index == rowIndex }
        if (target != null && !visible) {
            episodeList.scrollToItem(rowIndex)
        }
        (target ?: seasonFocus[activeIndex]).requestFocus()
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 36.dp, vertical = 23.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        LostFilmWordmark()
        Text(
            text = title,
            color = TextPrimary,
            style = LocalTextStyle.current.merge(LostFilmTypography.FeatureTitle),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.fillMaxWidth(0.79f).testTag("series-guide-title").loopingTitle(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(0.82f).weight(1f),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            LazyColumn(
                state = seasonList,
                modifier = Modifier.width(190.dp).fillMaxHeight()
                    .onFocusChanged { sidebarFocused = it.hasFocus },
            ) {
                itemsIndexed(seasons, key = { _, item -> item.seasonNumber }) { index, item ->
                    SeasonSidebarItem(
                        season = item,
                        isSelected = index == activeIndex,
                        modifier = Modifier.focusRequester(seasonFocus[index])
                            .focusProperties {
                                right = target ?: FocusRequester.Cancel
                                if (index == 0) up = FocusRequester.Cancel
                                if (index == seasons.lastIndex) down = FocusRequester.Cancel
                            },
                        onFocus = { onSeasonSelected(index) },
                        onClick = {
                            if (index == activeIndex) {
                                target?.requestFocus()
                            } else {
                                onSeasonSelected(index)
                            }
                        },
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SeasonProgressHeader(season)
                key(season.seasonNumber) {
                    LazyColumn(
                        state = episodeList,
                        modifier = Modifier.weight(1f).testTag("series-guide-episode-list"),
                    ) {
                        itemsIndexed(
                            items = season.episodes,
                            key = { _, item -> item.detailsUrl },
                        ) { index, episode ->
                            EpisodeRow(
                                episode = episode,
                                isSelected = episode.detailsUrl == selectedEpisodeDetailsUrl,
                                modifier = Modifier.fillParentMaxHeight(0.2f)
                                    .focusRequester(rows[index])
                                    .focusProperties {
                                        left = seasonFocus[activeIndex]
                                        if (index == 0) up = FocusRequester.Cancel
                                        if (index == rows.lastIndex) down = FocusRequester.Cancel
                                    },
                                onFocus = {
                                    val position = episode.detailsUrl to index
                                    positions = positions + (season.seasonNumber to position)
                                },
                                onClick = { onEpisodeClick(episode.detailsUrl) },
                            )
                        }
                    }
                }
            }
        }
        val hint = if (sidebarFocused) R.string.guide_season_hint else R.string.guide_remote_hint
        TvRemoteInstruction(stringResource(hint))
    }
}

internal fun SeriesGuideSeason.initialRow(currentUrl: String?): Int {
    val current = episodes.indexOfFirst { it.detailsUrl == currentUrl }
    if (current >= 0) return current
    return episodes.indices.filterNot { episodes[it].isWatched }
        .minByOrNull { episodes[it].episodeNumber } ?: 0
}

@Composable
private fun SeasonProgressHeader(season: SeriesGuideSeason) {
    val watched = season.episodes.count { it.isWatched }
    val total = season.episodes.size
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(
                R.string.guide_season_watched_summary,
                season.displayName(),
                watched,
                total,
            ),
            color = TextPrimary,
            style = LocalTextStyle.current.merge(LostFilmTypography.ListTitle),
            maxLines = 1,
            modifier = Modifier.loopingTitle(),
        )
        GuideProgressBar(
            progress = watched / total.coerceAtLeast(1).toFloat(),
            modifier = Modifier.fillMaxWidth().height(5.dp),
        )
    }
}

@Composable
private fun SeasonSidebarItem(
    season: SeriesGuideSeason,
    isSelected: Boolean,
    modifier: Modifier,
    onFocus: () -> Unit,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val gold = DetailsAccentGold
    val color = when {
        focused -> LocalLostFilmColors.current.onAccent
        isSelected -> gold
        else -> TextPrimary
    }
    Button(
        onClick = onClick,
        shape = LostFilmShapes.Medium,
        contentPadding = PaddingValues(horizontal = 10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (focused) gold else Color.Transparent,
            contentColor = color,
        ),
        modifier = modifier.fillMaxWidth().height(50.dp)
            .onFocusChanged {
                focused = it.isFocused
                if (focused) onFocus()
            }
            .drawBehind {
                if (isSelected && !focused) {
                    drawLine(
                        gold,
                        Offset(0f, 12.dp.toPx()),
                        Offset(0f, size.height - 12.dp.toPx()),
                        strokeWidth = 6.dp.toPx(),
                    )
                }
            }
            .semantics { selected = isSelected }
            .testTag("series-guide-season-${season.seasonNumber}"),
    ) {
        Text(
            text = season.displayName(),
            modifier = Modifier.weight(1f).loopingTitle(),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        Text(
            text = stringResource(
                R.string.guide_episode_count,
                season.episodes.count { it.isWatched },
                season.episodes.size,
            ),
            fontSize = 15.sp,
            color = if (focused) color else DetailsTextSecondary,
        )
    }
}

@Composable
private fun GuideProgressBar(progress: Float, modifier: Modifier = Modifier) {
    val accent = DetailsAccentGold
    val clampedProgress = progress.coerceIn(0f, 1f)
    val shape = LostFilmShapes.Pill

    Box(
        modifier = modifier
            .background(DetailsBorderDefault.copy(alpha = 0.52f), shape),
    ) {
        Canvas(
            modifier = Modifier.fillMaxSize(),
        ) {
            drawRoundRect(
                color = accent,
                size = size.copy(width = size.width * clampedProgress),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                    size.height / 2f,
                    size.height / 2f,
                ),
            )
        }
    }
}

@Composable
private fun EpisodeRow(
    episode: SeriesGuideEpisode,
    isSelected: Boolean,
    modifier: Modifier,
    onFocus: () -> Unit,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val gold = DetailsAccentGold
    val color = if (focused) LocalLostFilmColors.current.onAccent else TextPrimary
    val divider = DetailsBorderDefault
    val status = stringResource(
        if (episode.isWatched) {
            R.string.details_watched_done
        } else {
            R.string.details_not_watched_label
        },
    )
    Button(
        onClick = onClick,
        shape = LostFilmShapes.Medium,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (focused) gold else Color.Transparent,
            contentColor = color,
        ),
        contentPadding = PaddingValues(horizontal = 12.dp),
        modifier = modifier.fillMaxWidth()
            .onFocusChanged {
                focused = it.isFocused
                if (focused) onFocus()
            }
            .drawBehind {
                if (!focused) {
                    drawLine(divider, Offset(0f, size.height), Offset(size.width, size.height))
                }
            }
            .semantics {
                selected = isSelected
                stateDescription = status
            }
            .testTag("series-guide-row-${episode.detailsUrl}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EpisodeCode(episode, if (isSelected && !focused) gold else color)
            Text(
                text = episode.episodeTitleRu?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.guide_episode_number, episode.episodeNumber),
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.weight(1f)
                    .then(if (focused) Modifier.loopingTitle() else Modifier),
            )
            if (episode.releaseDateRu.isNotBlank()) {
                Text(
                    text = episode.releaseDateRu,
                    color = if (focused) color else DetailsTextSecondary,
                    fontSize = 15.sp,
                    maxLines = 1,
                )
            }
            if (episode.isWatched) {
                Text(
                    text = "✓",
                    color = if (focused) color else gold,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(24.dp),
                )
            } else {
                Canvas(Modifier.size(24.dp)) {
                    drawCircle(color, radius = 9.dp.toPx(), style = Stroke(2.dp.toPx()))
                }
            }
        }
    }
}

@Composable
private fun EpisodeCode(episode: SeriesGuideEpisode, color: Color) {
    val special = episode.seasonNumber == SPECIAL_EPISODES_SEASON_NUMBER
    val code = if (special) {
        stringResource(R.string.guide_special_episode, episode.episodeNumber)
    } else {
        val season = episode.seasonNumber.toString().padStart(2, '0')
        val number = episode.episodeNumber.toString().padStart(2, '0')
        "S${season}E$number"
    }
    Box(Modifier.width(if (special) 132.dp else 76.dp).height(34.dp)) {
        Text(
            text = code,
            color = color,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.align(Alignment.CenterStart),
        )
        LocalViewing.current[episode.detailsUrl]?.fraction?.let {
            PositionBar(it, Modifier.align(Alignment.BottomCenter), color = color)
        }
    }
}

@Composable
private fun GuideActionButton(
    label: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPrimary: Boolean = false,
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.03f else 1f,
        animationSpec = LostFilmFocus.Bouncy,
        label = "buttonScale",
    )

    val shape = LostFilmShapes.ExtraLarge
    val background = when {
        isPrimary -> DetailsAccentGold
        isFocused -> DetailsSurfaceFocused
        else -> DetailsSurfaceSoft
    }
    val borderColor = when {
        isPrimary && isFocused -> DetailsAccentGoldFocus
        isPrimary -> DetailsAccentGold
        isFocused -> DetailsAccentBlue
        else -> DetailsBorderDefault
    }
    val textColor = if (isPrimary) LocalLostFilmColors.current.onAccent else TextPrimary
    val subtitleColor = if (isPrimary) {
        LocalLostFilmColors.current.onAccentMuted
    } else {
        DetailsTextMuted
    }

    Button(
        onClick = onClick,
        shape = shape,
        colors = ButtonDefaults.buttonColors(containerColor = background),
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .border(1.5.dp, borderColor, shape)
            .onFocusChanged { isFocused = it.isFocused },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                color = textColor,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = subtitle,
                color = subtitleColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.6.sp,
            )
        }
    }
}

@Composable
private fun guideBackgroundBrush(): Brush = Brush.verticalGradient(
    0f to DetailsBackgroundTop,
    0.35f to DetailsBackgroundMid,
    1f to BackgroundPrimary,
)

@Composable
private fun SeriesGuideSeason.displayName(): String = if (seasonNumber ==
    SPECIAL_EPISODES_SEASON_NUMBER
) {
    stringResource(R.string.guide_special_episodes)
} else {
    stringResource(R.string.guide_season_number, seasonNumber)
}
