package com.kraat.lostfilmnewtv.navigation

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.TestHiltActivity
import com.kraat.lostfilmnewtv.data.auth.AuthRepositoryContract
import com.kraat.lostfilmnewtv.data.model.AuthState
import com.kraat.lostfilmnewtv.data.model.LostFilmSearchItem
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.ScheduleDay
import com.kraat.lostfilmnewtv.data.model.ScheduleItem
import com.kraat.lostfilmnewtv.data.model.ScheduleMonth
import com.kraat.lostfilmnewtv.data.model.SeriesGuide
import com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode
import com.kraat.lostfilmnewtv.data.model.SeriesGuideSeason
import com.kraat.lostfilmnewtv.data.model.SeriesOverview
import com.kraat.lostfilmnewtv.data.model.WatchHistoryEntry
import com.kraat.lostfilmnewtv.data.repository.DetailsResult
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.data.repository.ScheduleResult
import com.kraat.lostfilmnewtv.data.repository.SearchResultsResult
import com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult
import com.kraat.lostfilmnewtv.data.repository.SeriesOverviewResult
import com.kraat.lostfilmnewtv.di.UnitTestFakeAuthRepository
import com.kraat.lostfilmnewtv.di.UnitTestFakeRepository
import com.kraat.lostfilmnewtv.ui.home.posterTag
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.time.LocalDate
import javax.inject.Inject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-w960dp-h540dp-land-hdpi")
class RemoteJourneyTest {
    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<TestHiltActivity>()

    @Inject lateinit var repository: LostFilmRepository

    @Inject lateinit var auth: AuthRepositoryContract

    private val base = "https://example.test/series/Test/"
    private val episodes = (1..18).map {
        val url = "${base}season_1/episode_$it/"
        SeriesGuideEpisode(url, null, 1, it, "Серия $it", "14.03.2026", false)
    }
    private val episode = episodes[14].detailsUrl
    private val movieUrl = "https://example.test/movies/Test/"
    private val poster = posterTag(episode)
    private val account = "settings-account-auth-action"
    private val query = "search-query-input"

    private fun start(action: String) {
        hilt.inject()
        val signedIn = action == "history"
        (auth as UnitTestFakeAuthRepository).authState = AuthState(signedIn, null)
        val movie = action == "schedule"
        val item = ReleaseSummary(
            id = episode,
            kind = ReleaseKind.SERIES,
            titleRu = "Перевал",
            episodeTitleRu = "Серия 15",
            seasonNumber = 1,
            episodeNumber = 15,
            releaseDateRu = "14.03.2026",
            posterUrl = "",
            detailsUrl = episode,
            pageNumber = 1,
            positionInPage = 0,
            fetchedAt = 0L,
        )
        (repository as UnitTestFakeRepository).apply {
            pageState = PageState.Content(1, listOf(item), false, false)
            val rows = (0..17).map {
                LostFilmSearchItem("Поиск $it", targetUrl = "$base$it/", kind = ReleaseKind.SERIES)
            }
            searchResult = SearchResultsResult.Success("Test", rows)
            history = rows.map { WatchHistoryEntry(it.titleRu, "", null, it.targetUrl, 1, 18) }
            val films = (0..17).map {
                ScheduleItem("Кино $it", null, "$movieUrl$it/", ReleaseKind.MOVIE)
            }
            val day = ScheduleDay(LocalDate.now(), "Сегодня", true, films)
            scheduleResult = ScheduleResult.Success(ScheduleMonth("Месяц", listOf(day)))
            val season = SeriesGuideSeason(1, episodes)
            seriesGuideResult = SeriesGuideResult.Success(
                SeriesGuide("Перевал", null, null, listOf(season)),
            )
            overviewResult = SeriesOverviewResult.Success(
                SeriesOverview(base, "Перевал", descriptionRu = "Описание сериала"),
            )
            detailsResult = DetailsResult.Success(
                ReleaseDetails(
                    detailsUrl = if (movie) "${movieUrl}15/" else episode,
                    kind = if (movie) ReleaseKind.MOVIE else ReleaseKind.SERIES,
                    titleRu = "Перевал",
                    seasonNumber = if (movie) null else 1,
                    episodeNumber = if (movie) null else 15,
                    releaseDateRu = "14.03.2026",
                    posterUrl = "",
                    fetchedAt = 0L,
                    episodeOverviewRu = "Описание",
                ),
                false,
            )
        }
        rule.setContent { LostFilmTheme { AppNavGraph() } }
        focus(poster)
        press(Key.DirectionLeft)
        seek("home-action-$action", Key.DirectionUp)
        press(Key.DirectionCenter)
    }

