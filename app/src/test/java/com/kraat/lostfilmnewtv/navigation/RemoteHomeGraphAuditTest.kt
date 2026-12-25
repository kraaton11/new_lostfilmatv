package com.kraat.lostfilmnewtv.navigation

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.kraat.lostfilmnewtv.TestHiltActivity
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.repository.DetailsResult
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.di.UnitTestFakeRepository
import com.kraat.lostfilmnewtv.ui.home.posterTag
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-w960dp-h540dp-land-hdpi")
class RemoteHomeGraphAuditTest {
    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<TestHiltActivity>()

    @Inject lateinit var repository: LostFilmRepository

    @Test
    fun backFromDetailsRestoresDistantPoster() {
        hilt.inject()
        val items = List(20) { index ->
            val url = "https://example.test/series/a/season_1/episode_${index + 1}/"
            ReleaseSummary(
                id = url,
                kind = ReleaseKind.SERIES,
                titleRu = "Сериал $index",
                episodeTitleRu = "Эпизод",
                seasonNumber = 1,
                episodeNumber = index + 1,
                releaseDateRu = "14.03.2026",
                posterUrl = "",
                detailsUrl = url,
                pageNumber = 1,
                positionInPage = index,
                fetchedAt = 0L,
            )
        }
        (repository as UnitTestFakeRepository).apply {
            pageState = PageState.Content(1, items, hasNextPage = false, isStale = false)
            detailsResult = DetailsResult.Success(
                ReleaseDetails(
                    detailsUrl = items[12].detailsUrl,
                    kind = ReleaseKind.SERIES,
                    titleRu = "Сериал 12",
                    seasonNumber = 1,
                    episodeNumber = 13,
                    releaseDateRu = "14 марта 2026",
                    posterUrl = "",
                    fetchedAt = 0L,
                    torrentLinks = emptyList(),
                ),
                false,
            )
        }
        rule.setContent { LostFilmTheme { AppNavGraph() } }
        fun poster(index: Int) = rule.onNodeWithTag(posterTag(items[index].detailsUrl))
            .assertIsDisplayed().assertIsFocused()
        repeat(12) { poster(it).performKeyInput { pressKey(Key.DirectionRight) } }
        poster(12).performKeyInput { pressKey(Key.DirectionCenter) }
        rule.onNodeWithTag("details-series-guide-action").assertIsDisplayed()
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        poster(12).performKeyInput { pressKey(Key.DirectionLeft) }
        poster(11)
    }
}
