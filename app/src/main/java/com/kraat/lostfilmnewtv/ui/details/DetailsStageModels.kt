package com.kraat.lostfilmnewtv.ui.details

import androidx.compose.runtime.Composable
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind

private val stageWhitespaceRegex = Regex("""\s+""")
private val stageNextEpisodeRegex =
    Regex("""\s*\.?\s*Следующая серия:\s*(.*)$""", RegexOption.IGNORE_CASE)

/** Текст для UI-сцены деталей: ресурс или динамическое значение. */
sealed interface DetailsUiText {
    data class Res(@androidx.annotation.StringRes val id: Int) : DetailsUiText
    data class Literal(val value: String) : DetailsUiText
}

@Composable
fun DetailsUiText.resolve(): String = when (this) {
    is DetailsUiText.Res -> androidx.compose.ui.res.stringResource(id)
    is DetailsUiText.Literal -> value
}

data class DetailsStageUiModel(
    val activeRowId: String?,
    val title: String,
    val heroEpisodeTitle: String,
    val heroMetaLine: String,
    val heroStatusLine: String,
    val primaryAction: DetailsStageActionUiModel,
    val secondaryActions: List<DetailsStageActionUiModel>,
    val overflowActions: List<DetailsStageActionUiModel> = emptyList(),
    val playbackStatus: String? = null,
    /** Версия запроса фокуса на watched-кнопку (рост — вернуть фокус из плеера сюда). */
    val watchedFocusRequestVersion: Int = 0,
)

data class DetailsStageActionUiModel(
    val actionId: String,
    val rowId: String?,
    val label: DetailsUiText,
    val subtitle: DetailsUiText,
    val qualityLabel: String? = null,
    val actionType: DetailsStageActionType,
    val enabled: Boolean = true,
    val isHighlighted: Boolean = false,
)

fun buildDetailsStageUi(
    state: DetailsUiState,
    isAuthenticated: Boolean,
    availableTorrentRowsCount: Int,
    playbackRow: DetailsTorrentRowUiModel?,
    activeTorrServeRowId: String?,
    isTorrServeBusy: Boolean,
    torrServeMessageText: String? = null,
    torrentRows: List<DetailsTorrentRowUiModel> = emptyList(),
    seasonWord: String = "сезон",
    episodeWord: String = "серия",
    nextEpisodeLabel: (String) -> String = { "Следующая серия $it" },
    nextEpisodeLowercaseLabel: (String) -> String = { "следующая серия $it" },
): DetailsStageUiModel {
    val details = state.details
    val isBusy = isTorrServeBusy && activeTorrServeRowId == playbackRow?.rowId
    val primaryAction = when {
        !isAuthenticated -> DetailsStageActionUiModel(
            actionId = "auth-primary",
            rowId = null,
            label = DetailsUiText.Res(R.string.details_sign_in_to_lostfilm),
            subtitle = DetailsUiText.Literal(""),
            qualityLabel = null,
            actionType = DetailsStageActionType.OPEN_AUTH,
            enabled = true,
        )
        playbackRow != null -> playbackRow.toPrimaryAction(
            isBusy = isBusy,
            isAuthenticated = isAuthenticated,
        )
        else -> DetailsStageActionUiModel(
            actionId = "empty-primary",
            rowId = null,
            label = DetailsUiText.Res(R.string.details_action_watch),
            subtitle = DetailsUiText.Res(R.string.details_action_unavailable),
            qualityLabel = null,
            actionType = DetailsStageActionType.NONE,
            enabled = false,
        )
    }
    val heroMetaLine =
        buildHeroMetaLine(details = details, seasonWord = seasonWord, episodeWord = episodeWord)
    val heroStatusLine = buildHeroStatusLine(
        details = details,
        nextEpisodeLabel = nextEpisodeLabel,
        nextEpisodeLowercaseLabel = nextEpisodeLowercaseLabel,
    )
    val showAccountActions = isAuthenticated && details?.kind == ReleaseKind.SERIES
    val favoriteAction = details
        ?.takeIf {
            showAccountActions &&
                (it.favoriteTargetId != null || state.favoriteActionLabelRes != 0)
        }
        ?.let {
            DetailsStageActionUiModel(
                actionId = "favorite",
                rowId = null,
                label = favoriteActionLabel(state.favoriteActionLabelRes, it.isFavorite),
                subtitle = DetailsUiText.Literal(""),
                actionType = DetailsStageActionType.TOGGLE_FAVORITE,
                enabled = state.isFavoriteActionEnabled,
            )
        }
    val watchedAction = details
        ?.takeIf {
            showAccountActions &&
                (it.playEpisodeId != null || state.watchedActionLabelRes != 0)
        }
        ?.let {
            DetailsStageActionUiModel(
                actionId = "watched",
                rowId = null,
                label = when (state.isWatched) {
                    true -> DetailsUiText.Res(R.string.details_watched_done)
                    false -> DetailsUiText.Res(R.string.details_mark_watched)
                    null -> if (state.watchedActionLabelRes !=
                        0
                    ) {
                        DetailsUiText.Res(state.watchedActionLabelRes)
                    } else {
                        DetailsUiText.Literal("")
                    }
                },
                subtitle = DetailsUiText.Literal(""),
                qualityLabel = null,
                actionType = DetailsStageActionType.TOGGLE_WATCHED,
                enabled = state.isWatchedActionEnabled,
                isHighlighted = state.isWatched == true,
            )
        }
    val overviewAction = details
        ?.takeIf { it.kind == ReleaseKind.SERIES }
        ?.let {
            DetailsStageActionUiModel(
                actionId = "series-overview",
                rowId = null,
                label = DetailsUiText.Res(R.string.details_description_label),
                subtitle = DetailsUiText.Res(R.string.details_description_series_subtitle),
                qualityLabel = null,
                actionType = DetailsStageActionType.OPEN_SERIES_OVERVIEW,
                enabled = true,
            )
        }
    val movieDescriptionAction = details
        ?.takeIf { it.kind == ReleaseKind.MOVIE }
        ?.let {
            DetailsStageActionUiModel(
                actionId = "movie-description",
                rowId = null,
                label = DetailsUiText.Res(R.string.details_description_label),
                subtitle = DetailsUiText.Res(R.string.details_description_movie_subtitle),
                qualityLabel = null,
                actionType = DetailsStageActionType.OPEN_MOVIE_OVERVIEW,
                enabled = true,
            )
        }
    val guideAction = details
        ?.takeIf { it.kind == ReleaseKind.SERIES }
        ?.let {
            DetailsStageActionUiModel(
                actionId = "series-guide",
                rowId = null,
                label = DetailsUiText.Res(R.string.details_episodes_label),
                subtitle = DetailsUiText.Res(R.string.details_episodes_subtitle),
                qualityLabel = null,
                actionType = DetailsStageActionType.OPEN_SERIES_GUIDE,
                enabled = true,
            )
        }

    return DetailsStageUiModel(
        activeRowId = playbackRow?.rowId,
        title = details?.titleRu ?: "",
        heroEpisodeTitle = buildHeroEpisodeTitle(details = details),
        heroMetaLine = heroMetaLine,
        heroStatusLine = heroStatusLine,
        primaryAction = primaryAction,
        secondaryActions = listOfNotNull(
            movieDescriptionAction,
            overviewAction,
            guideAction,
            favoriteAction,
            watchedAction,
        ),
        overflowActions = if (isAuthenticated &&
            availableTorrentRowsCount > 1 &&
            torrentRows.size > 1
        ) {
            torrentRows.map { row ->
                row.toPrimaryAction(isBusy = isTorrServeBusy, isAuthenticated = true).copy(
                    label = DetailsUiText.Literal(row.label),
                    subtitle = DetailsUiText.Literal(""),
                )
            }
        } else {
            emptyList()
        },
        playbackStatus = torrServeMessageText?.takeIf { it.isNotBlank() },
        watchedFocusRequestVersion = state.watchedFocusRequestVersion,
    )
}

