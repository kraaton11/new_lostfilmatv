package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import coil3.ColorImage
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.AsyncImagePainter
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import coil3.request.ErrorResult
import coil3.size.Size
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.ui.components.LocalLostFilmBaseUrl
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoilApi::class)
@RunWith(RobolectricTestRunner::class)
class HomeBackdropTest {
    @get:Rule
    val rule = createComposeRule()

    private val key = mutableStateOf<String?>("1")
    private val theme = mutableStateOf(AppTheme.CLASSIC)
    private val mirror = mutableStateOf("https://one.invalid")
    private val calls = mutableListOf<String>()
    private val selection = HomeSelection(
        (1..22).map {
            homeSummary("$it").copy(backdropUrl = if (it >= 21) null else "/Static/Images/$it.jpg")
        } + homeSummary("shared").copy(backdropUrl = "/Static/Images/1.jpg"),
        key,
        null,
    )

    private var actions = HomeActions()

    private fun show(onLoad: suspend (String) -> Unit = {}) {
        val success = AsyncImagePreviewHandler { request ->
            assertEquals(Size(1280, 720), request.sizeResolver.size())
            calls.add(request.data.toString())
            onLoad(request.data.toString())
            ColorImage(
                width = 800,
                height = if (request.data.toString().endsWith("/portrait.jpg")) 1200 else 450,
            )
        }
        val images = AsyncImagePreviewHandler { loader, request ->
            if (request.data.toString().endsWith("/error.jpg")) {
                calls.add(request.data.toString())
                AsyncImagePainter.State.Error(
                    null,
                    ErrorResult(null, request, IllegalStateException()),
                )
            } else {
                success.handle(loader, request)
            }
        }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(
                LocalInspectionMode provides true,
                LocalAsyncImagePreviewHandler provides images,
                LocalLostFilmBaseUrl provides mirror.value,
            ) {
                LostFilmTheme(theme.value) {
                    HomeSelectionBackdrop(false, selection, actions, false, false)
                }
            }
        }
        tick()
    }

    private fun tick(ms: Long = 48) {
        repeat((ms / 16).toInt()) {
            rule.mainClock.advanceTimeByFrame()
            rule.waitForIdle()
        }
    }

    @Test
    fun movingAwayCancelsPendingPreviewAndIgnoresLateResult() {
        val response = CompletableDeferred<HomeReleasePreview>()
        var cancelled = false
        actions = HomeActions(loadReleasePreview = {
            if (it == "21") {
                try {
                    response.await()
                } finally {
                    cancelled = !response.isCompleted
                }
            } else {
                HomeReleasePreview(description = it)
            }
        })
        show()
        rule.runOnUiThread { key.value = "21" }
        tick(352)
        rule.runOnUiThread { key.value = "2" }
        tick(352)
        assertTrue(cancelled)
        response.complete(HomeReleasePreview(backdropUrl = "/Static/Images/late.jpg"))
        tick()
        assertEquals("2", selection.preview.description)
        assertEquals(listOf("1.jpg", "2.jpg"), calls.map { it.substringAfterLast('/') })
    }

    @Test
    fun sharedUrlKeepsPendingRequest() {
        val image = CompletableDeferred<Unit>()
        show { image.await() }
        rule.runOnUiThread { key.value = "shared" }
        tick(256)
        image.complete(Unit)
        tick(80)
        assertEquals(1, calls.size)
        rule.onNodeWithTag("home-backdrop").assertExists()
    }

    @Test
    fun imageErrorClearsPreviousBackdrop() {
        actions =
            HomeActions(loadReleasePreview = {
                HomeReleasePreview(backdropUrl = "/Static/Images/error.jpg")
            })
        show()
        rule.runOnUiThread { key.value = "21" }
        tick(400)
        assertEquals(2, calls.size)
        rule.onNodeWithTag("home-backdrop").assertDoesNotExist()
    }

    @Test
    fun expiresAfter800msWithoutDiscardingLatePreview() {
        val response = CompletableDeferred<HomeReleasePreview>()
        actions = HomeActions(loadReleasePreview = { response.await() })
        show()
        rule.runOnUiThread { key.value = "21" }
        tick(768)
        rule.onNodeWithTag("home-backdrop").assertExists()
        tick(96)
        rule.onNodeWithTag("home-backdrop").assertDoesNotExist()
        response.complete(HomeReleasePreview(backdropUrl = "/Static/Images/late.jpg"))
        tick(80)
        rule.onNodeWithTag("home-backdrop").assertExists()
        assertEquals(listOf("1.jpg", "late.jpg"), calls.map { it.substringAfterLast('/') })
    }

    @Test
    fun slowImageCannotExtendPreviewDeadline() {
        val image = CompletableDeferred<Unit>()
        actions =
            HomeActions(loadReleasePreview = {
                HomeReleasePreview(backdropUrl = "/Static/Images/b.jpg")
            })
        show { if (it.endsWith("/b.jpg")) image.await() }
        rule.runOnUiThread { key.value = "21" }
        tick(768)
        rule.onNodeWithTag("home-backdrop").assertExists()
        tick(96)
        rule.onNodeWithTag("home-backdrop").assertDoesNotExist()
        image.complete(Unit)
        tick(80)
        rule.onNodeWithTag("home-backdrop").assertExists()
        assertEquals(2, calls.size)
    }

    @Test
    fun earlyRefinementSkipsOriginalAndSameUrlDoesNotReload() {
        actions =
            HomeActions(loadReleasePreview = {
                HomeReleasePreview(backdropUrl = "/Static/Images/final.jpg")
            })
        show()
        rule.runOnUiThread { key.value = "2" }
        tick(80)
        rule.runOnUiThread {
            selection.update("2", HomeReleasePreview(backdropUrl = "/Static/Images/final.jpg"))
        }
        tick(320)
        assertEquals(listOf("1.jpg", "final.jpg"), calls.map { it.substringAfterLast('/') })
    }

    @Test
    fun portraitClearsPreviousWideImage() {
        actions =
            HomeActions(loadReleasePreview = {
                HomeReleasePreview(backdropUrl = "/Static/Images/portrait.jpg")
            })
        show()
        rule.runOnUiThread { key.value = "21" }
        tick(400)
        assertEquals(2, calls.size)
        rule.onNodeWithTag("home-backdrop").assertDoesNotExist()
    }

    @Test
    fun holdsWideImageUntilNextPreview() {
        val previews = mutableListOf<String>()
        val response = CompletableDeferred<HomeReleasePreview>()
        actions = HomeActions(loadReleasePreview = {
            previews.add(it)
            if (it ==
                "21"
            ) {
                HomeReleasePreview(backdropUrl = "/Static/Images/a.jpg")
            } else {
                response.await()
            }
        })
        key.value = "21"
        show()
        tick(352)
        rule.onNodeWithTag("home-backdrop").assertExists()
        rule.runOnUiThread { key.value = "22" }
        tick(256)
        assertEquals(listOf("21"), previews)
        assertEquals(listOf("https://one.invalid/Static/Images/a.jpg"), calls)
        rule.onNodeWithTag("home-backdrop").assertExists()
        tick(112)
        assertEquals(listOf("21", "22"), previews)
        rule.onNodeWithTag("home-backdrop").assertExists()
        response.complete(HomeReleasePreview(backdropUrl = "/Static/Images/b.jpg"))
        tick(80)
        assertEquals(listOf("a.jpg", "b.jpg"), calls.map { it.substringAfterLast('/') })
        rule.onNodeWithTag("home-backdrop").assertExists()
    }

    @Test
    fun returningBeforeSettleReusesReadyImage() {
        show()
        rule.runOnUiThread { key.value = "2" }
        tick(80)
        rule.runOnUiThread { key.value = "1" }
        tick(256)
        rule.onNodeWithTag("home-backdrop").assertExists()
        assertEquals(1, calls.size)
    }

    @Test
    fun skipsIntermediateCardsAndAcceptsPreviewWithoutSecondDelay() {
        show()
        assertEquals(1, calls.size)
        for (i in 2..20) {
            rule.runOnUiThread { key.value = "$i" }
            tick(80)
        }
        tick(64)
        assertEquals(1, calls.size)
        tick(112)
        assertEquals(listOf("1.jpg", "20.jpg"), calls.map { it.substringAfterLast('/') })
        tick(160)
        rule.runOnUiThread {
            selection.update("20", HomeReleasePreview(backdropUrl = "/Static/Images/better.jpg"))
        }
        tick()
        rule.runOnUiThread {
            selection.update("2", HomeReleasePreview(backdropUrl = "/Static/Images/late.jpg"))
        }
        tick()
        assertEquals("https://one.invalid/Static/Images/better.jpg", calls.last())
        assertEquals(3, calls.size)
    }

    @Test
    fun skipsHiddenArtworkRestoresCurrentMirrorAndClearsMissingImage() {
        actions = HomeActions(loadReleasePreview = { HomeReleasePreview(description = it) })
        theme.value = AppTheme.AMOLED
        show()
        tick(320)
        assertEquals("1", selection.preview.description)
        rule.runOnUiThread {
            key.value = "2"
            theme.value = AppTheme.RED_VELVET
        }
        tick(400)
        assertEquals("2", selection.preview.description)
        assertEquals(0, calls.size)
        rule.runOnUiThread { theme.value = AppTheme.CLASSIC }
        tick(80)
        assertEquals("https://one.invalid/Static/Images/2.jpg", calls.single())
        rule.runOnUiThread { mirror.value = "https://two.invalid" }
        tick(80)
        assertEquals("https://two.invalid/Static/Images/2.jpg", calls.last())
        rule.runOnUiThread { key.value = "21" }
        tick(80)
        rule.onNodeWithTag("home-backdrop").assertExists()
        tick(200)
        rule.onNodeWithTag("home-backdrop").assertExists()
        tick(96)
        rule.onNodeWithTag("home-backdrop").assertDoesNotExist()
        assertEquals(2, calls.size)
    }

    @Test
    fun cancelsPendingImageAndReusesUnchangedArtworkAcrossThemes() {
        val release = CompletableDeferred<Unit>()
        var cancelled = false
        show { url ->
            if (url.endsWith("/1.jpg")) {
                try {
                    release.await()
                } finally {
                    cancelled = !release.isCompleted
                }
            }
        }
        rule.runOnUiThread { key.value = "2" }
        tick(80)
        assertTrue(cancelled)
        tick(240)
        release.complete(Unit)
        for (variant in AppTheme.entries - setOf(AppTheme.RED_VELVET, AppTheme.AMOLED)) {
            rule.runOnUiThread { theme.value = variant }
            tick()
        }
        assertEquals(listOf("1.jpg", "2.jpg"), calls.map { it.substringAfterLast('/') })
        rule.onNodeWithTag("home-backdrop").assertExists()
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "ru-w960dp-h540dp-land-hdpi")
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    fun focusDuringRefreshRejectsRemovedPreviewAndKeepsCurrentImageAcrossThemeChange() {
        val dispatcher = StandardTestDispatcher()
        val items = listOf("A", "B", "C").map { homeSummary(it, "Title $it") }
        val pages = mutableMapOf(1 to PageState.Content(1, items, false, false))
        val repository = FakeHomeLostFilmRepository(pageResults = pages)
        var now = 1000L
        val home = runBlocking {
            createHomeViewModel(repository, SavedStateHandle(), ioDispatcher = dispatcher, clock = {
                now
            })
        }
        home.onStart()
        dispatcher.scheduler.runCurrent()
        val state = mutableStateOf(home.uiState.value)
        val late = CompletableDeferred<HomeReleasePreview>()
        val loading = CompletableDeferred<Unit>()
        val previews = mutableListOf<String>()
        val images = refreshImages(loading)
        actions = refreshActions(home, late, previews)
        showRefreshingHome(home, images) { state.value }
        fun card(id: String) = rule.onNodeWithTag(posterTag(id))
        card("A").performSemanticsAction(SemanticsActions.RequestFocus)
        rule.mainClock.advanceTimeBy(400)
        rule.onNodeWithText("Preview A").assertExists()
        now += 30 * 60 * 1000L
        pages[1] = pages.getValue(1).copy(items = items - items[1])
        home.onResume()
        rule.runOnIdle { state.value = home.uiState.value }
        card("A").assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        rule.mainClock.advanceTimeBy(400)
        card("B").assertIsFocused()
        assertEquals("B", previews.last())
        dispatcher.scheduler.runCurrent()
        rule.runOnIdle { state.value = home.uiState.value }
        rule.mainClock.advanceTimeBy(400)
        card("C").assertIsFocused()
        assertEquals("C-wide.jpg", calls.last())
        rule.runOnIdle { theme.value = AppTheme.AMOLED }
        rule.onNodeWithTag("home-backdrop").assertDoesNotExist()
        late.complete(
            HomeReleasePreview(description = "Late B", backdropUrl = "/Static/Images/B-wide.jpg"),
        )
        loading.complete(Unit)
        rule.runOnIdle { theme.value = AppTheme.CLASSIC }
        rule.mainClock.advanceTimeBy(400)
        card("C").assertIsFocused()
        assertEquals("C", state.value.selectedItemKey)
        rule.onNodeWithText("Title C").assertExists()
        rule.onNodeWithText("Preview C").assertExists()
        rule.onNodeWithText("Late B").assertDoesNotExist()
        rule.onNodeWithTag("home-backdrop").assertExists()
        assertEquals(listOf("A-wide.jpg", "C-wide.jpg", "C-wide.jpg"), calls)
        home.viewModelScope.cancel()
    }

    private fun refreshImages(loading: CompletableDeferred<Unit>) =
        AsyncImagePreviewHandler { request ->
            val url = request.data.toString()
            if (url.endsWith("-wide.jpg")) {
                calls.add(url.substringAfterLast('/'))
                if (url.endsWith("C-wide.jpg")) loading.await()
            }
            ColorImage(width = 800, height = 450)
        }

    private fun refreshActions(
        home: HomeViewModel,
        late: CompletableDeferred<HomeReleasePreview>,
        previews: MutableList<String>,
    ) = HomeActions(
        onCardFocused = home::onCardFocused,
        loadReleasePreview = {
            previews.add(it)
            if (it == "B") {
                late.await()
            } else {
                HomeReleasePreview(
                    description = "Preview $it",
                    backdropUrl = "/Static/Images/$it-wide.jpg",
                )
            }
        },
    )

    private fun showRefreshingHome(
        home: HomeViewModel,
        images: AsyncImagePreviewHandler,
        state: () -> HomeUiState,
    ) {
        rule.setContent {
            CompositionLocalProvider(
                LocalInspectionMode provides true,
                LocalAsyncImagePreviewHandler provides images,
                LocalLostFilmBaseUrl provides mirror.value,
            ) {
                LostFilmTheme(theme.value) {
                    HomeScreen(
                        state = state(),
                        actions = actions,
                        services = HomeScreenServices(focusStateFlow = home.focusState),
                    )
                }
            }
        }
    }
}
