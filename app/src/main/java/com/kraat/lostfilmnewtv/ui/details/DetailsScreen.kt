package com.kraat.lostfilmnewtv.ui.details

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.network.EPISODE_POSTER_SEASON
import com.kraat.lostfilmnewtv.ui.components.PosterImage
import com.kraat.lostfilmnewtv.ui.components.ShimmerSkeletonBox
import com.kraat.lostfilmnewtv.ui.components.rememberShimmerSkeletonBrush
import com.kraat.lostfilmnewtv.ui.components.resolveArtworkForDisplay
import com.kraat.lostfilmnewtv.ui.theme.BackgroundPrimary
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentBlue
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGold
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGoldFocus
import com.kraat.lostfilmnewtv.ui.theme.DetailsBackgroundMid
import com.kraat.lostfilmnewtv.ui.theme.DetailsBackgroundTop
import com.kraat.lostfilmnewtv.ui.theme.DetailsBorderDefault
import com.kraat.lostfilmnewtv.ui.theme.DetailsSurfaceCard
import com.kraat.lostfilmnewtv.ui.theme.DetailsSurfaceFocused
import com.kraat.lostfilmnewtv.ui.theme.DetailsSurfaceSoft
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextMuted
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary
import kotlin.math.roundToInt
import kotlinx.coroutines.withTimeoutOrNull

private val detailsWhitespaceRegex = Regex("""\s+""")
private val DetailsPosterWidth = 242.dp

internal object DetailsTypography {
    val title = 30.sp
    val titleLine = 35.sp
    val episodeTitle = 22.sp
    val episodeTitleLine = 25.sp
    val description = 15.sp
    val descriptionLine = 22.sp
    val chip = 14.sp
    val chipLine = 17.sp
    val status = 15.sp
    val statusLine = 19.sp
    val action = 13.sp
    val primaryAction = 14.sp
    val actionLine = 17.sp
    val panelTitle = 16.sp
    val error = 18.sp
}

@Composable
fun DetailsScreen(
    state: DetailsUiState,
    isAuthenticated: Boolean,
    onRetry: () -> Unit,
    onWatchedClick: () -> Unit = {},
    onFavoriteClick: () -> Unit = {},
    onMovieOverviewClick: () -> Unit = {},
    onSeriesOverviewClick: () -> Unit = {},
    onSeriesGuideClick: () -> Unit = {},
    onAuthClick: () -> Unit = {},
) {
    val context = LocalContext.current
    val torrentRows = state.details?.toTorrentRows().orEmpty()

    DetailsScreen(
        state = state,
        isAuthenticated = isAuthenticated,
        availableTorrentRowsCount = torrentRows.size,
        playbackRow = torrentRows.firstOrNull(),
        torrentRows = torrentRows,
        torrServeMessage = null,
        activeTorrServeRowId = null,
        isTorrServeBusy = false,
        onRetry = onRetry,
        onWatchedClick = onWatchedClick,
        onFavoriteClick = onFavoriteClick,
        onMovieOverviewClick = onMovieOverviewClick,
        onSeriesOverviewClick = onSeriesOverviewClick,
        onSeriesGuideClick = onSeriesGuideClick,
        onAuthClick = onAuthClick,
        onOpenTorrServe = { _, url ->
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
        },
    )
}

@Composable
fun DetailsScreen(
    state: DetailsUiState,
    isAuthenticated: Boolean,
    availableTorrentRowsCount: Int,
    playbackRow: DetailsTorrentRowUiModel?,
    torrServeMessage: TorrServeMessage?,
    activeTorrServeRowId: String?,
    isTorrServeBusy: Boolean,
    onRetry: () -> Unit,
    onWatchedClick: () -> Unit = {},
    onFavoriteClick: () -> Unit = {},
    onMovieOverviewClick: () -> Unit = {},
    onSeriesOverviewClick: () -> Unit = {},
    onSeriesGuideClick: () -> Unit = {},
    onAuthClick: () -> Unit = {},
    onOpenTorrServe: (String, String) -> Unit,
    torrentRows: List<DetailsTorrentRowUiModel> = emptyList(),
) {
    when {
        state.errorMessage != null -> ErrorState(message = state.errorMessage, onRetry = onRetry)
        state.isLoading && state.details == null -> LoadingState()
        else -> ContentState(
            state = state,
            isAuthenticated = isAuthenticated,
            availableTorrentRowsCount = availableTorrentRowsCount,
            playbackRow = playbackRow,
            torrServeMessage = torrServeMessage,
            activeTorrServeRowId = activeTorrServeRowId,
            isTorrServeBusy = isTorrServeBusy,
            onWatchedClick = onWatchedClick,
            onFavoriteClick = onFavoriteClick,
            onMovieOverviewClick = onMovieOverviewClick,
            onSeriesOverviewClick = onSeriesOverviewClick,
            onSeriesGuideClick = onSeriesGuideClick,
            onAuthClick = onAuthClick,
            onOpenTorrServe = onOpenTorrServe,
            torrentRows = torrentRows,
        )
    }
}

