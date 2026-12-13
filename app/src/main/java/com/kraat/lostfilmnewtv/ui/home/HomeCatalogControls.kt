package com.kraat.lostfilmnewtv.ui.home

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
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
import com.kraat.lostfilmnewtv.ui.components.tvPanelSurface
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGold
import com.kraat.lostfilmnewtv.ui.theme.HomeTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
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
                stringResource(R.string.series_status_picker_title),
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

@Suppress("LongParameterList")
@Composable
internal fun CatalogSortLegend(
    options: List<CatalogSortOption>,
    selectedSort: CatalogSort,
    onSortSelected: (CatalogSort) -> Unit,
    modifier: Modifier = Modifier,
    onStatusClick: (() -> Unit)? = null,
    entryFocusRequester: FocusRequester? = null,
) {
    val optionRequesters = remember(options) { options.map { FocusRequester() } }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, option ->
            val isSelected = option.sort == selectedSort
            TvColorKeyLabel(
                label = stringResource(option.labelRes),
                key = option.key,
                selected = isSelected,
                onClick = { onSortSelected(option.sort) },
                isFocusable = true,
                modifier = Modifier.focusRequester(
                    if (isSelected && entryFocusRequester != null) {
                        entryFocusRequester
                    } else {
                        optionRequesters[index]
                    },
                ),
            )
        }
        if (onStatusClick != null) {
            Text(
                text = stringResource(R.string.catalog_status_shortcut),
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

@Composable
internal fun FavoritesViewSwitch(onClick: () -> Unit, modifier: Modifier = Modifier) {
    var isFocused by remember { mutableStateOf(false) }
    Text(
        text = stringResource(R.string.home_favorites_view_shortcut),
        modifier = modifier
            .onFocusChanged { isFocused = it.isFocused }
            .onPreviewKeyEvent { event ->
                val isActivationKey = event.key == Key.DirectionCenter ||
                    event.key == Key.Enter ||
                    event.key == Key.NumPadEnter
                if (!isActivationKey) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyUp) onClick()
                true
            }
            .focusable()
            .clickable(onClick = onClick)
            .border(
                2.dp,
                if (isFocused) HomeAccentGold else Color.Transparent,
                LostFilmShapes.Small,
            )
            .padding(horizontal = 7.dp, vertical = 4.dp),
        color = if (isFocused) TextPrimary else HomeTextSecondary,
        fontSize = 12.sp,
        maxLines = 1,
    )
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

internal val newReleaseFilterOptions = favoriteFilterOptions +
    FavoriteFilterOption(
        ReleaseWatchFilter.Favorites,
        RemoteColorKey.Blue,
        R.string.watch_filter_favorites,
    )

@Composable
internal fun ReleaseWatchFilterLegend(
    selectedFilter: ReleaseWatchFilter,
    options: List<FavoriteFilterOption>,
    onFilterSelected: (ReleaseWatchFilter) -> Unit,
    modifier: Modifier = Modifier,
    entryFocusRequester: FocusRequester? = null,
) {
    val optionRequesters = remember(options) { options.map { FocusRequester() } }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, option ->
            val isSelected = option.filter == selectedFilter
            TvColorKeyLabel(
                label = stringResource(option.labelRes),
                key = option.key,
                selected = isSelected,
                onClick = { onFilterSelected(option.filter) },
                isFocusable = true,
                modifier = Modifier.focusRequester(
                    if (isSelected && entryFocusRequester != null) {
                        entryFocusRequester
                    } else {
                        optionRequesters[index]
                    },
                ),
            )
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
