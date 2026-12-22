package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.playback.ViewingPosition
import com.kraat.lostfilmnewtv.ui.theme.HomePanelSurfaceStrong
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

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

@Composable
internal fun RemovalNotice(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.resume_removed),
        color = TextPrimary,
        fontSize = 14.sp,
        modifier = modifier.padding(bottom = 6.dp)
            .background(HomePanelSurfaceStrong, LostFilmShapes.Medium)
            .padding(horizontal = 16.dp, vertical = 6.dp),
    )
}