@Composable
private fun LoadingState() {
    val shimmerBrush = rememberShimmerSkeletonBrush(
        label = "detailsSkeleton",
        baseColor = DetailsSurfaceSoft,
        baseAlpha = 0.56f,
        highlightAlpha = 0.68f,
        startOffset = -560f,
        endOffset = 1_360f,
        shimmerWidth = 520f,
        verticalOffset = 280f,
        durationMillis = 1_400,
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(detailsBackgroundBrush()),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 44.dp, top = 44.dp, end = 48.dp, bottom = 40.dp)
                .testTag("details-loading"),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(26.dp),
                verticalAlignment = Alignment.Top,
            ) {
                ShimmerSkeletonBox(
                    brush = shimmerBrush,
                    modifier = Modifier.size(width = DetailsPosterWidth, height = 360.dp),
                    shape = LostFilmShapes.ExtraLarge,
                    borderColor = DetailsBorderDefault.copy(alpha = 0.74f),
                )
                Column(
                    modifier = Modifier.padding(top = 46.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    ShimmerSkeletonBox(
                        brush = shimmerBrush,
                        modifier = Modifier.size(width = 540.dp, height = 32.dp),
                        shape = LostFilmShapes.Medium,
                    )
                    ShimmerSkeletonBox(
                        brush = shimmerBrush,
                        modifier = Modifier.size(width = 360.dp, height = 25.dp),
                        shape = LostFilmShapes.Small,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(4) { index ->
                            ShimmerSkeletonBox(
                                brush = shimmerBrush,
                                modifier = Modifier.size(width = listOf(78.dp, 72.dp, 92.dp, 64.dp)[index], height = 27.dp),
                                shape = LostFilmShapes.Pill,
                                borderColor = DetailsBorderDefault.copy(alpha = 0.58f),
                            )
                        }
                    }
                    repeat(2) { index ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ShimmerSkeletonBox(
                                brush = shimmerBrush,
                                modifier = Modifier.size(22.dp),
                                shape = LostFilmShapes.Small,
                                borderColor = DetailsBorderDefault.copy(alpha = 0.45f),
                            )
                            ShimmerSkeletonBox(
                                brush = shimmerBrush,
                                modifier = Modifier.size(width = if (index == 0) 310.dp else 250.dp, height = 16.dp),
                                shape = LostFilmShapes.Small,
                            )
                        }
                    }
                    ShimmerSkeletonBox(
                        brush = shimmerBrush,
                        modifier = Modifier.size(width = 640.dp, height = 1.dp),
                        shape = LostFilmShapes.ExtraSmall,
                    )
                    repeat(4) { index ->
                        ShimmerSkeletonBox(
                            brush = shimmerBrush,
                            modifier = Modifier.size(width = listOf(660.dp, 640.dp, 610.dp, 470.dp)[index], height = 16.dp),
                            shape = LostFilmShapes.Small,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ShimmerSkeletonBox(
                    brush = shimmerBrush,
                    modifier = Modifier.size(width = 242.dp, height = 56.dp),
                    shape = LostFilmShapes.Medium,
                    borderColor = DetailsAccentGold.copy(alpha = 0.70f),
                )
                repeat(4) { index ->
                    ShimmerSkeletonBox(
                        brush = shimmerBrush,
                        modifier = Modifier.size(width = listOf(118.dp, 104.dp, 128.dp, 152.dp)[index], height = 48.dp),
                        shape = LostFilmShapes.Medium,
                        borderColor = DetailsBorderDefault,
                    )
                }
            }
        }
    }
}

