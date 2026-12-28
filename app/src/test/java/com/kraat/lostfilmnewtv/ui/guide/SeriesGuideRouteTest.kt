package com.kraat.lostfilmnewtv.ui.guide

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.SavedStateHandle
import com.kraat.lostfilmnewtv.data.model.FavoriteMutationResult
import com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesGuide
import com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode
import com.kraat.lostfilmnewtv.data.model.SeriesGuideSeason
import com.kraat.lostfilmnewtv.data.repository.DetailsResult
import com.kraat.lostfilmnewtv.data.repository.EpisodeWatchedChange
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.data.repository.RepositoryFake
import com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult
import com.kraat.lostfilmnewtv.navigation.AppDestination
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class SeriesGuideRouteTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun verticalKeysStayInColumnAndScrollBeyondVisibleRows() {
        val guide = longGuide()
        val episodes = guide.seasons.last().episodes
        val url = episodes.first().detailsUrl
        val repository = FakeSeriesGuideRepository.success(
            url,
            guide.copy(selectedEpisodeDetailsUrl = "https://example.org$url?from=guide"),
        )
        val viewModel = routeViewModel(url, repository)
        assertEquals(true, viewModel.uiState.value.isLoading)
        composeRule.setContent {
            LostFilmTheme { SeriesGuideRoute(onOpenDetails = {}, viewModel = viewModel) }
        }
        val first = composeRule.onNodeWithTag("series-guide-row-$url")
        first.assertIsFocused().performKeyInput { pressKey(Key.DirectionUp) }
        first.assertIsFocused()
        for (episode in episodes.dropLast(1)) {
            composeRule.onNodeWithTag("series-guide-row-${episode.detailsUrl}").assertIsFocused()
                .performKeyInput { pressKey(Key.DirectionDown) }
        }
        val last = composeRule.onNodeWithTag("series-guide-row-${episodes.last().detailsUrl}")
        last.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        last.assertIsFocused().performKeyInput { pressKey(Key.DirectionLeft) }
        val season = composeRule.onNodeWithTag("series-guide-season-1")
        season.assertIsFocused().performKeyInput { pressKey(Key.DirectionUp) }
        season.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        last.assertIsFocused()
    }

    @Test
    fun startsAtEarliestUnwatchedEpisodeUnlessCurrentEpisodeIsKnown() {
        val season = longGuide().seasons.last()
        val reverse = season.copy(episodes = season.episodes.reversed())
        assertEquals(3, reverse.episodes[reverse.initialRow(null)].episodeNumber)
        assertEquals(0, season.initialRow(season.episodes.first().detailsUrl))
        val watched = season.copy(episodes = season.episodes.map { it.copy(isWatched = true) })
        assertEquals(0, watched.initialRow(null))
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun remembersRowAcrossSeasonChangesAndDetailsReturn() {
        val guide = longGuide()
        val url = requireNotNull(guide.selectedEpisodeDetailsUrl)
        val viewModel = routeViewModel(url, FakeSeriesGuideRepository.success(url, guide))
        val restoration = StateRestorationTester(composeRule)
        var opened = ""
        restoration.setContent {
            LostFilmTheme {
                SeriesGuideRoute(onOpenDetails = { opened = it }, viewModel = viewModel)
            }
        }
        val next = guide.seasons.last().episodes[14].detailsUrl
        val other = guide.seasons.first().episodes.first().detailsUrl
        fun move(tag: String, key: Key) {
            composeRule.onNodeWithTag("series-guide-$tag").assertIsFocused()
                .performKeyInput { pressKey(key) }
        }
        move("row-$url", Key.DirectionDown)
        move("row-$next", Key.DirectionLeft)
        move("season-1", Key.DirectionDown)
        move("season-2", Key.DirectionRight)
        move("row-$other", Key.DirectionLeft)
        move("season-2", Key.DirectionUp)
        move("season-1", Key.DirectionRight)
        move("row-$next", Key.DirectionCenter)
        assertEquals(next, opened)
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithTag("series-guide-row-$next").assertIsFocused()
    }

    @Test
    fun opensSeasonContainingCurrentEpisode() {
        val guide = longGuide()
        val url = requireNotNull(guide.selectedEpisodeDetailsUrl)
        val viewModel = routeViewModel(url, FakeSeriesGuideRepository.success(url, guide))
        viewModel.onStart()
        val state = viewModel.uiState.value
        assertEquals(1, state.seasons[state.selectedSeasonIndex].seasonNumber)
        assertEquals(url, state.selectedEpisodeDetailsUrl)
    }

    @Test
    fun sortsSeasonsAndOpensFirstSeasonWhenEpisodeIsMissing() {
        val state = loadMixedGuide("/missing/")
        assertEquals(listOf(1, 2, 0), state.seasons.map { it.seasonNumber })
        assertEquals(1, state.seasons[state.selectedSeasonIndex].seasonNumber)
        assertEquals(null, state.selectedEpisodeDetailsUrl)
    }

    @Test
    fun sortsEpisodesNumericallyIncludingSpecials() {
        val state = loadMixedGuide("/series/Test/season_2/episode_2/")
        assertEquals(2, state.seasons[state.selectedSeasonIndex].seasonNumber)
        state.seasons.forEach { season ->
            assertEquals(listOf(1, 2, 10), season.episodes.map { it.episodeNumber })
        }
    }

    @Test
    fun opensSpecialByReleasePath() {
        val url = "/series/Test/season_0/episode_2/"
        val state = loadMixedGuide("https://example.org$url?from=details")
        assertEquals(0, state.seasons[state.selectedSeasonIndex].seasonNumber)
        assertEquals(url, state.selectedEpisodeDetailsUrl)
        assertEquals(2, state.selectedSeasonIndex)
    }

    private fun loadMixedGuide(url: String): SeriesGuideUiState {
        val template = longGuide().seasons.last().episodes.first()
        val seasons = listOf(2, 0, 1).map { season ->
            val episodes = listOf(10, 2, 1).map { number ->
                template.copy(
                    detailsUrl = "/series/Test/season_${season}/episode_$number/",
                    seasonNumber = season,
                    episodeNumber = number,
                )
            }
            SeriesGuideSeason(season, episodes)
        }
        val guide = testGuide(url).copy(seasons = seasons)
        val viewModel = routeViewModel(url, FakeSeriesGuideRepository.success(url, guide))
        viewModel.onStart()
        return viewModel.uiState.value
    }

    @Test
    @Config(qualifiers = "ru-w960dp-h540dp-land")
    fun focusesDistantEpisodeAndNavigatesSeasons() {
        val guide = longGuide()
        val url = requireNotNull(guide.selectedEpisodeDetailsUrl)
        val season = guide.seasons.last()
        composeRule.setContent {
            LostFilmTheme {
                SeriesGuideScreen(
                    state = SeriesGuideUiState(
                        title = guide.seriesTitleRu,
                        seasons = listOf(season),
                        selectedEpisodeDetailsUrl = url,
                    ),
                    onRetry = {},
                    onSeasonSelected = {},
                    onEpisodeClick = {},
                )
            }
        }
        val row = composeRule.onNodeWithTag("series-guide-row-$url")
        row.assertIsFocused().performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.onNodeWithText("Сезон 1").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionRight) }
        row.assertIsFocused()
    }

    @Test
    fun route_showsGuideContent_andMarksCurrentEpisodeSelected() {
        val currentEpisodeUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_8/"

        composeRule.setContent {
            SeriesGuideRoute(
                onOpenDetails = {},
                viewModel = routeViewModel(
                    currentEpisodeUrl,
                    FakeSeriesGuideRepository.success(currentEpisodeUrl),
                ),
            )
        }

        composeRule.waitForText("Третий лишний")
        composeRule.onNodeWithTag("series-guide-row-$currentEpisodeUrl").assertIsSelected()
    }

    @Test
    fun route_focusesCurrentEpisodeRow_afterFirstComposition() {
        val currentEpisodeUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_8/"

        composeRule.setContent {
            SeriesGuideRoute(
                onOpenDetails = {},
                viewModel = routeViewModel(
                    currentEpisodeUrl,
                    FakeSeriesGuideRepository.success(currentEpisodeUrl),
                ),
            )
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val node = composeRule.onAllNodesWithTag("series-guide-row-$currentEpisodeUrl")
                .fetchSemanticsNodes()
                .singleOrNull()
                ?: return@waitUntil false
            SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithTag("series-guide-row-$currentEpisodeUrl").assertIsFocused()
    }

    @Test
    fun route_showsRetryState_whenGuideLoadFails() {
        val currentEpisodeUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_8/"

        composeRule.setContent {
            SeriesGuideRoute(
                onOpenDetails = {},
                viewModel = routeViewModel(
                    currentEpisodeUrl,
                    FakeSeriesGuideRepository.error(currentEpisodeUrl, "offline"),
                ),
            )
        }

        composeRule.waitForText("offline")
        composeRule.onNodeWithText("Повторить").assertIsFocused()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForTag("series-guide-row-$currentEpisodeUrl")
        composeRule.onNodeWithText("offline").assertDoesNotExist()
    }

    @Test
    fun route_callsOnOpenDetails_whenEpisodeRowIsClicked() {
        val currentEpisodeUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_8/"
        val targetEpisodeUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_7/"
        var openedUrl: String? = null

        composeRule.setContent {
            SeriesGuideRoute(
                onOpenDetails = { openedUrl = it },
                viewModel = routeViewModel(
                    currentEpisodeUrl,
                    FakeSeriesGuideRepository.success(currentEpisodeUrl),
                ),
            )
        }

        composeRule.waitForTag("series-guide-row-$targetEpisodeUrl")
        composeRule.onNodeWithTag("series-guide-row-$targetEpisodeUrl")
            .performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(targetEpisodeUrl, openedUrl)
    }

    @Test
    fun route_appliesWatchedChangeFromRepositoryFlow() {
        val currentEpisodeUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_8/"
        val repository = FakeSeriesGuideRepository.success(currentEpisodeUrl)
        val viewModel = routeViewModel(currentEpisodeUrl, repository)

        composeRule.setContent {
            SeriesGuideRoute(onOpenDetails = {}, viewModel = viewModel)
        }
        composeRule.waitForText("Третий лишний")

        composeRule.runOnIdle {
            repository.watchedChangesFlow.tryEmit(
                EpisodeWatchedChange(
                    detailsUrl = currentEpisodeUrl,
                    playEpisodeId = "810002008",
                    isWatched = true,
                ),
            )
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.seasons
                .flatMap { it.episodes }
                .firstOrNull { it.detailsUrl == currentEpisodeUrl }
                ?.isWatched == true
        }
    }
}

