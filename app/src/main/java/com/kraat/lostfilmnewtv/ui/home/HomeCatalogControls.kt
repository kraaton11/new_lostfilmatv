package com.kraat.lostfilmnewtv.ui.home

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.parser.extractYear
import com.kraat.lostfilmnewtv.ui.components.RemoteColorKey
import com.kraat.lostfilmnewtv.ui.components.TvColorKeyLabel
import com.kraat.lostfilmnewtv.ui.components.TvMenuTitle
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGold
import com.kraat.lostfilmnewtv.ui.theme.HomeTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.OptionSpacing
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

internal data class CatalogSortOption(
    val sort: CatalogSort,
    val key: RemoteColorKey,
    @StringRes val labelRes: Int,
)

internal val catalogSortOptions = listOf(
    CatalogSortOption(CatalogSort.Added, RemoteColorKey.Red, R.string.catalog_sort_added),
    CatalogSortOption(CatalogSort.Newest, RemoteColorKey.Green, R.string.catalog_sort_newest),
    CatalogSortOption(
        CatalogSort.Alphabetical,
        RemoteColorKey.Yellow,
        R.string.catalog_sort_alphabetical,
    ),
    CatalogSortOption(CatalogSort.Rating, RemoteColorKey.Blue, R.string.catalog_sort_rating),
)

internal val completedSeriesSortOptions = catalogSortOptions.map { option ->
    if (option.sort == CatalogSort.Alphabetical) {
        option.copy(
            sort = CatalogSort.CompletionDate,
            labelRes = R.string.catalog_sort_completion_date,
        )
    } else {
        option
    }
}

internal val SeriesStatus.labelRes: Int
    @StringRes get() = when (this) {
        SeriesStatus.All -> R.string.series_status_all
        SeriesStatus.New -> R.string.series_status_new
        SeriesStatus.Ongoing -> R.string.series_status_ongoing
        SeriesStatus.Completed -> R.string.series_status_completed
        SeriesStatus.Favorites -> R.string.series_status_favorites
    }

internal val CatalogInfoHeight = 214.dp
internal val CatalogInfoPadding = PaddingValues(start = 12.dp, top = 4.dp, end = 24.dp)
internal val CatalogInfoSpacing = 8.dp

@Composable
internal fun SeriesStatusPicker(selectedStatus: SeriesStatus, onSelected: (SeriesStatus) -> Unit) {
    val selectedRequester = remember { FocusRequester() }
    LaunchedEffect(selectedStatus) { requestFocusWhenReady(selectedRequester) }
    Box(
        modifier = Modifier.fillMaxSize().menuScrim(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(300.dp)
                .menuSurface(),
            verticalArrangement = Arrangement.spacedBy(OptionSpacing),
        ) {
            TvMenuTitle(stringResource(R.string.series_status_picker_title))
            SeriesStatus.entries.forEach { status ->
                var focused by remember { mutableStateOf(false) }
                Button(
                    onClick = { onSelected(status) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuItemBorder(focused)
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
                    Text(
                        stringResource(status.labelRes) + if (status ==
                            selectedStatus
                        ) {
                            " ✓"
                        } else {
                            ""
                        },
                    )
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
    colorFocusRequesters: Map<RemoteColorKey, FocusRequester> = emptyMap(),
    isColorFocusable: Boolean = false,
    modifier: Modifier = Modifier,
    onStatusClick: (() -> Unit)? = null,
    statusFocusRequester: FocusRequester? = null,
    isStatusFocusable: Boolean = false,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            TvColorKeyLabel(
                stringResource(option.labelRes),
                option.key,
                selected =
                option.sort == selectedSort,
                modifier = (
                    colorFocusRequesters[option.key]?.let { Modifier.focusRequester(it) }
                        ?: Modifier
                    ).testTag("home-color-key-${option.key.name.lowercase()}"),
                isFocusable = isColorFocusable,
            ) {
                onSortSelected(option.sort)
            }
        }
        if (onStatusClick != null) {
            Text(
                text = stringResource(R.string.catalog_status_shortcut),
                modifier = Modifier
                    .then(statusFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
                    .testTag("home-series-status-control")
                    .focusProperties { canFocus = isStatusFocusable }
                    .focusable()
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
    @StringRes val labelRes: Int,
)

internal val favoriteFilterOptions = listOf(
    FavoriteFilterOption(ReleaseWatchFilter.All, RemoteColorKey.Red, R.string.watch_filter_all),
    FavoriteFilterOption(
        ReleaseWatchFilter.Unwatched,
        RemoteColorKey.Green,
        R.string.watch_filter_unwatched,
    ),
    FavoriteFilterOption(
        ReleaseWatchFilter.Watched,
        RemoteColorKey.Yellow,
        R.string.watch_filter_watched,
    ),
)

@Composable
internal fun ReleaseWatchFilterLegend(
    selectedFilter: ReleaseWatchFilter,
    options: List<FavoriteFilterOption>,
    onFilterSelected: (ReleaseWatchFilter) -> Unit,
    colorFocusRequesters: Map<RemoteColorKey, FocusRequester> = emptyMap(),
    isColorFocusable: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            TvColorKeyLabel(
                stringResource(option.labelRes),
                option.key,
                selected =
                option.filter == selectedFilter,
                fillSelection = LocalLostFilmColors.current.isAmoled,
                modifier = (
                    colorFocusRequesters[option.key]?.let { Modifier.focusRequester(it) }
                        ?: Modifier
                    ).testTag("home-color-key-${option.key.name.lowercase()}"),
                isFocusable = isColorFocusable,
            ) {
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
        metadata?.durationMinutes?.let { stringResource(R.string.release_duration_minutes, it) },
        (series?.imdbRating ?: metadata?.imdbRating)?.let { "IMDb $it" },
    ).joinToString("  ·  ")
    val year = if (isSeries) series?.premiereDateRu?.extractYear() else preview.movieYear
    val title = listOfNotNull(item?.titleRu, (year ?: item?.originalReleaseYear)?.toString())
        .joinToString("  ·  ")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(CatalogInfoHeight)
            .testTag(if (isSeries) "home-series-info" else "home-movie-info")
            .padding(CatalogInfoPadding),
        verticalArrangement = Arrangement.spacedBy(CatalogInfoSpacing),
    ) {
        key(item?.detailsUrl) {
            Text(
                text = title,
                modifier = Modifier.fillMaxWidth(0.64f).loopingTitle(),
                color = TextPrimary,
                fontSize = 27.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
            )
        }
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
                modifier = Modifier.fillMaxWidth(0.54f),
            )
        }
        val status = item?.availabilityLabel?.takeIf { it.isNotBlank() } ?: series?.statusRu
        status?.takeIf { it.isNotBlank() }?.let { HeroMetaPill(it, highlighted = true) }
    }
}
