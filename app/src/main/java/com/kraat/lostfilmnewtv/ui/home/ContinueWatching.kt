package com.kraat.lostfilmnewtv.ui.home

import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.playback.ViewingPosition

internal const val HOME_RAIL_CONTINUE = "continue"

internal fun continueWatchingData(entries: List<ViewingPosition>): HomeModeData {
    val items = entries.mapIndexed { index, entry ->
        ReleaseSummary(
            id = entry.group,
            kind = if (entry.series) ReleaseKind.SERIES else ReleaseKind.MOVIE,
            titleRu = entry.title,
            episodeTitleRu = entry.episodeTitle,
            seasonNumber = entry.season,
            episodeNumber = entry.episode,
            releaseDateRu = "",
            posterUrl = entry.poster,
            detailsUrl = entry.detailsUrl,
            pageNumber = 1,
            positionInPage = index,
            fetchedAt = 0,
        )
    }
    return HomeModeData(
        items = items,
        contentState = HomeModeContentState.Content(items),
        hasNextPage = false,
    )
}