private fun ComposeContentTestRule.waitForTag(tag: String) {
    waitUntil(timeoutMillis = 5_000) {
        onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }
}

private fun ComposeContentTestRule.waitForText(text: String) {
    waitUntil(timeoutMillis = 5_000) {
        onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }
}

private fun routeViewModel(
    detailsUrl: String,
    repository: LostFilmRepository,
): SeriesGuideViewModel = SeriesGuideViewModel(
    repository = repository,
    savedStateHandle = SavedStateHandle(
        mapOf(AppDestination.SeriesGuide.DETAILS_URL_ARG to detailsUrl),
    ),
    ioDispatcher = Dispatchers.Unconfined,
)

private class FakeSeriesGuideRepository(
    private val scriptedGuideResults: ConcurrentHashMap<String, MutableList<SeriesGuideResult>>,
) : RepositoryFake() {
    override fun observeFavoriteReleases(
        pageNumber: Int,
        filter: ReleaseWatchFilter,
        latestOnly: Boolean,
    ): Flow<FavoriteReleasesResult> = flow { emit(FavoriteReleasesResult.Unavailable()) }
    override suspend fun invalidateCache() {}
    val loadedGuideUrls = CopyOnWriteArrayList<String>()
    val watchedChangesFlow = MutableSharedFlow<EpisodeWatchedChange>(
        replay = 1,
        extraBufferCapacity = 64,
    )

    override fun observeEpisodeWatchedChanges(): Flow<EpisodeWatchedChange> =
        watchedChangesFlow.asSharedFlow()

    override suspend fun loadPage(pageNumber: Int): PageState {
        error("Page loading is not used in guide route tests")
    }

    override suspend fun loadDetails(detailsUrl: String): DetailsResult {
        error("Details loading is not used in guide route tests")
    }

    override suspend fun loadSeriesGuide(detailsUrl: String): SeriesGuideResult {
        loadedGuideUrls += detailsUrl
        return scriptedGuideResults[detailsUrl]?.removeAt(0)
            ?: error("No scripted guide result for $detailsUrl")
    }

    override suspend fun loadWatchedState(detailsUrl: String): Boolean? = null

    override suspend fun setEpisodeWatched(
        detailsUrl: String,
        playEpisodeId: String,
        targetWatched: Boolean,
    ): Boolean? = targetWatched

    override suspend fun setFavorite(
        detailsUrl: String,
        targetFavorite: Boolean,
    ): FavoriteMutationResult = FavoriteMutationResult.RequiresLogin

    companion object {
        fun success(
            selectedEpisodeUrl: String,
            guide: SeriesGuide = testGuide(selectedEpisodeUrl),
        ): FakeSeriesGuideRepository = FakeSeriesGuideRepository(
            scriptedGuideResults = ConcurrentHashMap(
                mapOf(
                    selectedEpisodeUrl to mutableListOf(
                        SeriesGuideResult.Success(guide),
                    ),
                ),
            ),
        )

        fun error(detailsUrl: String, message: String): FakeSeriesGuideRepository =
            FakeSeriesGuideRepository(
                scriptedGuideResults = ConcurrentHashMap(
                    mapOf(
                        detailsUrl to mutableListOf(
                            SeriesGuideResult.Error(message),
                            SeriesGuideResult.Success(testGuide(detailsUrl)),
                        ),
                    ),
                ),
            )
    }
}

