package com.kraat.lostfilmnewtv.ui.search

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.request.ImageRequest
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.LostFilmSearchItem
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.ui.components.PosterImage
import com.kraat.lostfilmnewtv.ui.components.TvStatePanel
import com.kraat.lostfilmnewtv.ui.components.resolveArtworkForDisplay
import com.kraat.lostfilmnewtv.ui.components.tvTextFieldColors
import com.kraat.lostfilmnewtv.ui.theme.BackgroundPrimary
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGold
import com.kraat.lostfilmnewtv.ui.theme.DetailsBackgroundMid
import com.kraat.lostfilmnewtv.ui.theme.DetailsBackgroundTop
import com.kraat.lostfilmnewtv.ui.theme.DetailsBorderDefault
import com.kraat.lostfilmnewtv.ui.theme.DetailsSurfaceFocused
import com.kraat.lostfilmnewtv.ui.theme.DetailsSurfaceReadable
import com.kraat.lostfilmnewtv.ui.theme.DetailsSurfaceSoft
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.FocusBorder
import com.kraat.lostfilmnewtv.ui.theme.HomePanelBorder
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.ScreenPadding
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary
import kotlin.math.roundToInt

@Composable
fun SearchScreen(
    state: SearchUiState,
    onQueryChanged: (String) -> Unit,
    onSearchTriggered: () -> Unit,
    onRetry: () -> Unit,
    onOpenItem: (LostFilmSearchItem) -> Unit,
) {
    val queryRequester = remember { FocusRequester() }
    val searchButtonRequester = remember { FocusRequester() }
    val firstResultRequester = remember { FocusRequester() }
    val retryRequester = remember { FocusRequester() }
    val downTarget = when {
        state.items.isNotEmpty() -> firstResultRequester
        state.errorMessage != null -> retryRequester
        else -> null
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        queryRequester.requestFocus()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(searchBackgroundBrush()),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.search_title),
                    color = TextPrimary,
                    style = LostFilmTypography.ScreenTitle,
                )
                Text(
                    text = stringResource(R.string.search_subtitle),
                    color = DetailsTextSecondary,
                    fontSize = 14.sp,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    colors = tvTextFieldColors(),
                    value = state.query,
                    onValueChange = onQueryChanged,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(queryRequester)
                        .focusProperties {
                            right = searchButtonRequester
                            if (downTarget != null) {
                                down = downTarget
                            }
                        }
                        .onPreviewKeyEvent { event ->
                            event.type == KeyEventType.KeyDown &&
                                event.key == Key.DirectionDown &&
                                downTarget?.requestFocus(FocusDirection.Enter) == true
                        }
                        .testTag("search-query-input"),
                    singleLine = true,
                    label = { Text(stringResource(R.string.search_query_label)) },
                    placeholder = { Text(stringResource(R.string.search_query_hint)) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Search,
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                        onSearch = { onSearchTriggered() },
                    ),
                )
                Button(
                    onClick = onSearchTriggered,
                    modifier = Modifier
                        .height(56.dp)
                        .focusRequester(searchButtonRequester)
                        .focusProperties {
                            left = queryRequester
                            if (downTarget != null) {
                                down = downTarget
                            }
                        }
                        .testTag("search-submit"),
                    colors = ButtonDefaults.buttonColors(containerColor = DetailsAccentGold),
                ) {
                    Text(
                        text = stringResource(R.string.search_action_find),
                        color = LocalLostFilmColors.current.onAccent,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            when {
                state.isLoading && state.items.isEmpty() -> {
                    SearchCenteredStatePanel {
                        CircularProgressIndicator(
                            modifier = Modifier.testTag("search-loading"),
                            color = DetailsAccentGold,
                        )
                    }
                }

                state.errorMessage != null -> {
                    SearchCenteredStatePanel {
                        Text(
                            text = state.errorMessage,
                            color = DetailsTextSecondary,
                            style = LostFilmTypography.StateMessage,
                        )
                        Button(
                            onClick = onRetry,
                            modifier = Modifier
                                .focusRequester(retryRequester)
                                .testTag("search-retry"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DetailsAccentGold,
                            ),
                        ) {
                            Text(
                                stringResource(R.string.action_retry),
                                color = LocalLostFilmColors.current.onAccent,
                            )
                        }
                    }
                }

                state.items.isEmpty() -> {
                    val emptyMessage = when {
                        state.query.isBlank() -> stringResource(R.string.search_hint_enter_name)
                        state.query.trim().length < 2 -> stringResource(
                            R.string.search_hint_min_chars,
                        )
                        state.submittedQuery != null -> stringResource(
                            R.string.search_hint_nothing_found,
                        )
                        else -> stringResource(R.string.search_hint_start)
                    }
                    SearchCenteredStatePanel {
                        Text(
                            text = emptyMessage,
                            color = TextPrimary,
                            style = LostFilmTypography.StateMessage,
                        )
                    }
                }

                else -> {
                    if (state.isLoading) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = DetailsAccentGold,
                                strokeWidth = 2.dp,
                            )
                            Text(
                                text = stringResource(R.string.search_updating),
                                color = DetailsTextSecondary,
                                fontSize = 14.sp,
                            )
                        }
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(
                            items = state.items,
                            key = { _, item -> item.targetUrl },
                        ) { index, item ->
                            SearchResultCard(
                                item = item,
                                onClick = { onOpenItem(item) },
                                modifier = Modifier
                                    .then(
                                        if (index == 0) {
                                            Modifier.focusRequester(firstResultRequester)
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .testTag("search-result-$index"),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultCard(
    item: LostFilmSearchItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val posterWidthPx = with(density) { 86.dp.toPx().roundToInt().coerceAtLeast(1) }
    val posterHeightPx = with(density) { 124.dp.toPx().roundToInt().coerceAtLeast(1) }
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.02f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "buttonScale",
    )
    val background = if (isFocused) DetailsSurfaceFocused else DetailsSurfaceReadable
    val border = if (isFocused) FocusBorder else HomePanelBorder
    val kindLabel = when (item.kind) {
        ReleaseKind.SERIES -> stringResource(R.string.schedule_kind_series)
        ReleaseKind.MOVIE -> stringResource(R.string.schedule_kind_movie)
    }

    Button(
        onClick = onClick,
        shape = LostFilmShapes.ExtraLarge,
        colors = ButtonDefaults.buttonColors(containerColor = background),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .border(if (isFocused) 2.dp else 1.dp, border, LostFilmShapes.ExtraLarge)
            .onFocusChanged { isFocused = it.isFocused },
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 86.dp, height = 124.dp)
                    .background(DetailsSurfaceSoft, LostFilmShapes.Large)
                    .border(1.dp, DetailsBorderDefault, LostFilmShapes.Large),
            ) {
                val posterUrl = resolveArtworkForDisplay(item.posterUrl)
                if (posterUrl != null) {
                    val request = remember(context, posterUrl, posterWidthPx, posterHeightPx) {
                        ImageRequest.Builder(context)
                            .data(posterUrl)
                            .size(posterWidthPx, posterHeightPx)
                            .build()
                    }
                    PosterImage(
                        model = request,
                        contentDescription = item.titleRu,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    PosterImage(
                        model = null,
                        contentDescription = item.titleRu,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = item.titleRu,
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                item.titleEn?.let { titleEn ->
                    Text(
                        text = titleEn,
                        color = DetailsTextSecondary,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = kindLabel,
                    color = DetailsAccentGold,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                item.subtitle?.let { subtitle ->
                    Text(
                        text = subtitle,
                        color = DetailsTextSecondary,
                        fontSize = 14.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.SearchCenteredStatePanel(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TvStatePanel(horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

@Composable
private fun searchBackgroundBrush(): Brush = Brush.verticalGradient(
    0f to DetailsBackgroundTop,
    0.32f to DetailsBackgroundMid,
    1f to BackgroundPrimary,
)
