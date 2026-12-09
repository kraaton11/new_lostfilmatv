package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.parser.extractYear
import com.kraat.lostfilmnewtv.ui.components.RemoteColorKey
import com.kraat.lostfilmnewtv.ui.components.TvColorKeyLabel
import com.kraat.lostfilmnewtv.ui.components.tvPanelSurface
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGold
import com.kraat.lostfilmnewtv.ui.theme.HomeTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

internal val catalogSortOptions = listOf(
    CatalogSortOption(CatalogSort.Added, RemoteColorKey.Red, "По добавлению"),
    CatalogSortOption(CatalogSort.Newest, RemoteColorKey.Green, "По новизне"),
    CatalogSortOption(CatalogSort.Alphabetical, RemoteColorKey.Yellow, "По алфавиту"),
    CatalogSortOption(CatalogSort.Rating, RemoteColorKey.Blue, "По рейтингу"),
)

internal val completedSeriesSortOptions = catalogSortOptions.map { option ->
    if (option.sort == CatalogSort.Alphabetical) {
        option.copy(sort = CatalogSort.CompletionDate, label = "По дате завершения")
    } else {
        option
    }
}

internal val SeriesStatus.label: String
    get() = when (this) {
        SeriesStatus.All -> "Все"
        SeriesStatus.New -> "Новые"
        SeriesStatus.Ongoing -> "Снимающиеся"
        SeriesStatus.Completed -> "Завершённые"
        SeriesStatus.Favorites -> "Избранные"
    }

@Composable
internal fun SeriesStatusPicker(selectedStatus: SeriesStatus, onSelected: (SeriesStatus) -> Unit) {
    val selectedRequester = remember { FocusRequester() }
    LaunchedEffect(selectedStatus) { requestFocusWhenReady(selectedRequester) }
    Box(
        modifier = Modifier.fillMaxSize().background(
            LocalLostFilmColors.current.scrim.copy(alpha = 0.7f),
        ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(300.dp)
                .tvPanelSurface(gradient = true)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                "Статус сериала",
                color = TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
            SeriesStatus.entries.forEach { status ->
                var focused by remember { mutableStateOf(false) }
                Button(
                    onClick = { onSelected(status) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            2.dp,
                            if (focused) TextPrimary else Color.Transparent,
                            LostFilmShapes.ExtraLarge,
                        )
                        .onFocusChanged { focused = it.isFocused }
                        .then(
                            if (status ==
                                selectedStatus
                            ) {
                                Modifier.focusRequester(selectedRequester)
                            } else {
                                Modifier
                            },
                        )
                        .focusProperties {
                            left = FocusRequester.Cancel
                            right = FocusRequester.Cancel
                            if (status == SeriesStatus.All) up = FocusRequester.Cancel
                            if (status == SeriesStatus.entries.last()) down = FocusRequester.Cancel
                        },
                ) {
                    Text(if (status == selectedStatus) "${status.label} ✓" else status.label)
                }
            }
        }
    }
}

@Composable
internal fun CatalogSortLegend(
    options: List<CatalogSortOption>,
    selectedSort: CatalogSort,
    onSortSelected: (CatalogSort) -> Unit,
    modifier: Modifier = Modifier,
    onStatusClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            TvColorKeyLabel(option.label, option.key, selected = option.sort == selectedSort) {
                onSortSelected(option.sort)
            }
        }
        if (onStatusClick != null) {
            Text(
                text = "CH± / Page± · Статус",
                modifier = Modifier
                    .focusProperties { canFocus = false }
                    .clickable(onClick = onStatusClick)
                    .padding(horizontal = 7.dp, vertical = 4.dp),
                color = TextPrimary,
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
    }
}

internal data class FavoriteFilterOption(
    val filter: ReleaseWatchFilter,
    val key: RemoteColorKey,
    val label: String,
)

internal val favoriteFilterOptions = listOf(
    FavoriteFilterOption(ReleaseWatchFilter.All, RemoteColorKey.Red, "Все"),
    FavoriteFilterOption(ReleaseWatchFilter.Unwatched, RemoteColorKey.Green, "Непросмотренные"),
    FavoriteFilterOption(ReleaseWatchFilter.Watched, RemoteColorKey.Yellow, "Просмотренные"),
)

internal val newReleaseFilterOptions = favoriteFilterOptions +
    FavoriteFilterOption(ReleaseWatchFilter.Favorites, RemoteColorKey.Blue, "Избранное")

@Composable
internal fun ReleaseWatchFilterLegend(
    selectedFilter: ReleaseWatchFilter,
    options: List<FavoriteFilterOption>,
    onFilterSelected: (ReleaseWatchFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            TvColorKeyLabel(option.label, option.key, selected = option.filter == selectedFilter) {
                onFilterSelected(option.filter)
            }
        }
    }
}

@Composable
internal fun CatalogInfoPanel(
    item: ReleaseSummary?,
    preview: HomeReleasePreview,
    isSeries: Boolean,
) {
    val series = preview.seriesOverview.takeIf { isSeries }
    val metadata = preview.movieMetadata.takeUnless { isSeries }
    val facts = listOfNotNull(
        series?.genresRu?.takeIf { it.isNotBlank() }
            ?: metadata?.genres?.joinToString(", ")?.takeIf { it.isNotBlank() },
        metadata?.durationMinutes?.let { "$it мин" },
        (series?.imdbRating ?: metadata?.imdbRating)?.let { "IMDb $it" },
    ).joinToString("  ·  ")
    val year = if (isSeries) series?.premiereDateRu?.extractYear() else preview.movieYear
    val title = listOfNotNull(item?.titleRu, (year ?: item?.originalReleaseYear)?.toString())
        .joinToString("  ·  ")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(214.dp)
            .testTag(if (isSeries) "home-series-info" else "home-movie-info")
            .padding(start = 12.dp, top = 4.dp, end = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            color = TextPrimary,
            fontSize = 27.sp,
            lineHeight = 30.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (facts.isNotEmpty()) {
            Text(
                text = facts,
                color = HomeAccentGold,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        preview.description?.takeIf { it.isNotBlank() }?.let { description ->
            Text(
                text = description,
                color = HomeTextSecondary,
                fontSize = 16.sp,
                lineHeight = 21.sp,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(680.dp),
            )
        }
        val status = item?.availabilityLabel?.takeIf { it.isNotBlank() } ?: series?.statusRu
        status?.takeIf { it.isNotBlank() }?.let { HeroMetaPill(it, highlighted = true) }
    }
}