@Composable
private fun ErrorState(message: String, onRetry: () -> Unit) {
    val retryRequester = remember { FocusRequester() }

    LaunchedEffect(message) {
        withFrameNanos { }
        runCatching { retryRequester.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(detailsBackgroundBrush()),
        contentAlignment = Alignment.Center,
    ) {
        DetailsCenteredStatePanel {
            Text(text = message, color = DetailsTextSecondary, fontSize = DetailsTypography.error)
            StageButton(
                label = "Повторить",
                subtitle = "Повторить загрузку",
                onClick = onRetry,
                modifier = Modifier.focusRequester(retryRequester),
                isPrimary = true,
                actionType = DetailsStageActionType.NONE,
            )
        }
    }
}

@Composable
private fun ContentState(
    state: DetailsUiState,
    isAuthenticated: Boolean,
    availableTorrentRowsCount: Int,
    playbackRow: DetailsTorrentRowUiModel?,
    torrServeMessage: TorrServeMessage?,
    activeTorrServeRowId: String?,
    isTorrServeBusy: Boolean,
    onWatchedClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onMovieOverviewClick: () -> Unit,
    onSeriesOverviewClick: () -> Unit,
    onSeriesGuideClick: () -> Unit,
    onAuthClick: () -> Unit,
    onOpenTorrServe: (String, String) -> Unit,
    torrentRows: List<DetailsTorrentRowUiModel>,
) {
    val details = state.details
    val stageUi = buildDetailsStageUi(
        state = state,
        isAuthenticated = isAuthenticated,
        availableTorrentRowsCount = availableTorrentRowsCount,
        playbackRow = playbackRow,
        activeTorrServeRowId = activeTorrServeRowId,
        isTorrServeBusy = isTorrServeBusy,
        torrServeMessageText = torrServeMessage?.text,
        torrentRows = torrentRows,
    )

    val context = LocalContext.current
    LaunchedEffect(state.watchedStatusMessage) {
        state.watchedStatusMessage?.takeIf { it.isNotBlank() }?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(state.favoriteStatusMessage) {
        state.favoriteStatusMessage?.takeIf { it.isNotBlank() }?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(detailsBackgroundBrush()),
    ) {
        BackgroundPoster(details = details)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 44.dp, top = 44.dp, end = 48.dp, bottom = 40.dp),
        ) {
            HeroStage(
                details = details,
                stageUi = stageUi,
                onWatchedClick = onWatchedClick,
                onFavoriteClick = onFavoriteClick,
                onMovieOverviewClick = onMovieOverviewClick,
                onSeriesOverviewClick = onSeriesOverviewClick,
                onSeriesGuideClick = onSeriesGuideClick,
                onAuthClick = onAuthClick,
                onOpenTorrServe = { rowId ->
                    val row = playbackRow?.takeIf { it.rowId == rowId }
                        ?: torrentRows.firstOrNull { it.rowId == rowId }
                    if (row != null) onOpenTorrServe(row.rowId, row.url)
                },
            )
        }
        Column(
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 16.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (state.showStaleBanner) {
                DetailsStatusPanel(
                    text = "Данные показаны из кэша и могут быть устаревшими",
                    modifier = Modifier.testTag("details-stale-banner"),
                )
            }
            stageUi.playbackStatus?.let { DetailsStatusPanel(text = it, isError = true) }
        }
    }
}

