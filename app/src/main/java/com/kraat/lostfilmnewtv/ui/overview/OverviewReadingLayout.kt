package com.kraat.lostfilmnewtv.ui.overview

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.components.ShimmerSkeletonBox
import com.kraat.lostfilmnewtv.ui.components.TvRemoteInstruction
import com.kraat.lostfilmnewtv.ui.components.rememberShimmerSkeletonBrush
import com.kraat.lostfilmnewtv.ui.home.HomeBackdrop
import com.kraat.lostfilmnewtv.ui.home.LostFilmWordmark
import com.kraat.lostfilmnewtv.ui.home.loopingTitle
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentGold
import com.kraat.lostfilmnewtv.ui.theme.DetailsSurfaceSoft
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary
import kotlinx.coroutines.launch

private const val TARGET_CHUNK_LENGTH = 210
private val sentenceBoundary = Regex("""(?<=[.!?…])\s+""")

internal fun String.readingChunks(): List<String> = buildList {
    var chunk = ""
    for (sentence in trim().split(sentenceBoundary)) {
        if (chunk.isNotEmpty() && chunk.length + 1 + sentence.length > TARGET_CHUNK_LENGTH) {
            add(chunk)
            chunk = ""
        }
        chunk = if (chunk.isEmpty()) sentence else "$chunk $sentence"
    }
    if (chunk.isNotBlank()) add(chunk)
}

internal data class ReadingHeader(
    val title: String,
    val subtitle: String?,
    val artwork: String?,
    val tag: String,
    val facts: List<String>,
    val emptyMessage: String,
)

internal data class ReadingParagraph(
    val key: String,
    val title: String,
    val body: String,
    val tag: String,
)

@Composable
internal fun OverviewLoadingLayout(tag: String, showSubtitle: Boolean) {
    val brush = rememberShimmerSkeletonBrush(
        label = tag,
        baseColor = DetailsSurfaceSoft,
        baseAlpha = 0.56f,
        highlightAlpha = 0.66f,
    )
    Column(
        modifier = Modifier.fillMaxSize().padding(44.dp, 26.dp).testTag(tag),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        LostFilmWordmark()
        ShimmerSkeletonBox(brush, Modifier.fillMaxWidth(0.5f).height(40.dp))
        if (showSubtitle) ShimmerSkeletonBox(brush, Modifier.fillMaxWidth(0.3f).height(16.dp))
        for (fraction in listOf(0.42f, 0.6f, 0.58f, 0.6f, 0.38f)) {
            ShimmerSkeletonBox(brush, Modifier.fillMaxWidth(fraction).height(18.dp))
        }
    }
}

@Composable
internal fun OverviewReadingLayout(header: ReadingHeader, paragraphs: List<ReadingParagraph>) {
    HomeBackdrop(backdropPath = header.artwork, expandedMenu = true)
    val requester = remember { FocusRequester() }
    val scroll = rememberScrollState()
    val empty = paragraphs.isEmpty()
    var selected by rememberSaveable(header.tag) { mutableStateOf<String?>(null) }
    val initial = remember(header.tag, empty) {
        selected?.takeIf { id -> paragraphs.any { it.key == id } }
    }
    fun focusModifier(id: String?): Modifier {
        val modifier = if (id == initial) Modifier.focusRequester(requester) else Modifier
        return modifier.onFocusChanged { if (it.isFocused) selected = id }
    }
    LaunchedEffect(header.tag, empty) {
        withFrameNanos { }
        requester.requestFocus()
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 44.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            OverviewHeader(header, focusModifier(null))
            paragraphs.forEach { paragraph ->
                key(paragraph.key) {
                    OverviewReadingBlock(paragraph, scroll, focusModifier(paragraph.key))
                }
            }
            if (empty) {
                Text(
                    text = header.emptyMessage,
                    color = DetailsTextSecondary,
                    fontSize = 18.sp,
                    modifier = Modifier.testTag(
                        header.tag.removeSuffix("hero") + "description-empty",
                    ),
                )
            }
        }
        TvRemoteInstruction(
            stringResource(R.string.overview_scroll_hint, stringResource(R.string.action_back)),
        )
    }
}

@Composable
private fun OverviewHeader(header: ReadingHeader, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier = modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
            .focusable().testTag(header.tag),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LostFilmWordmark()
        Text(
            text = header.title,
            modifier = Modifier.padding(top = 10.dp).fillMaxWidth(0.76f).loopingTitle(),
            color = if (focused) DetailsAccentGold else TextPrimary,
            style = LocalTextStyle.current.merge(LostFilmTypography.FeatureTitle),
            maxLines = 1,
            softWrap = false,
        )
        header.subtitle?.takeIf {
            it.isNotBlank() && !it.trim().equals(header.title.trim(), ignoreCase = true)
        }?.let {
            Text(
                text = it,
                modifier = Modifier.fillMaxWidth(0.64f).loopingTitle(),
                color = DetailsTextSecondary,
                fontSize = 16.sp,
                maxLines = 1,
                softWrap = false,
            )
        }
        if (header.facts.isNotEmpty()) {
            Text(
                text = header.facts.joinToString("  ·  "),
                modifier = Modifier.fillMaxWidth(0.68f),
                color = DetailsTextSecondary,
                fontSize = 17.sp,
                lineHeight = 21.sp,
            )
        }
    }
}

@Composable
private fun OverviewReadingBlock(
    paragraph: ReadingParagraph,
    scroll: ScrollState,
    modifier: Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val gold = DetailsAccentGold
    Column(
        modifier = modifier
            .fillMaxWidth(0.64f)
            .onFocusChanged { focused = it.isFocused }
            .scrollLongParagraph(scroll)
            .focusable()
            .testTag(paragraph.tag),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (paragraph.title.isNotBlank()) {
            Text(
                paragraph.title,
                color = gold,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Text(
            text = paragraph.body,
            color = if (focused) TextPrimary else DetailsTextSecondary,
            fontSize = 20.sp,
            lineHeight = 26.sp,
            modifier = Modifier.drawBehind {
                if (focused) drawRect(gold, size = Size(4.dp.toPx(), size.height))
            }.padding(start = 16.dp),
        )
    }
}

@Composable
private fun Modifier.scrollLongParagraph(scroll: ScrollState): Modifier {
    val scope = rememberCoroutineScope()
    var layout by remember { mutableStateOf<LayoutCoordinates?>(null) }
    return onGloballyPositioned { layout = it }.onPreviewKeyEvent { event ->
        val coordinates = layout ?: return@onPreviewKeyEvent false
        if (event.type != KeyEventType.KeyDown || coordinates.size.height <= scroll.viewportSize) {
            return@onPreviewKeyEvent false
        }
        val visible = coordinates.boundsInWindow()
        val top = coordinates.positionInWindow().y
        // Оставляем часть предыдущей страницы видимой при переходе.
        val step = scroll.viewportSize * 0.75f
        val delta = when (event.key) {
            Key.DirectionDown -> (top + coordinates.size.height - visible.bottom).coerceIn(0f, step)
            Key.DirectionUp -> (top - visible.top).coerceIn(-step, 0f)
            else -> 0f
        }
        if (delta != 0f) scope.launch { scroll.animateScrollBy(delta) }
        delta != 0f
    }
}
