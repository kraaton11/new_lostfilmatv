package com.kraat.lostfilmnewtv.ui.details

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.playback.ViewingPosition
import com.kraat.lostfilmnewtv.playback.playbackTime
import com.kraat.lostfilmnewtv.ui.components.LocalViewing
import com.kraat.lostfilmnewtv.ui.components.PositionBar
import com.kraat.lostfilmnewtv.ui.components.tvLongPressClickable
import com.kraat.lostfilmnewtv.ui.home.LostFilmWordmark
import com.kraat.lostfilmnewtv.ui.home.loopingTitle
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGold
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary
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
    val overviewRequester = remember { FocusRequester() }
    val guideRequester = remember { FocusRequester() }
    var guidePending by rememberSaveable(stageUi.title) { mutableStateOf(false) }
    val returningFromGuide = remember(stageUi.title) { guidePending }
    var guideFocused by remember { mutableStateOf(false) }
    var overviewPending by rememberSaveable(stageUi.title) { mutableStateOf(false) }
    val returningFromOverview = remember(stageUi.title) { overviewPending }
    var overviewFocused by remember { mutableStateOf(false) }
    val watchedActionRequester = remember { FocusRequester() }
    var isWatchedActionFocused by remember(stageUi.title) { mutableStateOf(false) }

    LaunchedEffect(stageUi.primaryAction.actionId, stageUi.title) {
        if (guidePending) {
            guidePending = false
            requestDetailsFocusWhenReady(guideRequester) { guideFocused }
            return@LaunchedEffect
        }
        if (overviewPending) {
            overviewPending = false
            requestDetailsFocusWhenReady(overviewRequester) { overviewFocused }
            return@LaunchedEffect
        }
        requestDetailsFocusWhenReady(
            requester = primaryActionRequester,
            isFocused = { overviewFocused || isWatchedActionFocused || isPrimaryActionFocused },
        )
    }

    // Возврат из внешнего плеера: фокус — на watched-кнопку, чтобы сразу было видно
    // результат отметки и можно было её снять/подтвердить одним нажатием.
    val initialVersion = remember { stageUi.watchedFocusRequestVersion }
    LaunchedEffect(stageUi.watchedFocusRequestVersion) {
        val version = stageUi.watchedFocusRequestVersion
        val returnedToContent = returningFromOverview || returningFromGuide
        if (version > 0 && !(returnedToContent && version == initialVersion)) {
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
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StageButton(
                label = if (saved != null) {
                    stringResource(R.string.resume_short)
                } else {
                    stageUi.primaryAction.label.resolve()
                },
                subtitle = if (saved == null) {
                    stageUi.primaryAction.qualityLabel?.takeIf { it.isNotBlank() }
                        ?: stageUi.primaryAction.subtitle.resolve()
                } else {
                    ""
                },
                onClick = play,
                modifier = Modifier
                    .width(DetailsWatchWidth)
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
                modifier = Modifier
                    .weight(1f, fill = false)
                    .widthIn(max = 220.dp * secondaryActions.size),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                secondaryActions.forEach { action ->
                    val type = action.actionType
                    val overview = type == DetailsStageActionType.OPEN_MOVIE_OVERVIEW ||
                        type == DetailsStageActionType.OPEN_SERIES_OVERVIEW
                    StageButton(
                        label = action.label.resolve(),
                        subtitle = action.subtitle.resolve(),
                        onClick = detailsActionClickHandler(
                            action = action,
                            onWatchedClick = onWatchedClick,
                            onFavoriteClick = onFavoriteClick,
                            onMovieOverviewClick = {
                                overviewPending = true
                                onMovieOverviewClick()
                            },
                            onSeriesOverviewClick = {
                                overviewPending = true
                                onSeriesOverviewClick()
                            },
                            onSeriesGuideClick = {
                                guidePending = true
                                onSeriesGuideClick()
                            },
                            onMoreClick = { isOverflowPanelVisible = true },
                        ),
                        modifier = (
                            if (action == moreAction) {
                                Modifier
                                    .width(DetailsActionHeight)
                                    .focusRequester(moreActionRequester)
                            } else {
                                val width = when (action.actionType) {
                                    DetailsStageActionType.OPEN_SERIES_GUIDE -> 0.82f
                                    DetailsStageActionType.TOGGLE_WATCHED -> 1.23f
                                    DetailsStageActionType.TOGGLE_FAVORITE -> 1.16f
                                    else -> 1f
                                }
                                val button = Modifier.weight(width)
                                when {
                                    overview -> button.focusRequester(overviewRequester)
                                    type == DetailsStageActionType.OPEN_SERIES_GUIDE ->
                                        button.focusRequester(guideRequester)
                                    action.actionType == DetailsStageActionType.TOGGLE_WATCHED ->
                                        button.focusRequester(watchedActionRequester)
                                    else -> button
                                }
                            }
                            ).keepDetailsActionRowFocus().testTag(secondaryActionTag(action)),
                        enabled = action.enabled,
                        isHighlighted = action.isHighlighted,
                        actionType = action.actionType,
                        onFocusedChange = { focused ->
                            if (overview) overviewFocused = focused
                            if (type == DetailsStageActionType.OPEN_SERIES_GUIDE) {
                                guideFocused = focused
                            }
                            if (action.actionType == DetailsStageActionType.TOGGLE_WATCHED) {
                                isWatchedActionFocused = focused
                            }
                        },
                    )
                }
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            LostFilmWordmark()
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().then(
                    if (isMovie) Modifier.testTag("details-movie-stage") else Modifier,
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
            ) {
                val title = if (isMovie) {
                    listOfNotNull(stageUi.title, details.originalReleaseYear).joinToString("  ·  ")
                } else {
                    stageUi.title
                }
                DetailsTitle(title)
                if (stageUi.heroEpisodeTitle.isNotBlank()) {
                    Text(
                        text = stageUi.heroEpisodeTitle,
                        modifier = Modifier.fillMaxWidth(0.64f).loopingTitle(),
                        color = DetailsAccentGold,
                        fontSize = DetailsTypography.episodeTitle,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = DetailsTypography.episodeTitleLine,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                DetailsFacts(
                    details,
                    stageUi.heroMetaLine,
                    stageUi.primaryAction.qualityLabel.takeIf { saved != null },
                )
                DetailsDescription(
                    details?.episodeOverviewRu,
                    stageUi.seriesDescription,
                    Modifier.weight(1f, fill = false),
                )
                if (stageUi.heroStatusLine.isNotBlank()) {
                    DetailsStatus(stageUi.heroStatusLine)
                }
            }
            if (saved != null) DetailsProgress(saved)
            actions(Modifier)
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

@Composable
private fun DetailsProgress(saved: ViewingPosition) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = playbackTime(saved.position),
            color = TextPrimary,
            fontSize = DetailsTypography.chip,
            fontWeight = FontWeight.Medium,
        )
        saved.fraction?.let { fraction ->
            PositionBar(
                fraction = fraction,
                modifier = Modifier.weight(1f).testTag("details-progress"),
                color = DetailsAccentGold,
            )
            Text(
                text = playbackTime(saved.duration),
                color = DetailsTextSecondary,
                fontSize = DetailsTypography.chip,
            )
        }
    }
}

@Composable
private fun DetailsTitle(title: String) {
    Text(
        text = title,
        modifier = Modifier.fillMaxWidth(0.76f).loopingTitle(),
        color = TextPrimary,
        fontSize = DetailsTypography.title,
        lineHeight = DetailsTypography.titleLine,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        softWrap = false,
    )
}

@Composable
private fun DetailsFacts(details: ReleaseDetails?, heroMetaLine: String, quality: String?) {
    val facts = if (details?.kind == ReleaseKind.MOVIE) {
        val metadata = details.movieMetadata
        listOfNotNull(
            metadata?.genres?.joinToString(", ")?.takeIf { it.isNotBlank() },
            metadata?.durationMinutes?.let {
                stringResource(R.string.release_duration_minutes, it)
            },
            metadata?.imdbRating?.let { "IMDb $it" },
        )
    } else {
        listOfNotNull(
            heroMetaLine.takeIf { it.isNotBlank() },
            details?.releaseDateRu?.takeIf { it.isNotBlank() },
        )
    }
    val metadataItems = facts + listOfNotNull(quality?.takeIf { it.isNotBlank() })
    if (metadataItems.isEmpty()) return
    Row(
        modifier = Modifier.fillMaxWidth(0.66f).testTag("details-hero-meta").loopingTitle(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        metadataItems.forEachIndexed { index, fact ->
            if (index > 0) Text("·", color = DetailsTextSecondary)
            Text(
                text = fact,
                color = TextPrimary,
                fontSize = DetailsTypography.chip,
                lineHeight = DetailsTypography.chipLine,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun DetailsStatus(text: String) {
    val description = stringResource(R.string.details_series_status_description, text)
    Row(
        modifier = Modifier.fillMaxWidth(0.68f).testTag("details-hero-status").semantics {
            contentDescription = description
        },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = DetailsAccentGold
        Canvas(Modifier.size(20.dp)) {
            val stroke = 1.7.dp.toPx()
            drawRoundRect(
                color = tint,
                topLeft = Offset(stroke, 4.dp.toPx()),
                size = Size(size.width - 2 * stroke, size.height - 4.dp.toPx() - stroke),
                cornerRadius = CornerRadius(2.dp.toPx()),
                style = Stroke(stroke),
            )
            drawLine(
                tint,
                Offset(stroke, 8.dp.toPx()),
                Offset(size.width - stroke, 8.dp.toPx()),
                stroke,
            )
            listOf(6.dp, 14.dp).forEach { x ->
                drawLine(tint, Offset(x.toPx(), 0f), Offset(x.toPx(), 6.dp.toPx()), stroke)
            }
        }
        Text(
            text = text,
            color = TextPrimary,
            fontSize = DetailsTypography.status,
            lineHeight = DetailsTypography.statusLine,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DetailsDescription(episode: String?, series: String?, modifier: Modifier) {
    val text = episode?.takeIf { it.isNotBlank() }
        ?: series?.let { stringResource(R.string.home_about_series_prefix, it) }
        ?: return
    val description = text.replace(detailsWhitespaceRegex, " ").trim()

    Text(
        text = description,
        color = DetailsTextSecondary,
        fontSize = DetailsTypography.description,
        lineHeight = DetailsTypography.descriptionLine,
        maxLines = 4,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .fillMaxWidth(0.56f)
            .testTag("details-description"),
    )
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