@Composable
private fun BackgroundPoster(details: ReleaseDetails?) {
    val context = LocalContext.current
    Box(modifier = Modifier.fillMaxSize()) {
        val isMovie = details?.kind == ReleaseKind.MOVIE
        val backgroundImage = resolveArtworkForDisplay(details?.backdropUrl)
            ?: resolveArtworkForDisplay(details?.posterUrl.takeIf { isMovie })
        if (backgroundImage != null) {
            val request = remember(context, backgroundImage) {
                ImageRequest.Builder(context)
                    .data(backgroundImage)
                    .size(1280, 720)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                alpha = if (isMovie) 0.68f else 0.40f,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (isMovie) {
                        Brush.verticalGradient(
                            0.43f to Color.Transparent,
                            1f to BackgroundPrimary.copy(alpha = 0.82f),
                        )
                    } else {
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.36f to DetailsBackgroundMid.copy(alpha = 0.7f),
                            1f to BackgroundPrimary,
                        )
                    },
                ),
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (isMovie) {
                        Brush.horizontalGradient(
                            0f to LocalLostFilmColors.current.scrim.copy(alpha = 0.949f),
                            0.48f to LocalLostFilmColors.current.scrim.copy(alpha = 0.8039f),
                            1f to LocalLostFilmColors.current.scrim.copy(alpha = 0.149f),
                        )
                    } else {
                        Brush.horizontalGradient(
                            0f to LocalLostFilmColors.current.scrim.copy(alpha = 0.82f),
                            0.57f to LocalLostFilmColors.current.scrim.copy(alpha = 0.52f),
                            1f to LocalLostFilmColors.current.scrim.copy(alpha = 0.22f),
                        )
                    },
                ),
        )
    }
}