private fun testGuide(selectedEpisodeUrl: String): SeriesGuide = SeriesGuide(
    seriesTitleRu = "Третий лишний",
    posterUrl = "https://www.lostfilm.today/Static/Images/810/Posters/image.jpg",
    selectedEpisodeDetailsUrl = selectedEpisodeUrl,
    seasons = listOf(
        SeriesGuideSeason(
            seasonNumber = 2,
            episodes = listOf(
                SeriesGuideEpisode(
                    detailsUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_8/",
                    episodeId = "810002008",
                    seasonNumber = 2,
                    episodeNumber = 8,
                    episodeTitleRu = "Левые новости",
                    releaseDateRu = "24.03.2026",
                    isWatched = false,
                ),
                SeriesGuideEpisode(
                    detailsUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_7/",
                    episodeId = "810002007",
                    seasonNumber = 2,
                    episodeNumber = 7,
                    episodeTitleRu = "Сьюзен мотает срок",
                    releaseDateRu = "21.03.2026",
                    isWatched = true,
                ),
            ),
        ),
    ),
)

private fun longGuide(): SeriesGuide {
    val guide = testGuide("/series/Test/season_1/episode_14/")
    val episodes = (1..16).map { number ->
        SeriesGuideEpisode(
            detailsUrl = "/series/Test/season_1/episode_$number/",
            episodeId = null,
            seasonNumber = 1,
            episodeNumber = number,
            episodeTitleRu = "Серия $number",
            releaseDateRu = "24.03.2026",
            isWatched = number < 3,
        )
    }
    return guide.copy(seasons = guide.seasons + SeriesGuideSeason(1, episodes))
}
