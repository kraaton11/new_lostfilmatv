package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.playback.ViewingList
import com.kraat.lostfilmnewtv.playback.ViewingPosition
import com.kraat.lostfilmnewtv.ui.components.RemoteColorKey
import com.kraat.lostfilmnewtv.ui.components.TvColorKeyLabel
import com.kraat.lostfilmnewtv.ui.theme.HomePanelSurfaceStrong
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

internal const val HOME_RAIL_CONTINUE = "continue"

internal fun continueWatchingData(entries: List<ViewingPosition>): HomeModeData {
    val items = entries.mapIndexed { index, entry ->
        ReleaseSummary(
            id = entry.key,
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
        contentState = if (items.isEmpty()) {
            HomeModeContentState.Empty
        } else {
            HomeModeContentState.Content(
                items,
            )
        },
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

enum class ContinueFilter(internal val key: RemoteColorKey, val label: Int) {
    All(RemoteColorKey.Red, R.string.watch_filter_all),
    Series(RemoteColorKey.Green, R.string.home_mode_series),
    Movies(RemoteColorKey.Yellow, R.string.home_movies),
}

internal fun ViewingList.visibleEntries(filter: ContinueFilter, allEpisodes: Boolean) =
    when (filter) {
        ContinueFilter.All -> if (allEpisodes) entries else latest
        ContinueFilter.Series -> (if (allEpisodes) entries else latest).filter { it.series }
        ContinueFilter.Movies -> latest.filterNot { it.series }
    }

private data class ContinueOption(
    val key: RemoteColorKey,
    val label: Int,
    val selected: Boolean,
    val enabled: Boolean,
)

private fun continueOptions(filter: ContinueFilter, allEpisodes: Boolean) =
    RemoteColorKey.entries.map { key ->
        val option = ContinueFilter.entries.firstOrNull { it.key == key }
        ContinueOption(
            key = key,
            label =
            option?.label ?: if (allEpisodes) R.string.resume_all_episodes else R.string.resume_one,
            selected = option == filter,
            enabled = key != RemoteColorKey.Blue || filter != ContinueFilter.Movies,
        )
    }

@Composable
internal fun ContinueControls(
    filter: ContinueFilter,
    allEpisodes: Boolean,
    requesters: Map<RemoteColorKey, FocusRequester>,
    onFocus: (Boolean) -> Unit,
    onSelect: (RemoteColorKey) -> Unit,
) {
    Row(
        modifier = Modifier.onFocusChanged { onFocus(it.hasFocus) }.focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        continueOptions(filter, allEpisodes).forEach { option ->
            val key = option.key
            TvColorKeyLabel(
                label = stringResource(option.label),
                key = key,
                selected = option.selected,
                modifier = Modifier.alpha(
                    if (option.enabled) 1f else 0.45f,
                ).focusRequester(requesters.getValue(key))
                    .testTag("home-color-key-${key.name.lowercase()}"),
                enabled = option.enabled,
                isFocusable = option.enabled,
                underlineSelection = true,
            ) { onSelect(key) }
        }
    }
}
