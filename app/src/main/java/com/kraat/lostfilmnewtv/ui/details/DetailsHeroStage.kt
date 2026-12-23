package com.kraat.lostfilmnewtv.ui.details

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.request.ImageRequest
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.network.EPISODE_POSTER_SEASON
import com.kraat.lostfilmnewtv.data.network.PREFER_SERIES_PORTRAIT
import com.kraat.lostfilmnewtv.playback.playbackTime
import com.kraat.lostfilmnewtv.ui.components.LocalViewing
import com.kraat.lostfilmnewtv.ui.components.PosterImage
import com.kraat.lostfilmnewtv.ui.components.resolveArtworkForDisplay
import com.kraat.lostfilmnewtv.ui.components.tvLongPressClickable
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGold
import com.kraat.lostfilmnewtv.ui.theme.DetailsBorderDefault
import com.kraat.lostfilmnewtv.ui.theme.DetailsSurfaceSoft
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary
import kotlin.math.roundToInt
import kotlinx.coroutines.withTimeoutOrNull

private val detailsWhitespaceRegex = Regex("""\s+""")

@Composable
internal fun DetailsHeroStage(
    onRestart: () -> Unit = {},
    details: ReleaseDetails?,
    stageUi: DetailsStageUiModel,
    onWatchedClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onMovieOverviewClick: () -> Unit,
    onSeriesOverviewClick: () -> Unit,
    onSeriesGuideClick: () -> Unit,
    onAuthClick: () -> Unit,
    onOpenTorrServe: (String) -> Unit,
) {
    val primaryActionRequester = remember(stageUi.primaryAction.actionId) { FocusRequester() }
    val overflowActions = stageUi.overflowActions
    val moreAction = remember(overflowActions.map { it.actionId }) {
        if (overflowActions.isNotEmpty()) {
            DetailsStageActionUiModel(
                actionId = "more-actions",
                rowId = null,
                label = DetailsUiText.Literal(""),
                subtitle = DetailsUiText.Literal(""),
                actionType = DetailsStageActionType.OPEN_MORE_ACTIONS,
            )
        } else {
            null
        }
    }
    val secondaryActions = stageUi.secondaryActions + listOfNotNull(moreAction)
    var isPrimaryActionFocused by remember(stageUi.primaryAction.actionId, stageUi.title) {
        mutableStateOf(false)
    }
    var isOverflowPanelVisible by remember(
        stageUi.title,
        overflowActions.map {
            it.actionId
        },
    ) { mutableStateOf(false) }
    val moreActionRequester = remember { FocusRequester() }
    val watchedActionRequester = remember { FocusRequester() }
    var isWatchedActionFocused by remember(stageUi.title) { mutableStateOf(false) }

    LaunchedEffect(stageUi.primaryAction.actionId, stageUi.title) {
        requestDetailsFocusWhenReady(
            requester = primaryActionRequester,
            isFocused = { isWatchedActionFocused || isPrimaryActionFocused },
        )
    }

    // Возврат из внешнего плеера: фокус — на watched-кнопку, чтобы сразу было видно
    // результат отметки и можно было её снять/подтвердить одним нажатием.
    LaunchedEffect(stageUi.watchedFocusRequestVersion) {
        if (stageUi.watchedFocusRequestVersion > 0) {
            requestDetailsFocusWhenReady(
                requester = watchedActionRequester,
                isFocused = { isWatchedActionFocused },
            )
        }
    }

    val isMovie = details?.kind == ReleaseKind.MOVIE
    val saved = details?.let { LocalViewing.current[it.detailsUrl] }
        ?.takeIf { stageUi.primaryAction.rowId != null }
    val play = primaryActionClickHandler(
        action = stageUi.primaryAction,
        onAuthClick = onAuthClick,
        onOpenTorrServe = { stageUi.primaryAction.rowId?.let(onOpenTorrServe) },
    )
    val actions: @Composable (Modifier) -> Unit = { modifier ->
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(26.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StageButton(
                label = saved?.let { stringResource(R.string.resume_at, playbackTime(it.position)) }
                    ?: stageUi.primaryAction.label.resolve(),
                subtitle = saved?.takeIf { it.duration > 0 }?.let {
                    stringResource(
                        R.string.resume_time,
                        playbackTime(it.position),
                        playbackTime(it.duration),
                    ) +
                        "  " + stageUi.primaryAction.qualityLabel.orEmpty()
                } ?: stageUi.primaryAction.subtitle.resolve(),
                qualityLabel = stageUi.primaryAction.qualityLabel
                    .takeIf { saved?.fraction == null },
                fraction = saved?.fraction,
                onClick = play,
                modifier = Modifier
                    .width(DetailsPosterWidth)
                    .tvLongPressClickable(
                        onLongClick = onRestart.takeIf {
                            saved != null && stageUi.primaryAction.enabled
                        },
                        onClick = play,
                    )
                    .focusRequester(primaryActionRequester)
                    .keepDetailsActionRowFocus()
                    .testTag(primaryActionTag(stageUi.primaryAction)),
                isPrimary = true,
                actionType = stageUi.primaryAction.actionType,
                enabled = stageUi.primaryAction.enabled,
                onFocusedChange = { isPrimaryActionFocused = it },
            )
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                secondaryActions.forEach { action ->
                    StageButton(
                        label = action.label.resolve(),
                        subtitle = action.subtitle.resolve(),
                        onClick = detailsActionClickHandler(
                            action = action,
                            onWatchedClick = onWatchedClick,
                            onFavoriteClick = onFavoriteClick,
                            onMovieOverviewClick = onMovieOverviewClick,
                            onSeriesOverviewClick = onSeriesOverviewClick,
                            onSeriesGuideClick = onSeriesGuideClick,
                            onMoreClick = { isOverflowPanelVisible = true },
                        ),
                        modifier = (
                            if (action == moreAction) {
                                Modifier.width(48.dp).focusRequester(moreActionRequester)
                            } else {
                                val minWidth = Modifier.widthIn(min = 80.dp)
                                if (action.actionType == DetailsStageActionType.TOGGLE_WATCHED) {
                                    minWidth.weight(1f, fill = false)
                                        .focusRequester(watchedActionRequester)
                                } else {
                                    minWidth
                                }
                            }
                            ).keepDetailsActionRowFocus().testTag(secondaryActionTag(action)),
                        enabled = action.enabled,
                        isHighlighted = action.isHighlighted,
                        isSecondary = true,
                        actionType = action.actionType,
                        onFocusedChange = if (
                            action.actionType == DetailsStageActionType.TOGGLE_WATCHED
                        ) {
                            { focused -> isWatchedActionFocused = focused }
                        } else {
                            {}
                        },
                    )
                }
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
    ) {
        if (isMovie) {
            Column(
                modifier = Modifier.align(Alignment.CenterStart).testTag("details-movie-stage"),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                MovieDetailsInfo(details)
                actions(Modifier)
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopStart),
                horizontalArrangement = Arrangement.spacedBy(26.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(modifier = Modifier.width(DetailsPosterWidth)) {
                    PosterCard(details = details)
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 46.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = stageUi.title.ifBlank { "Details" },
                        color = TextPrimary,
                        fontSize = DetailsTypography.title,
                        fontWeight = FontWeight.Bold,
                        lineHeight = DetailsTypography.titleLine,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (stageUi.heroEpisodeTitle.isNotBlank()) {
                        Text(
                            text = stageUi.heroEpisodeTitle,
                            color = DetailsAccentGold,
                            fontSize = DetailsTypography.episodeTitle,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = DetailsTypography.episodeTitleLine,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val metaChips = remember(details, stageUi.heroMetaLine) {
                        buildDetailsMetaChips(
                            details = details,
                            heroMetaLine = stageUi.heroMetaLine,
                        )
                    }
                    if (metaChips.isNotEmpty()) {
                        Row(
                            modifier = Modifier.testTag("details-hero-meta"),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            metaChips.forEach { chip ->
                                DetailsMetaChip(text = chip)
                            }
                        }
                    }
                    if (stageUi.heroStatusLine.isNotBlank()) {
                        val statusDescription = stringResource(
                            R.string.details_series_status_description,
                            stageUi.heroStatusLine,
                        )
                        DetailsInfoRow(
                            text = stageUi.heroStatusLine,
                            modifier = Modifier.testTag("details-hero-status").semantics {
                                contentDescription = statusDescription
                            },
                        )
                    }
                    DetailsDivider()
                    DetailsDescription(details = details)
                }
            }

            actions(Modifier.align(Alignment.BottomStart))
        }
        if (isOverflowPanelVisible && overflowActions.isNotEmpty()) {
            DetailsOverflowActionsPanel(
                actions = overflowActions,
                onDismiss = {
                    isOverflowPanelVisible = false
                    moreActionRequester.requestFocus()
                },
                onActionClick = { action ->
                    isOverflowPanelVisible = false
                    moreActionRequester.requestFocus()
                    action.rowId?.let(onOpenTorrServe)
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MovieDetailsInfo(details: ReleaseDetails) {
    val metadata = details.movieMetadata
    val title = listOfNotNull(
        details.titleRu,
        details.originalReleaseYear?.toString(),
    ).joinToString("  ·  ")
    val facts = listOfNotNull(
        metadata?.genres?.joinToString(", ")?.takeIf { it.isNotBlank() },
        metadata?.durationMinutes?.let { stringResource(R.string.release_duration_minutes, it) },
        metadata?.imdbRating?.let { "IMDb $it" },
    )
    Column(
        modifier = Modifier.widthIn(max = 572.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title,
            color = TextPrimary,
            fontSize = DetailsTypography.title,
            lineHeight = DetailsTypography.titleLine,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (facts.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.testTag("details-hero-meta"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                facts.forEach { DetailsMetaChip(it) }
            }
        }
        DetailsDescription(details)
    }
}

@Composable
private fun DetailsMetaChip(text: String) {
    Box(
        modifier = Modifier
            .clip(LostFilmShapes.Pill)
            .background(DetailsSurfaceSoft.copy(alpha = 0.72f))
            .border(1.dp, DetailsBorderDefault.copy(alpha = 0.58f), LostFilmShapes.Pill)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = DetailsTextSecondary,
            fontSize = DetailsTypography.chip,
            fontWeight = FontWeight.SemiBold,
            lineHeight = DetailsTypography.chipLine,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun buildDetailsMetaChips(details: ReleaseDetails?, heroMetaLine: String): List<String> =
    listOfNotNull(
        heroMetaLine.takeIf { it.isNotBlank() },
        details?.releaseDateRu?.takeIf { it.isNotBlank() },
    )

@Composable
private fun DetailsInfoRow(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(LostFilmShapes.Small)
                .background(DetailsSurfaceSoft.copy(alpha = 0.72f))
                .border(1.dp, DetailsBorderDefault.copy(alpha = 0.45f), LostFilmShapes.Small),
            contentAlignment = Alignment.Center,
        ) {
            DetailsClockIcon(tint = DetailsTextSecondary)
        }
        Text(
            text = text,
            color = DetailsTextSecondary,
            fontSize = DetailsTypography.status,
            lineHeight = DetailsTypography.statusLine,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DetailsClockIcon(tint: Color) {
    Canvas(modifier = Modifier.size(13.dp)) {
        val strokeWidth = 1.15.dp.toPx()
        drawCircle(
            color = tint.copy(alpha = 0.92f),
            radius = size.minDimension * 0.38f,
            style = Stroke(width = strokeWidth),
        )
        drawLine(
            color = tint.copy(alpha = 0.92f),
            start = Offset(size.width * 0.50f, size.height * 0.50f),
            end = Offset(size.width * 0.50f, size.height * 0.31f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint.copy(alpha = 0.92f),
            start = Offset(size.width * 0.50f, size.height * 0.50f),
            end = Offset(size.width * 0.64f, size.height * 0.58f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun DetailsDivider() {
    Box(
        modifier = Modifier
            .width(640.dp)
            .height(1.dp)
            .background(DetailsBorderDefault.copy(alpha = 0.38f)),
    )
}

@Composable
private fun DetailsDescription(details: ReleaseDetails?) {
    val description = buildDetailsDescription(details)
    if (description.isBlank()) return

    Text(
        text = description,
        color = DetailsTextSecondary,
        fontSize = DetailsTypography.description,
        lineHeight = DetailsTypography.descriptionLine,
        maxLines = 4,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .widthIn(max = 660.dp)
            .testTag("details-description"),
    )
}

private fun buildDetailsDescription(details: ReleaseDetails?): String = details?.episodeOverviewRu
    ?.replace(detailsWhitespaceRegex, " ")
    ?.trim()
    .orEmpty()

@Composable
private fun PosterCard(details: ReleaseDetails?) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val posterWidthPx = with(density) { DetailsPosterWidth.toPx().roundToInt().coerceAtLeast(1) }
    val posterHeightPx = with(density) { 360.dp.toPx().roundToInt().coerceAtLeast(1) }
    Box(
        modifier = Modifier
            .size(width = DetailsPosterWidth, height = 360.dp)
            .shadow(28.dp, LostFilmShapes.ExtraLarge)
            .clip(LostFilmShapes.ExtraLarge)
            .background(
                Brush.verticalGradient(
                    listOf(
                        LocalLostFilmColors.current.posterPlaceholderTop,
                        LocalLostFilmColors.current.posterPlaceholderMid,
                        LocalLostFilmColors.current.posterPlaceholderEnd,
                    ),
                ),
            )
            .border(1.dp, DetailsBorderDefault.copy(alpha = 0.74f), LostFilmShapes.ExtraLarge),
    ) {
        if (details != null) {
            val episodeSeason = details.seasonNumber?.takeIf {
                details.kind == ReleaseKind.SERIES &&
                    it > 0
            }
            val posterModel = resolveArtworkForDisplay(details.posterUrl)?.let { url ->
                remember(context, url, posterWidthPx, posterHeightPx, episodeSeason) {
                    ImageRequest.Builder(context)
                        .data(url)
                        .size(posterWidthPx, posterHeightPx)
                        .apply {
                            if (episodeSeason != null) {
                                extras.set(EPISODE_POSTER_SEASON, episodeSeason)
                            } else if (details.kind == ReleaseKind.SERIES) {
                                extras.set(PREFER_SERIES_PORTRAIT, true)
                            }
                        }
                        .build()
                }
            }
            PosterImage(
                model = posterModel,
                contentDescription = details.titleRu,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
                alpha = 0.92f,
                fillLandscapeBackground = false,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.54f to Color.Transparent,
                        1f to LocalLostFilmColors.current.scrim.copy(alpha = 0.7216f),
                    ),
                ),
        )
    }
}

private fun Modifier.keepDetailsActionRowFocus(): Modifier = focusProperties {
    up = FocusRequester.Cancel
    down = FocusRequester.Cancel
}

private fun primaryActionTag(action: DetailsStageActionUiModel): String {
    val rowId = action.rowId ?: return "details-primary-action"
    return when (action.actionType) {
        DetailsStageActionType.OPEN_TORRSERVE -> "torrent-torrserve-$rowId"
        DetailsStageActionType.OPEN_AUTH -> "details-primary-action"
        DetailsStageActionType.TOGGLE_WATCHED -> "details-primary-action"
        DetailsStageActionType.TOGGLE_FAVORITE -> "details-primary-action"
        DetailsStageActionType.OPEN_MOVIE_OVERVIEW -> "details-primary-action"
        DetailsStageActionType.OPEN_SERIES_OVERVIEW -> "details-primary-action"
        DetailsStageActionType.OPEN_SERIES_GUIDE -> "details-primary-action"
        DetailsStageActionType.OPEN_MORE_ACTIONS -> "details-primary-action"
        DetailsStageActionType.NONE -> "details-primary-action"
    }
}

private fun secondaryActionTag(action: DetailsStageActionUiModel): String =
    when (action.actionType) {
        DetailsStageActionType.TOGGLE_WATCHED -> "details-watched-action"
        DetailsStageActionType.TOGGLE_FAVORITE -> "details-favorite-action"
        DetailsStageActionType.OPEN_MOVIE_OVERVIEW -> "details-movie-description-action"
        DetailsStageActionType.OPEN_SERIES_OVERVIEW -> "details-series-overview-action"
        DetailsStageActionType.OPEN_SERIES_GUIDE -> "details-series-guide-action"
        DetailsStageActionType.OPEN_MORE_ACTIONS -> "details-more-action"
        DetailsStageActionType.OPEN_TORRSERVE -> "details-secondary-${action.actionId}"
        DetailsStageActionType.OPEN_AUTH -> "details-secondary-${action.actionId}"
        DetailsStageActionType.NONE -> "details-secondary-${action.actionId}"
    }

private fun primaryActionClickHandler(
    action: DetailsStageActionUiModel,
    onAuthClick: () -> Unit,
    onOpenTorrServe: () -> Unit,
): () -> Unit = when (action.actionType) {
    DetailsStageActionType.OPEN_AUTH -> onAuthClick
    DetailsStageActionType.OPEN_TORRSERVE -> onOpenTorrServe
    else -> ({})
}

private fun detailsActionClickHandler(
    action: DetailsStageActionUiModel,
    onWatchedClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onMovieOverviewClick: () -> Unit,
    onSeriesOverviewClick: () -> Unit,
    onSeriesGuideClick: () -> Unit,
    onMoreClick: () -> Unit,
): () -> Unit = when (action.actionType) {
    DetailsStageActionType.TOGGLE_WATCHED -> onWatchedClick
    DetailsStageActionType.TOGGLE_FAVORITE -> onFavoriteClick
    DetailsStageActionType.OPEN_MOVIE_OVERVIEW -> onMovieOverviewClick
    DetailsStageActionType.OPEN_SERIES_OVERVIEW -> onSeriesOverviewClick
    DetailsStageActionType.OPEN_SERIES_GUIDE -> onSeriesGuideClick
    DetailsStageActionType.OPEN_MORE_ACTIONS -> onMoreClick
    DetailsStageActionType.OPEN_TORRSERVE,
    DetailsStageActionType.OPEN_AUTH,
    DetailsStageActionType.NONE,
    -> ({})
}

private suspend fun requestDetailsFocusWhenReady(
    requester: FocusRequester,
    isFocused: () -> Boolean,
): Boolean {
    if (isFocused()) {
        return true
    }

    var focusMoved = false
    withTimeoutOrNull(1_000L) {
        while (!isFocused()) {
            withFrameNanos { }
            focusMoved = runCatching {
                requester.requestFocus()
                true
            }.getOrDefault(false)
        }
    }
    return focusMoved || isFocused()
}