private fun favoriteActionLabel(
    @androidx.annotation.StringRes labelRes: Int,
    isFavorite: Boolean?,
): DetailsUiText = if (labelRes != 0) {
    DetailsUiText.Res(labelRes)
} else if (isFavorite == true) {
    DetailsUiText.Res(R.string.details_remove_from_favorites)
} else {
    DetailsUiText.Res(R.string.details_add_to_favorites)
}

private fun buildHeroEpisodeTitle(details: ReleaseDetails?): String {
    if (details?.kind != ReleaseKind.SERIES) return ""
    return details.episodeTitleRu?.trim().orEmpty()
}

private fun buildHeroMetaLine(
    details: ReleaseDetails?,
    seasonWord: String,
    episodeWord: String,
): String {
    if (details?.kind != ReleaseKind.SERIES) return ""
    return listOfNotNull(
        details.seasonNumber?.let { "$it $seasonWord" },
        details.episodeNumber?.let { "$it $episodeWord" },
    ).joinToString(" · ")
}

private fun buildHeroStatusLine(
    details: ReleaseDetails?,
    nextEpisodeLabel: (String) -> String,
    nextEpisodeLowercaseLabel: (String) -> String,
): String {
    if (details?.kind != ReleaseKind.SERIES) return ""

    val rawStatus = details.seriesStatusRu?.replace(stageWhitespaceRegex, " ")?.trim().orEmpty()
    val nextEpisode = stageNextEpisodeRegex.find(rawStatus)
    val status = rawStatus.substring(0, nextEpisode?.range?.first ?: rawStatus.length)
        .replaceFirst(Regex("""^Статус:\s*""", RegexOption.IGNORE_CASE), "")
        .trim()
    val nextDate = nextEpisode?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
    return listOfNotNull(
        status.takeIf { it.isNotBlank() },
        nextDate?.let {
            if (status.isBlank()) nextEpisodeLabel(it) else nextEpisodeLowercaseLabel(it)
        },
    ).joinToString(" · ")
}

private fun DetailsTorrentRowUiModel.toPrimaryAction(
    isBusy: Boolean,
    isAuthenticated: Boolean,
): DetailsStageActionUiModel = DetailsStageActionUiModel(
    actionId = "playback-$rowId",
    rowId = rowId,
    label = DetailsUiText.Res(R.string.details_action_watch),
    subtitle = if (isAuthenticated) {
        DetailsUiText.Literal(
            label,
        )
    } else {
        DetailsUiText.Res(R.string.details_sign_in_required)
    },
    qualityLabel = label,
    actionType = if (isAuthenticated) {
        DetailsStageActionType.OPEN_TORRSERVE
    } else {
        DetailsStageActionType.OPEN_AUTH
    },
    enabled = !isBusy,
)

enum class DetailsStageActionType {
    OPEN_TORRSERVE,
    OPEN_AUTH,
    TOGGLE_WATCHED,
    TOGGLE_FAVORITE,
    OPEN_MOVIE_OVERVIEW,
    OPEN_SERIES_OVERVIEW,
    OPEN_SERIES_GUIDE,
    OPEN_MORE_ACTIONS,
    NONE,
}