    private fun press(key: Key) {
        rule.onNode(isFocused()).performKeyInput { pressKey(key) }
    }

    private fun back() {
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun focus(tag: String) {
        try {
            rule.waitUntil(5_000) { rule.onNode(hasTestTag(tag) and isFocused()).isDisplayed() }
        } catch (timeout: ComposeTimeoutException) {
            val actual = rule.onAllNodes(isFocused()).fetchSemanticsNodes().map {
                it.config.getOrElse(SemanticsProperties.TestTag) { "untagged" }
            }
            throw AssertionError("Expected $tag, focused $actual", timeout)
        }
    }

    private fun seek(tag: String, direction: Key) {
        repeat(15) {
            if (rule.onNode(hasTestTag(tag) and isFocused()).isDisplayed()) return
            press(direction)
        }
        focus(tag)
    }

    private fun row(label: String) {
        val match = hasText(label) and hasClickAction() and isFocused()
        rule.waitUntil(5_000) { rule.onNode(match).isDisplayed() }
    }

    private fun home(action: String) {
        back()
        focus("home-action-$action")
        press(Key.DirectionRight)
        focus(poster)
    }

    private fun guide() {
        for (index in 0..14) {
            focus("series-guide-row-${episodes[index].detailsUrl}")
            if (index < 14) press(Key.DirectionDown)
        }
        press(Key.DirectionCenter)
        focus("details-primary-action")
    }

    @Test
    fun searchGuideOverview() {
        start("search")
        focus(query)
        rule.onNodeWithTag(query).performTextInput("Test")
        rule.waitUntil(5_000) { rule.onNodeWithTag("search-result-0").isDisplayed() }
        for (index in 0..15) {
            press(Key.DirectionDown)
            focus("search-result-$index")
        }
        press(Key.DirectionCenter)
        guide()
        press(Key.DirectionRight)
        focus("details-series-overview-action")
        press(Key.DirectionCenter)
        focus("series-overview-hero")
        back()
        focus("details-series-overview-action")
        back()
        focus("series-guide-row-$episode")
        back()
        focus("search-result-15")
        home("search")
    }

    @Test
    fun scheduleMovieOverview() {
        start("schedule")
        for (index in 0..15) {
            row("Кино $index")
            if (index < 15) press(Key.DirectionDown)
        }
        press(Key.DirectionCenter)
        focus("details-primary-action")
        press(Key.DirectionRight)
        focus("details-movie-description-action")
        press(Key.DirectionCenter)
        focus("movie-overview-hero")
        back()
        focus("details-movie-description-action")
        back()
        row("Кино 15")
        home("schedule")
    }

    @Test
    fun accountSwitchDropsHistoryEvenWhenBothAccountsAreSignedIn() {
        start("history")
        row("Поиск 0")
        rule.runOnIdle {
            (repository as UnitTestFakeRepository).sessionChanges.value = 2L
        }
        focus(poster)
        rule.onNode(hasText("Поиск 0")).assertDoesNotExist()
    }

    @Test
    fun historyGuideDetails() {
        start("history")
        for (index in 0..15) {
            row("Поиск $index")
            if (index < 15) press(Key.DirectionDown)
        }
        press(Key.DirectionCenter)
        guide()
        back()
        focus("series-guide-row-$episode")
        back()
        row("Поиск 15")
        home("history")
    }

    @Test
    fun settingsSourceCancelLogin() {
        start("settings")
        focus("settings-section-playback")
        seek("settings-section-source", Key.DirectionDown)
        press(Key.DirectionRight)
        seek(account, Key.DirectionDown)
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) {
            rule.onNode(hasText(rule.activity.getString(R.string.auth_title))).isDisplayed()
        }
        back()
        focus(account)
        back()
        focus("settings-section-source")
        home("settings")
    }
}