@Composable
private fun HeroStage(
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
                label = "",
                subtitle = "",
                actionType = DetailsStageActionType.OPEN_MORE_ACTIONS,
            )
        } else {
            null
        }
    }
    val secondaryActions = stageUi.secondaryActions + listOfNotNull(moreAction)
    var isPrimaryActionFocused by remember(stageUi.primaryAction.actionId, stageUi.title) { mutableStateOf(false) }
    var isOverflowPanelVisible by remember(stageUi.title, overflowActions.map { it.actionId }) { mutableStateOf(false) }
    val moreActionRequester = remember { FocusRequester() }

    LaunchedEffect(stageUi.primaryAction.actionId, stageUi.title) {
        requestDetailsFocusWhenReady(
            requester = primaryActionRequester,
            isFocused = { isPrimaryActionFocused },
        )
    }

    val isMovie = details?.kind == ReleaseKind.MOVIE
    val actions: @Composable (Modifier) -> Unit = { modifier ->
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(26.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StageButton(
                label = stageUi.primaryAction.label,
                subtitle = stageUi.primaryAction.subtitle,
                qualityLabel = stageUi.primaryAction.qualityLabel,
                onClick = primaryActionClickHandler(
                    action = stageUi.primaryAction,
                    onAuthClick = onAuthClick,
                    onOpenTorrServe = { stageUi.primaryAction.rowId?.let(onOpenTorrServe) },
                ),
                modifier = Modifier
                    .width(DetailsPosterWidth)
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
                        label = action.label,
                        subtitle = action.subtitle,
                        onClick = detailsActionClickHandler(
                            action = action,
                            onWatchedClick = onWatchedClick,
                            onFavoriteClick = onFavoriteClick,
                            onMovieOverviewClick = onMovieOverviewClick,
                            onSeriesOverviewClick = onSeriesOverviewClick,
                            onSeriesGuideClick = onSeriesGuideClick,
                            onMoreClick = { isOverflowPanelVisible = true },
                        ),
                        modifier = (if (action == moreAction) {
                            Modifier.width(48.dp).focusRequester(moreActionRequester)
                        } else {
                            val minWidth = Modifier.widthIn(min = 80.dp)
                            if (action.actionType == DetailsStageActionType.TOGGLE_WATCHED) {
                                minWidth.weight(1f, fill = false)
                            } else {
                                minWidth
                            }
                        }).keepDetailsActionRowFocus().testTag(secondaryActionTag(action)),
                        enabled = action.enabled,
                        isHighlighted = action.isHighlighted,
                        isSecondary = true,
                        actionType = action.actionType,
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
                        buildDetailsMetaChips(details = details, heroMetaLine = stageUi.heroMetaLine)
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
                        DetailsInfoRow(
                            text = stageUi.heroStatusLine,
                            modifier = Modifier.testTag("details-hero-status").semantics {
                                contentDescription = "Статус сериала. ${stageUi.heroStatusLine}"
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
    val title = listOfNotNull(details.titleRu, details.originalReleaseYear?.toString()).joinToString("  ·  ")
    val facts = listOfNotNull(
        metadata?.genres?.joinToString(", ")?.takeIf { it.isNotBlank() },
        metadata?.durationMinutes?.let { "$it мин" },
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

private fun buildDetailsMetaChips(
    details: ReleaseDetails?,
    heroMetaLine: String,
): List<String> {
    return listOfNotNull(
        heroMetaLine.takeIf { it.isNotBlank() },
        details?.releaseDateRu?.takeIf { it.isNotBlank() },
    )
}

@Composable
private fun DetailsInfoRow(
    text: String,
    modifier: Modifier = Modifier,
) {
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

private fun buildDetailsDescription(details: ReleaseDetails?): String {
    if (details == null) return ""
    return when (details.kind) {
        ReleaseKind.SERIES -> details.episodeOverviewRu
            ?.replace(detailsWhitespaceRegex, " ")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            .orEmpty()
        ReleaseKind.MOVIE -> (details.episodeOverviewRu?.takeIf { it.isNotBlank() } ?: details.movieOverviewRu)
            ?.replace(detailsWhitespaceRegex, " ")
            ?.trim()
            .orEmpty()
    }
}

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
                    listOf(LocalLostFilmColors.current.posterPlaceholderTop, LocalLostFilmColors.current.posterPlaceholderMid, LocalLostFilmColors.current.posterPlaceholderEnd),
                ),
            )
            .border(1.dp, DetailsBorderDefault.copy(alpha = 0.74f), LostFilmShapes.ExtraLarge),
    ) {
        if (details != null) {
            val episodeSeason = details.seasonNumber?.takeIf { details.kind == ReleaseKind.SERIES && it > 0 }
            val posterModel = resolveArtworkForDisplay(details.posterUrl)?.let { url ->
                remember(context, url, posterWidthPx, posterHeightPx, episodeSeason) {
                    ImageRequest.Builder(context)
                        .data(url)
                        .size(posterWidthPx, posterHeightPx)
                        .apply {
                            if (episodeSeason != null) setParameter(EPISODE_POSTER_SEASON, episodeSeason)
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

@Composable
internal fun StageButton(
    label: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isPrimary: Boolean = false,
    isSecondary: Boolean = false,
    isHighlighted: Boolean = false,
    actionType: DetailsStageActionType = DetailsStageActionType.NONE,
    qualityLabel: String? = null,
    onFocusedChange: (Boolean) -> Unit = {},
) {
    var isFocused by remember { mutableStateOf(false) }
    val isInteractionEnabled = enabled
    val scale by animateFloatAsState(
        targetValue = if (isFocused && isInteractionEnabled) 1.04f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "buttonScale",
    )

    val background = when {
        !enabled -> DetailsSurfaceSoft.copy(alpha = 0.6f)
        isPrimary -> DetailsAccentGold
        isFocused -> DetailsSurfaceFocused
        isSecondary -> DetailsSurfaceSoft
        else -> DetailsSurfaceCard
    }
    val border = when {
        isPrimary && isFocused -> DetailsAccentGoldFocus
        isPrimary -> DetailsAccentGold
        isHighlighted && isFocused -> DetailsAccentGoldFocus
        isFocused -> DetailsAccentBlue
        isHighlighted -> Color.Transparent
        else -> DetailsBorderDefault
    }
    val textColor = when {
        isPrimary -> LocalLostFilmColors.current.onAccent
        isHighlighted -> DetailsAccentGold
        else -> TextPrimary
    }
    val subtitleColor = when {
        isPrimary -> LocalLostFilmColors.current.onAccentMuted
        isHighlighted -> DetailsAccentGoldFocus
        else -> DetailsTextMuted
    }
    val isIconOnly = !isPrimary && label.isBlank() && subtitle.isBlank()

    Button(
        onClick = {
            if (isInteractionEnabled) {
                onClick()
            }
        },
        enabled = true,
        shape = LostFilmShapes.Medium,
        contentPadding = PaddingValues(
            horizontal = if (isPrimary) 16.dp else 10.dp,
            vertical = 0.dp,
        ),
        colors = ButtonDefaults.buttonColors(
            containerColor = background,
            disabledContainerColor = DetailsSurfaceSoft.copy(alpha = 0.55f),
        ),
        modifier = modifier
            .semantics {
                if (!enabled) disabled()
                if (actionType == DetailsStageActionType.TOGGLE_WATCHED) selected = isHighlighted
            }
            .height(if (isPrimary) 56.dp else 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                if (isPrimary) transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .border(if (isFocused) 2.dp else 1.dp, border, LostFilmShapes.Medium)
            .onFocusChanged {
                isFocused = it.isFocused
                onFocusedChange(it.isFocused)
            },
    ) {
        Row(
            modifier = if (isPrimary || isIconOnly) Modifier.fillMaxWidth() else Modifier,
            horizontalArrangement = when {
                isIconOnly -> Arrangement.Center
                isPrimary -> Arrangement.spacedBy(12.dp)
                else -> Arrangement.spacedBy(6.dp)
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StageButtonIcon(
                actionType = actionType,
                isPrimary = isPrimary,
                label = label,
                tint = if (enabled) textColor else DetailsTextMuted,
            )
            if (!isIconOnly) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(if (isPrimary) 1.dp else 0.dp),
                    modifier = if (isPrimary) Modifier.weight(1f) else Modifier,
                ) {
                    Text(
                        text = label,
                        color = if (enabled) textColor else DetailsTextMuted,
                        fontSize = if (isPrimary) DetailsTypography.primaryAction else DetailsTypography.action,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = DetailsTypography.actionLine,
                        maxLines = if (isPrimary) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isPrimary && qualityLabel == null && subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            color = if (enabled) subtitleColor else DetailsTextMuted.copy(alpha = 0.8f),
                            fontSize = DetailsTypography.action,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (isPrimary && !qualityLabel.isNullOrBlank()) {
                Text(
                    text = qualityLabel,
                    color = subtitleColor,
                    fontSize = DetailsTypography.action,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .widthIn(max = 92.dp)
                        .background(LocalLostFilmColors.current.onAccent.copy(alpha = 0.12f), LostFilmShapes.Small)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun StageButtonIcon(
    actionType: DetailsStageActionType,
    isPrimary: Boolean,
    label: String,
    tint: Color,
) {
    val modifier = Modifier.size(if (isPrimary) 32.dp else 18.dp).semantics {
        contentDescription = label.ifBlank { "Выбор качества" }
    }
    if (isPrimary && actionType != DetailsStageActionType.OPEN_AUTH) {
        PrimaryPlayIcon(tint = DetailsAccentGold, modifier = modifier)
    } else {
        when (actionType) {
            DetailsStageActionType.OPEN_SERIES_OVERVIEW -> InfoIcon(tint = tint, modifier = modifier)
            DetailsStageActionType.OPEN_MOVIE_OVERVIEW -> InfoIcon(tint = tint, modifier = modifier)
            DetailsStageActionType.OPEN_SERIES_GUIDE -> EpisodeListIcon(tint = tint, modifier = modifier)
            DetailsStageActionType.TOGGLE_FAVORITE -> HeartIcon(tint = tint, modifier = modifier)
            DetailsStageActionType.TOGGLE_WATCHED -> WatchedIcon(tint = tint, modifier = modifier)
            DetailsStageActionType.OPEN_TORRSERVE -> PrimaryPlayIcon(tint = tint, modifier = modifier)
            DetailsStageActionType.OPEN_MORE_ACTIONS -> MoreIcon(tint = tint, modifier = modifier)
            else -> InfoIcon(tint = tint, modifier = modifier)
        }
    }
}

@Composable
private fun PrimaryPlayIcon(tint: Color, modifier: Modifier) {
    val circleColor = LocalLostFilmColors.current.onAccent.copy(alpha = 0.92f)
    Canvas(modifier = modifier) {
        val radius = size.minDimension / 2f
        drawCircle(color = circleColor, radius = radius)
        val triangle = Path().apply {
            moveTo(size.width * 0.43f, size.height * 0.33f)
            lineTo(size.width * 0.43f, size.height * 0.67f)
            lineTo(size.width * 0.68f, size.height * 0.50f)
            close()
        }
        drawPath(path = triangle, color = tint)
    }
}

@Composable
private fun InfoIcon(tint: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = 1.55.dp.toPx()
        drawCircle(
            color = tint.copy(alpha = 0.92f),
            radius = size.minDimension * 0.43f,
            style = Stroke(width = strokeWidth),
        )
        drawCircle(
            color = tint.copy(alpha = 0.96f),
            radius = 1.15.dp.toPx(),
            center = Offset(size.width * 0.50f, size.height * 0.34f),
        )
        drawLine(
            color = tint.copy(alpha = 0.96f),
            start = Offset(size.width * 0.50f, size.height * 0.45f),
            end = Offset(size.width * 0.50f, size.height * 0.66f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun EpisodeListIcon(tint: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = 1.45.dp.toPx()
        drawRoundRect(
            color = tint.copy(alpha = 0.9f),
            topLeft = Offset(size.width * 0.18f, size.height * 0.18f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.64f, size.height * 0.64f),
            cornerRadius = CornerRadius(2.8.dp.toPx(), 2.8.dp.toPx()),
            style = Stroke(width = strokeWidth),
        )
        val rows = listOf(0.38f, 0.50f, 0.62f)
        rows.forEach { yFactor ->
            val y = size.height * yFactor
            drawCircle(
                color = tint.copy(alpha = 0.95f),
                radius = 0.85.dp.toPx(),
                center = Offset(size.width * 0.36f, y),
            )
            drawLine(
                color = tint.copy(alpha = 0.95f),
                start = Offset(size.width * 0.45f, y),
                end = Offset(size.width * 0.64f, y),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun HeartIcon(tint: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = 1.65.dp.toPx()
        val path = Path().apply {
            moveTo(size.width * 0.50f, size.height * 0.76f)
            cubicTo(size.width * 0.19f, size.height * 0.54f, size.width * 0.15f, size.height * 0.37f, size.width * 0.26f, size.height * 0.27f)
            cubicTo(size.width * 0.36f, size.height * 0.18f, size.width * 0.47f, size.height * 0.24f, size.width * 0.50f, size.height * 0.34f)
            cubicTo(size.width * 0.53f, size.height * 0.24f, size.width * 0.64f, size.height * 0.18f, size.width * 0.74f, size.height * 0.27f)
            cubicTo(size.width * 0.85f, size.height * 0.37f, size.width * 0.81f, size.height * 0.54f, size.width * 0.50f, size.height * 0.76f)
        }
        drawPath(
            path = path,
            color = tint.copy(alpha = 0.95f),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
private fun WatchedIcon(tint: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = 1.55.dp.toPx()
        drawCircle(
            color = tint.copy(alpha = 0.92f),
            radius = size.minDimension * 0.43f,
            style = Stroke(width = strokeWidth),
        )
        val path = Path().apply {
            moveTo(size.width * 0.32f, size.height * 0.51f)
            lineTo(size.width * 0.45f, size.height * 0.64f)
            lineTo(size.width * 0.70f, size.height * 0.36f)
        }
        drawPath(
            path = path,
            color = tint.copy(alpha = 0.96f),
            style = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
private fun MoreIcon(tint: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val radius = size.minDimension * 0.09f
        val centerY = size.height * 0.5f
        listOf(0.28f, 0.5f, 0.72f).forEach { centerX ->
            drawCircle(color = tint, radius = radius, center = Offset(size.width * centerX, centerY))
        }
    }
}

@Composable
private fun detailsBackgroundBrush(): Brush {
    return Brush.verticalGradient(
        0f to DetailsBackgroundTop,
        0.35f to DetailsBackgroundMid,
        1f to BackgroundPrimary,
    )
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

private fun secondaryActionTag(action: DetailsStageActionUiModel): String {
    return when (action.actionType) {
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
}

private fun primaryActionClickHandler(
    action: DetailsStageActionUiModel,
    onAuthClick: () -> Unit,
    onOpenTorrServe: () -> Unit,
): () -> Unit {
    return when (action.actionType) {
        DetailsStageActionType.OPEN_AUTH -> onAuthClick
        DetailsStageActionType.OPEN_TORRSERVE -> onOpenTorrServe
        else -> ({})
    }
}

private fun detailsActionClickHandler(
    action: DetailsStageActionUiModel,
    onWatchedClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onMovieOverviewClick: () -> Unit,
    onSeriesOverviewClick: () -> Unit,
    onSeriesGuideClick: () -> Unit,
    onMoreClick: () -> Unit,
): () -> Unit {
    return when (action.actionType) {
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
            focusMoved = runCatching { requester.requestFocus(); true }.getOrDefault(false)
        }
    }
    return focusMoved || isFocused()
}
