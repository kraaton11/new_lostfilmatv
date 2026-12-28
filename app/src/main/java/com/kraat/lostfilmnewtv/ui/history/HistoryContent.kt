package com.kraat.lostfilmnewtv.ui.history

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.WatchHistoryEntry
import com.kraat.lostfilmnewtv.data.network.PREFER_SERIES_PORTRAIT
import com.kraat.lostfilmnewtv.data.parser.seriesCoverPath
import com.kraat.lostfilmnewtv.ui.components.PosterCardSize
import com.kraat.lostfilmnewtv.ui.components.PosterImage
import com.kraat.lostfilmnewtv.ui.components.ShimmerSkeletonBox
import com.kraat.lostfilmnewtv.ui.components.rememberShimmerSkeletonBrush
import com.kraat.lostfilmnewtv.ui.components.resolveArtworkForDisplay
import com.kraat.lostfilmnewtv.ui.home.isWideBackdrop
import com.kraat.lostfilmnewtv.ui.theme.BackgroundSurface
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGold
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmFocus
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary
import kotlin.math.roundToInt

private val HistoryRowHeight = 76.dp
private val HistorySpacing = 6.dp
private val HistoryPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)

@Composable
internal fun HistoryContent(
    entries: List<WatchHistoryEntry>,
    preview: WatchHistoryEntry,
    listState: LazyListState,
    focusRequester: FocusRequester,
    filtersRequester: FocusRequester,
    onFocused: (Int) -> Unit,
    onOpen: (String) -> Unit,
) {
    HistoryColumns(
        list = { modifier ->
            LazyColumn(
                modifier = modifier,
                state = listState,
                contentPadding = HistoryPadding,
                verticalArrangement = Arrangement.spacedBy(HistorySpacing),
            ) {
                itemsIndexed(entries, key = { _, entry -> entry.seriesUrl }) { index, entry ->
                    val row = if (entry.seriesUrl == preview.seriesUrl) {
                        Modifier.focusRequester(focusRequester)
                    } else {
                        Modifier
                    }
                    HistoryRow(
                        entry = entry,
                        modifier = row.focusProperties { if (index == 0) up = filtersRequester },
                        onFocused = { onFocused(index) },
                        onClick = { onOpen(entry.seriesUrl) },
                    )
                }
            }
        },
        preview = { modifier -> HistoryPreview(preview, modifier) },
    )
}

@Composable
private fun HistoryColumns(
    list: @Composable (Modifier) -> Unit,
    preview: @Composable (Modifier) -> Unit,
) {
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        list(Modifier.weight(0.59f).fillMaxHeight())
        preview(Modifier.weight(0.41f).fillMaxHeight().padding(vertical = 4.dp))
    }
}

