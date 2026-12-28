package com.kraat.lostfilmnewtv.ui.home

import android.graphics.Canvas
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import coil3.ColorImage
import coil3.Image
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import coil3.size.Size
import com.kraat.lostfilmnewtv.ui.components.CardFrame
import com.kraat.lostfilmnewtv.ui.components.PosterCard
import com.kraat.lostfilmnewtv.ui.components.rememberCardFrame
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp")
class HomePagingArtworkTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun pagingPlaceholdersCannotTakeFocusAndLeaveWithPaging() {
        val paging = mutableStateOf(true)
        val requester = FocusRequester()
        val selected = mutableStateOf<String?>("a")
        val items = listOf(homeSummary("a").copy(posterUrl = ""))
        rule.setContent {
            LostFilmTheme {
                HomeRail(
                    railId = HOME_RAIL_ALL_NEW,
                    items = items,
                    focusedItemKey = selected,
                    entryFocusRequester = requester,
                    cardFocusRequesters = mapOf("a" to requester),
                    listState = rememberLazyListState(),
                    leftTargetRequester = null,
                    isPaging = paging.value,
                    onItemFocused = { _, _ -> },
                    onRailFocusChanged = {},
                    onOpenDetails = {},
                    onEndReached = {},
                    hasNextPage = false,
                    pagingFailed = false,
                )
            }
        }
        val card = rule.onNodeWithTag(posterTag("a"))
        val size = card.fetchSemanticsNode().size
        rule.runOnIdle { requester.requestFocus() }
        card.assertIsFocused()
        assertEquals(size, card.fetchSemanticsNode().size)
        repeat(4) {
            rule.onNodeWithTag("home-paging-skeleton-$it")
                .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.RequestFocus))
        }
        rule.runOnIdle { paging.value = false }
        repeat(4) { rule.onNodeWithTag("home-paging-skeleton-$it").assertDoesNotExist() }
        card.assertIsFocused()
    }

    @Test
    fun cardFrameReusesDecorationUntilThemeChanges() {
        val selected = mutableStateOf("a")
        val theme = mutableStateOf(AppTheme.CLASSIC)
        val frames = mutableListOf<CardFrame>()
        rule.setContent {
            LostFilmTheme(theme.value) {
                val key = selected.value
                val frame = rememberCardFrame(LostFilmShapes.Medium, 1.065f)
                SideEffect { if (key == "a") frames.add(frame) }
            }
        }
        rule.runOnIdle { selected.value = "b" }
        rule.runOnIdle { selected.value = "a" }
        rule.runOnIdle {
            assertSame(frames.first().focusedBorder, frames.last().focusedBorder)
            theme.value = AppTheme.AMOLED
        }
        rule.runOnIdle {
            assertNotEquals(frames.first().focusedBorder, frames.last().focusedBorder)
        }
    }

    @OptIn(ExperimentalCoilApi::class)
    @Test
    fun railMovesFocusWithoutReloadingVisiblePosters() {
        val keys = listOf("a", "b", "c")
        val requesters = keys.associateWith { FocusRequester() }
        val selected = mutableStateOf<String?>(null)
        val items =
            mutableStateOf(keys.map { homeSummary(it).copy(posterUrl = "/Static/Images/$it.jpg") })
        val thumbnails = keys.associateWith { AtomicInteger() }
        val requests = mutableListOf<String>()
        val images = AsyncImagePreviewHandler { request ->
            val file = request.data.toString().substringAfterLast('/')
            requests.add(file)
            object : Image by ColorImage(width = 320, height = 180) {
                override fun draw(canvas: Canvas) {
                    if (canvas.width ==
                        12
                    ) {
                        thumbnails.getValue(file.removeSuffix(".jpg")).incrementAndGet()
                    }
                }
            }
        }
        rule.setContent {
            CompositionLocalProvider(
                LocalInspectionMode provides true,
                LocalAsyncImagePreviewHandler provides images,
            ) {
                LostFilmTheme {
                    HomeRail(
                        railId = HOME_RAIL_ALL_NEW,
                        items = items.value,
                        focusedItemKey = selected,
                        entryFocusRequester = requesters.getValue("a"),
                        cardFocusRequesters = requesters,
                        listState = rememberLazyListState(),
                        leftTargetRequester = null,
                        isPaging = false,
                        onItemFocused = { key, _ -> selected.value = key },
                        onRailFocusChanged = {},
                        onOpenDetails = {},
                        onEndReached = {},
                        hasNextPage = false,
                        pagingFailed = false,
                    )
                }
            }
        }
        rule.waitUntil(5_000) { thumbnails.values.all { it.get() > 0 } }
        for (key in listOf("a", "b", "a", "b", "c")) {
            rule.runOnIdle { requesters.getValue(key).requestFocus() }
            rule.onNodeWithTag(posterTag(key)).assertIsFocused()
            assertEquals(key, selected.value)
        }
        rule.runOnIdle { assertEquals(keys.map { "$it.jpg" }, requests.sorted()) }
        rule.onNodeWithTag("poster-watched:c", useUnmergedTree = true).assertDoesNotExist()
        rule.runOnIdle {
            items.value = items.value.map { it.copy(isWatched = it.detailsUrl == "c") }
        }
        rule.onNodeWithTag("poster-watched:c", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag(posterTag("c")).assertIsFocused()
        assertEquals(listOf(1, 1, 1), thumbnails.values.map { it.get() })
    }

    @OptIn(ExperimentalCoilApi::class)
    @Test
    fun posterSizeIncludesFocusAndDensityWithoutReloadingOnFocus() {
        val sizes = mutableListOf<Size>()
        val focused = mutableStateOf(false)
        val density = mutableStateOf(Density(1f))
        val images = AsyncImagePreviewHandler { request ->
            sizes.add(request.sizeResolver.size())
            ColorImage(width = 112, height = 172)
        }
        val item = homeSummary("a")
        rule.setContent {
            CompositionLocalProvider(
                LocalInspectionMode provides true,
                LocalAsyncImagePreviewHandler provides images,
                LocalDensity provides density.value,
            ) {
                LostFilmTheme { PosterCard(item, {}, isFocused = focused.value) }
            }
        }
        rule.runOnIdle { focused.value = true }
        rule.runOnIdle { density.value = Density(2f) }
        rule.waitForIdle()
        assertEquals(listOf(Size(119, 183), Size(239, 366)), sizes)
    }
}