@Composable
private fun HistoryRow(
    entry: WatchHistoryEntry,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val primary = if (focused) LocalLostFilmColors.current.onAccent else TextPrimary
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(HistoryRowHeight)
            .onFocusChanged {
                focused = it.isFocused
                if (focused) onFocused()
            },
        shape = ButtonDefaults.shape(shape = LostFilmShapes.Small),
        colors = ButtonDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = DetailsAccentGold,
        ),
        scale = ButtonDefaults.scale(focusedScale = LostFilmFocus.ROW_SCALE),
        contentPadding = PaddingValues(start = 10.dp, end = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PosterImage(
                model = resolveArtworkForDisplay(entry.posterUrl),
                contentDescription = null,
                modifier = Modifier.size(60.dp).clip(LostFilmShapes.Small),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    entry.titleRu,
                    color = primary,
                    style = LostFilmTypography.ListTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                OriginalTitle(entry, if (focused) primary else DetailsTextSecondary)
            }
            if (entry.watchedCount == entry.totalCount) {
                Text(
                    "✓",
                    color = if (focused) primary else DetailsAccentGold,
                    style = LostFilmTypography.ListTitle,
                )
            }
            Text(
                stringResource(
                    R.string.history_watched_count,
                    entry.watchedCount,
                    entry.totalCount,
                ),
                color = primary,
                style = LostFilmTypography.OptionTitle,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun OriginalTitle(entry: WatchHistoryEntry, color: Color) {
    if (entry.titleEn.isNotBlank() && entry.titleEn != entry.titleRu) {
        Text(
            entry.titleEn,
            color = color,
            style = LostFilmTypography.ListSubtitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private const val WIDE_POSTER_RATIO = 16f / 9f

private fun Modifier.posterFrame(ratio: Float) = this
    .wrapContentSize()
    .aspectRatio(ratio)

@Composable
private fun HistoryPoster(path: String?) {
    val cover = resolveArtworkForDisplay(remember(path) { seriesCoverPath(path) })
    var wideRatio by remember(cover) { mutableStateOf<Float?>(WIDE_POSTER_RATIO) }
    val ratio = wideRatio
    val showWide = cover != null && ratio != null
    val frame = Modifier.fillMaxSize()
        .posterFrame(if (showWide) ratio else PosterCardSize.width / PosterCardSize.height)
        .testTag("history-preview-poster")
        .clip(LostFilmShapes.Medium)
        .background(BackgroundSurface)
    if (showWide) {
        AsyncImage(
            model = cover,
            contentDescription = null,
            modifier = frame,
            contentScale = ContentScale.Fit,
            onSuccess = { state ->
                val image = state.result.image
                wideRatio = if (isWideBackdrop(image.width, image.height)) {
                    image.width.toFloat() / image.height
                } else {
                    null
                }
            },
            onError = { wideRatio = null },
        )
    } else {
        val url = resolveArtworkForDisplay(path)
        val context = LocalContext.current
        val request = remember(context, url) {
            url?.let {
                ImageRequest.Builder(context)
                    .data(it)
                    .apply { extras.set(PREFER_SERIES_PORTRAIT, true) }
                    .build()
            }
        }
        PosterImage(
            model = request,
            contentDescription = null,
            modifier = frame,
            contentScale = ContentScale.Fit,
        )
    }
}

@Composable
private fun PreviewTitles(content: @Composable ColumnScope.() -> Unit) {
    // Две строки названия и оригинальное название под постером.
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(min = 88.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(HistorySpacing, Alignment.CenterVertically),
        content = content,
    )
}

@Composable
private fun HistoryPreview(entry: WatchHistoryEntry, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(HistorySpacing)) {
        Crossfade(
            targetState = entry.posterUrl,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            animationSpec = tween(180),
            label = "historyPoster",
        ) { path ->
            HistoryPoster(path)
        }
        PreviewTitles {
            Text(
                entry.titleRu,
                color = TextPrimary,
                style = LostFilmTypography.PanelTitle,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            OriginalTitle(entry, DetailsTextSecondary)
        }
        HistoryProgress(entry)
    }
}

@Composable
private fun HistoryProgress(entry: WatchHistoryEntry) {
    val progress = entry.watchedCount.toFloat() / entry.totalCount
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.history_watched_of, entry.watchedCount, entry.totalCount),
            modifier = Modifier.weight(1f),
            color = TextPrimary,
            style = LostFilmTypography.OptionTitle,
        )
        Text(
            stringResource(R.string.history_watched_percent, (progress * 100).roundToInt()),
            color = DetailsAccentGold,
            style = LostFilmTypography.ListTitle,
        )
    }
    Box(
        Modifier.fillMaxWidth().height(8.dp).progressSemantics(progress)
            .clip(LostFilmShapes.Pill).background(LocalLostFilmColors.current.panelBorder),
    ) {
        Box(
            Modifier.fillMaxHeight().fillMaxWidth(progress)
                .background(DetailsAccentGold, LostFilmShapes.Pill),
        )
    }
}

@Composable
internal fun HistoryLoadingSkeleton() {
    val brush = rememberShimmerSkeletonBrush("historyLoading")
    HistoryColumns(
        list = { modifier ->
            Column(
                modifier.padding(HistoryPadding),
                verticalArrangement = Arrangement.spacedBy(HistorySpacing),
            ) {
                repeat(5) {
                    ShimmerSkeletonBox(brush, Modifier.fillMaxWidth().height(HistoryRowHeight))
                }
            }
        },
        preview = { modifier ->
            Column(modifier, verticalArrangement = Arrangement.spacedBy(HistorySpacing)) {
                ShimmerSkeletonBox(
                    brush,
                    Modifier.weight(1f).fillMaxWidth().posterFrame(WIDE_POSTER_RATIO),
                )
                PreviewTitles {
                    ShimmerSkeletonBox(brush, Modifier.fillMaxWidth(0.8f).height(26.dp))
                    ShimmerSkeletonBox(brush, Modifier.fillMaxWidth(0.55f).height(18.dp))
                }
                ShimmerSkeletonBox(brush, Modifier.fillMaxWidth().height(48.dp))
            }
        },
    )
}
