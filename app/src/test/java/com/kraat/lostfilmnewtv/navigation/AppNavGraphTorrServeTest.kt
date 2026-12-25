package com.kraat.lostfilmnewtv.navigation

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.TestHiltActivity
import com.kraat.lostfilmnewtv.data.auth.AuthRepositoryContract
import com.kraat.lostfilmnewtv.data.model.AuthState
import com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.model.SeriesGuide
import com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode
import com.kraat.lostfilmnewtv.data.model.SeriesGuideSeason
import com.kraat.lostfilmnewtv.data.model.TorrentLink
import com.kraat.lostfilmnewtv.data.repository.DetailsResult
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult
import com.kraat.lostfilmnewtv.di.UnitTestAppOverrides
import com.kraat.lostfilmnewtv.di.UnitTestFakeAuthRepository
import com.kraat.lostfilmnewtv.di.UnitTestFakeRepository
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeActionHandler
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeAvailabilityChecker
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeSourceBuilder
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeUrlLauncher
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelBackgroundScheduler
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelPreferences
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelProgram
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelProgramSource
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelPublisher
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelPublisherResult
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelSyncManager
import com.kraat.lostfilmnewtv.ui.home.posterTag
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import com.kraat.lostfilmnewtv.updates.ApkLaunchResult
import com.kraat.lostfilmnewtv.updates.AppUpdateAvailabilityStore
import com.kraat.lostfilmnewtv.updates.AppUpdateBackgroundScheduler as QuietAppUpdateBackgroundScheduler
import com.kraat.lostfilmnewtv.updates.AppUpdateCoordinator
import com.kraat.lostfilmnewtv.updates.AppUpdateInfo
import com.kraat.lostfilmnewtv.updates.AppUpdateRepository
import com.kraat.lostfilmnewtv.updates.GitHubRelease
import com.kraat.lostfilmnewtv.updates.GitHubReleaseClient
import com.kraat.lostfilmnewtv.updates.ReleaseApkLauncher
import com.kraat.lostfilmnewtv.updates.SavedAppUpdate
import com.kraat.lostfilmnewtv.updates.UpdateCheckMode
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockingDetails
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class AppNavGraphTorrServeTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<TestHiltActivity>()

    // Hilt инжектирует те же синглтоны, что зарегистрированы в UnitTestDataModule
    @Inject lateinit var fakeRepository: LostFilmRepository

    @Inject lateinit var fakeAuthRepository: AuthRepositoryContract

    // Перекрываемые зависимости — тест задаёт их явно через поля
    private var torrServeActionHandler: TorrServeActionHandler = unavailableTorrServeActionHandler()
        set(value) {
            field = value
            UnitTestAppOverrides.torrServeActionHandler = value
        }
    private var homeChannelSyncManager: HomeChannelSyncManager = testHomeChannelSyncManager()
        set(value) {
            field = value
            UnitTestAppOverrides.homeChannelSyncManager = value
        }
    private var homeChannelBackgroundScheduler: HomeChannelBackgroundScheduler =
        testHomeChannelBackgroundScheduler()
        set(value) {
            field = value
            UnitTestAppOverrides.homeChannelBackgroundScheduler = value
        }
    private var appUpdateBackgroundScheduler: QuietAppUpdateBackgroundScheduler =
        testAppUpdateBackgroundScheduler()
        set(value) {
            field = value
            UnitTestAppOverrides.appUpdateBackgroundScheduler = value
        }
    private var appUpdateCoordinator: AppUpdateCoordinator? = null
        set(value) {
            field = value
            UnitTestAppOverrides.appUpdateCoordinator = value
        }
    private var playbackPreferencesStore: PlaybackPreferencesStore? = null
        set(value) {
            field = value
            UnitTestAppOverrides.playbackPreferencesStore = value
        }
    private var releaseApkLauncher: ReleaseApkLauncher? = null
        set(value) {
            field = value
            UnitTestAppOverrides.releaseApkLauncher = value
        }
    private var appUpdateRepository: AppUpdateRepository? = null
        set(value) {
            field = value
            UnitTestAppOverrides.appUpdateRepository = value
        }

    @Before
    fun setUp() {
        hiltRule.inject()
        torrServeOpenCalls.set(0)
        UnitTestAppOverrides.reset()
        (fakeRepository as UnitTestFakeRepository).apply {
            pageState =
                PageState.Content(
                    pageNumber = 1,
                    items = listOf(TEST_SUMMARY),
                    hasNextPage = false,
                    isStale = false,
                )
            detailsResult = DetailsResult.Success(TEST_DETAILS, false)
            seriesGuideResult = SeriesGuideResult.Error("not needed")
            favoriteReleasesResult = FavoriteReleasesResult.Unavailable()
        }
        (fakeAuthRepository as UnitTestFakeAuthRepository).authState =
            AuthState(isAuthenticated = false, session = null)
        torrServeActionHandler = unavailableTorrServeActionHandler()
        homeChannelSyncManager = testHomeChannelSyncManager()
        homeChannelBackgroundScheduler = testHomeChannelBackgroundScheduler()
        appUpdateBackgroundScheduler = testAppUpdateBackgroundScheduler()
        appUpdateCoordinator = null
        playbackPreferencesStore = null
        releaseApkLauncher = null
        appUpdateRepository = null

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val resolveInfo = ResolveInfo().apply {
            activityInfo =
                ActivityInfo().apply {
                    packageName = "com.example.torrserver"
                    name = "MainActivity"
                }
        }
        shadowOf(context.packageManager).apply {
            addResolveInfoForIntent(
                Intent(Intent.ACTION_VIEW).apply { data = android.net.Uri.parse("http://") },
                resolveInfo,
            )
            addResolveInfoForIntent(
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(ComponentName(context, TestHiltActivity::class.java)),
                ResolveInfo().apply {
                    activityInfo = ActivityInfo().apply {
                        packageName = context.packageName
                        name = TestHiltActivity::class.java.name
                    }
                },
            )
        }
    }

    @After
    fun tearDown() {
        // фейки — синглтоны из Hilt, сбрасываем состояние вручную
        (fakeRepository as UnitTestFakeRepository).apply {
            pageState =
                PageState.Content(
                    pageNumber = 1,
                    items = listOf(TEST_SUMMARY),
                    hasNextPage = false,
                    isStale = false,
                )
            detailsResult = DetailsResult.Success(TEST_DETAILS, false)
            seriesGuideResult = SeriesGuideResult.Error("not needed")
            favoriteReleasesResult = FavoriteReleasesResult.Unavailable()
        }
        (fakeAuthRepository as UnitTestFakeAuthRepository).authState =
            AuthState(isAuthenticated = false, session = null)
        UnitTestAppOverrides.reset()
    }

    // ── вспомогательный builder для AppNavGraph в тестах ──────────────────

    private fun setContentWithNavGraph(initialDetailsUrl: String? = null) {
        composeRule.setContent {
            LostFilmTheme {
                AppNavGraph(initialDetailsUrl = initialDetailsUrl)
            }
        }
    }

    // ── Тесты ──────────────────────────────────────────────────────────────

    @Test
    fun details_quality_pill_shows_torrserve_feedback_when_opened_from_real_nav_graph() {
        (fakeAuthRepository as UnitTestFakeAuthRepository).authState =
            AuthState(isAuthenticated = true, session = null)
        setContentWithNavGraph()

        composeRule.waitForTag(posterTag(TEST_SUMMARY.detailsUrl))
        composeRule.onNodeWithTag(posterTag(TEST_SUMMARY.detailsUrl))
            .performSemanticsAction(SemanticsActions.OnClick)

        composeRule.waitForText(TEST_DETAILS.titleRu)
        val clickedTag = composeRule.clickExistingTorrServeButton(
            preferredTag = routeTorrServeTag(TEST_SUMMARY.detailsUrl, 0),
            fallbackTag = legacyTorrServeTag(0),
        )
        assertEquals(routeTorrServeTag(TEST_SUMMARY.detailsUrl, 0), clickedTag)
        composeRule.waitUntil(timeoutMillis = 5_000) { torrServeOpenCalls.get() == 1 }
        assertEquals(1, torrServeOpenCalls.get())
    }

    @Test
    fun initialDetailsUrl_opens_details_without_home_click() {
        setContentWithNavGraph(initialDetailsUrl = TEST_SUMMARY.detailsUrl)

        composeRule.waitForText(TEST_DETAILS.titleRu)
        assertEquals(
            1,
            composeRule.onAllNodesWithText(TEST_DETAILS.titleRu).fetchSemanticsNodes().size,
        )
    }

    @Test
    fun homeSearchAction_opensSearchScreen() {
        setContentWithNavGraph()

        composeRule.waitForTag("home-action-search")
        composeRule.onNodeWithTag("home-action-search")
            .performSemanticsAction(SemanticsActions.OnClick)

        composeRule.waitForTag("search-query-input")
    }

    @Test
    fun detailsGuideAction_opensGuide_andGuideRowNavigatesToEpisodeDetails() {
        (fakeAuthRepository as UnitTestFakeAuthRepository).authState =
            AuthState(isAuthenticated = true, session = null)
        val targetEpisodeUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_7/"
        val targetDetails = TEST_DETAILS.copy(
            detailsUrl = targetEpisodeUrl,
            titleRu = "Ted Episode 7 Details",
            seasonNumber = 2,
            episodeNumber = 7,
            episodeTitleRu = "Сьюзен мотает срок",
        )
        (fakeRepository as UnitTestFakeRepository).apply {
            seriesGuideResult =
                SeriesGuideResult.Success(
                    testSeriesGuide(selectedEpisodeUrl = TEST_SUMMARY.detailsUrl),
                )
            detailsResult = DetailsResult.Success(targetDetails, false)
        }

        setContentWithNavGraph()

        composeRule.waitForTag(posterTag(TEST_SUMMARY.detailsUrl))
        composeRule.onNodeWithTag(posterTag(TEST_SUMMARY.detailsUrl))
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForTag("details-series-guide-action")
        composeRule.onNodeWithTag("details-series-guide-action")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForText("Третий лишний")
        composeRule.onNodeWithTag("series-guide-row-$targetEpisodeUrl")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForText(targetDetails.titleRu)
    }

    @Test
    fun startup_composition_syncs_home_channel_once_when_home_content_loads() {
        val syncCalls = AtomicInteger(0)
        homeChannelSyncManager = countingHomeChannelSyncManager(syncCalls)

        setContentWithNavGraph()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            syncCalls.get() == 1
        }
        composeRule.waitForHomeScreen()
        assertEquals(1, syncCalls.get())
    }

    @Test
    fun startup_composition_does_not_schedule_background_update_work() {
        val workManager = mock(androidx.work.WorkManager::class.java)
        appUpdateBackgroundScheduler = QuietAppUpdateBackgroundScheduler(
            readMode = { UpdateCheckMode.QUIET_CHECK },
            workManager = workManager,
        )

        setContentWithNavGraph()

        composeRule.waitForHomeScreen()
        assertEquals(
            0,
            mockingDetails(workManager).invocations.count {
                it.method.name ==
                    "enqueueUniquePeriodicWork"
            },
        )
    }

    @Test
    fun settings_screen_opens_from_home_nav_graph() {
        setContentWithNavGraph()

        composeRule.openSettingsSection(
            sectionTag = "settings-section-playback",
            readyText = "1080p",
        )
        composeRule.onNodeWithTag("settings-section-playback").assertIsSelected()
        composeRule.onNodeWithTag("settings-quality-1080").assertIsSelected()
    }

    @Test
    fun home_shows_update_text_in_service_panel_via_nav_graph() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        appUpdateCoordinator = testAppUpdateCoordinator(
            context = context,
            prefsName = "app-nav-home-saved-update",
            savedUpdate = SavedAppUpdate(latestVersion = "0.2.0", apkUrl = TEST_APK_URL),
        )

        setContentWithNavGraph()

        composeRule.waitForHomeScreen()
        composeRule.waitForText("Можно обновить")
        composeRule.onNodeWithText("Можно обновить").assertExists()
    }

    @Test
    fun home_update_click_downloads_latest_apk_instead_of_cached_apk() {
        val latestApkUrl = "https://example.test/releases/latest.apk"
        appUpdateCoordinator = testAppUpdateCoordinator(
            context = ApplicationProvider.getApplicationContext(),
            prefsName = "app-nav-home-newer-update",
            savedUpdate = SavedAppUpdate(latestVersion = "0.2.0", apkUrl = TEST_APK_URL),
            checkForUpdates = {
                AppUpdateInfo.UpdateAvailable("0.1.0", "0.3.0", latestApkUrl)
            },
        )
        val launcher = RecordingReleaseApkLauncher()
        releaseApkLauncher = launcher
        setContentWithNavGraph()
        composeRule.waitForTag("home-action-update")

        composeRule.onNodeWithTag(
            "home-action-update",
        ).performSemanticsAction(SemanticsActions.OnClick)

        composeRule.waitUntil(timeoutMillis = 5_000) { launcher.launchedUrls.isNotEmpty() }
        assertEquals(listOf(latestApkUrl), launcher.launchedUrls)
    }

    @Test
    fun home_update_click_checks_again_and_clears_stale_offer_when_up_to_date() {
        appUpdateCoordinator = testAppUpdateCoordinator(
            context = ApplicationProvider.getApplicationContext(),
            prefsName = "app-nav-home-stale-update",
            savedUpdate = SavedAppUpdate(latestVersion = "0.2.0", apkUrl = TEST_APK_URL),
        )
        setContentWithNavGraph()
        composeRule.waitForTag("home-action-update")

        composeRule.onNodeWithTag(
            "home-action-update",
        ).performSemanticsAction(SemanticsActions.OnClick)

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("home-action-update").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun settings_playback_quality_persists_and_applies_to_details_via_nav_graph() {
        (fakeAuthRepository as UnitTestFakeAuthRepository).authState =
            AuthState(isAuthenticated = true, session = null)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "app-nav-playback-quality-settings"
        context.deleteSharedPreferences(prefsName)
        val store = PlaybackPreferencesStore(context, prefsName = prefsName)
        playbackPreferencesStore = store
        (fakeRepository as UnitTestFakeRepository).detailsResult =
            DetailsResult.Success(TEST_DETAILS_WITH_MULTIPLE_QUALITIES, false)
        var graphInstance by mutableIntStateOf(0)

        composeRule.setContent {
            LostFilmTheme { key(graphInstance) { AppNavGraph() } }
        }

        composeRule.waitForHomeScreen()
        composeRule.onNodeWithTag(
            "home-action-settings",
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag(
            "settings-section-playback",
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForTag("settings-quality-1080")
        composeRule.onNodeWithTag("settings-quality-1080").assertIsSelected()
        composeRule.onNodeWithTag(
            "settings-quality-720",
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            store.readDefaultQuality() ==
                PlaybackQualityPreference.Q720
        }
        assertEquals(PlaybackQualityPreference.Q720, store.readDefaultQuality())

        composeRule.runOnIdle { graphInstance += 1 }

        composeRule.waitForTag(posterTag(TEST_SUMMARY.detailsUrl))
        composeRule.onNodeWithTag(
            posterTag(TEST_SUMMARY.detailsUrl),
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForText(TEST_DETAILS_WITH_MULTIPLE_QUALITIES.titleRu)
        val clickedTag = composeRule.clickExistingTorrServeButton(
            preferredTag = routeTorrServeTag(TEST_SUMMARY.detailsUrl, 1),
            fallbackTag = legacyTorrServeTag(0),
        )
        assertEquals(routeTorrServeTag(TEST_SUMMARY.detailsUrl, 1), clickedTag)
    }

    @Test
    fun settings_check_for_updates_shows_update_data_and_launches_install_via_nav_graph() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "app-nav-update-settings"
        context.deleteSharedPreferences(prefsName)
        appUpdateRepository = fakeAppUpdateRepository("0.1.0", "0.2.0", TEST_APK_URL)
        val launcher = RecordingReleaseApkLauncher()
        releaseApkLauncher = launcher

        setContentWithNavGraph()

        composeRule.openSettingsSection("settings-section-updates", "Проверить обновления")
        composeRule.onNodeWithTag(
            "settings-action-check-updates",
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(
                "Последняя версия: 0.2.0",
            ).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(
            1,
            composeRule.onAllNodesWithText("Последняя версия: 0.2.0").fetchSemanticsNodes().size,
        )
        composeRule.onNodeWithTag(
            "settings-install-update",
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            launcher.launchedUrls == listOf(TEST_APK_URL)
        }
        assertEquals(listOf(TEST_APK_URL), launcher.launchedUrls)
    }

    @Test
    fun settings_install_failure_shows_user_facing_message_via_nav_graph() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "app-nav-update-failure-settings"
        context.deleteSharedPreferences(prefsName)
        appUpdateRepository = fakeAppUpdateRepository("0.1.0", "0.2.0", TEST_APK_URL)
        val launcher = RecordingReleaseApkLauncher(launchResult = false)
        releaseApkLauncher = launcher

        setContentWithNavGraph()

        composeRule.openSettingsSection("settings-section-updates", "Проверить обновления")
        composeRule.onNodeWithTag(
            "settings-action-check-updates",
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForText("Скачать и установить")
        composeRule.onNodeWithTag(
            "settings-install-update",
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForText("Не удалось открыть обновление.")
        assertEquals(listOf(TEST_APK_URL), launcher.launchedUrls)
    }

    @Test
    fun settings_channelModePersistsAndRestoresThroughNavGraph() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "app-nav-tv-channel-settings"
        context.deleteSharedPreferences(prefsName)
        val store = PlaybackPreferencesStore(context, prefsName = prefsName)
        playbackPreferencesStore = store
        var graphInstance by mutableIntStateOf(0)

        composeRule.setContent {
            LostFilmTheme { key(graphInstance) { AppNavGraph() } }
        }

        composeRule.waitForHomeScreen()
        composeRule.onNodeWithTag(
            "home-action-settings",
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag(
            "settings-section-interface",
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag(
            "settings-channel-picker",
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForTag("settings-tv-channel-unwatched")
        composeRule.onNodeWithTag(
            "settings-tv-channel-unwatched",
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            store.readAndroidTvChannelMode() ==
                AndroidTvChannelMode.UNWATCHED
        }
        assertEquals(AndroidTvChannelMode.UNWATCHED, store.readAndroidTvChannelMode())

        composeRule.runOnIdle { graphInstance += 1 }

        composeRule.waitForHomeScreen()
        composeRule.onNodeWithTag(
            "home-action-settings",
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag(
            "settings-section-interface",
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag(
            "settings-channel-picker",
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForTag("settings-tv-channel-unwatched")
        composeRule.onNodeWithTag("settings-tv-channel-unwatched").assertIsSelected()
    }
}

// ── Утилиты ──────────────────────────────────────────────────────────────────

private fun ComposeContentTestRule.waitForTag(tag: String) {
    waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
}

private fun ComposeContentTestRule.waitForText(text: String) {
    waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
}

private fun ComposeContentTestRule.waitForHomeScreen() {
    waitForTag("home-action-settings")
}

private fun ComposeContentTestRule.openSettingsSection(sectionTag: String, readyText: String) {
    waitForHomeScreen()
    onNodeWithTag("home-action-settings").performSemanticsAction(SemanticsActions.OnClick)
    onNodeWithTag(sectionTag).performSemanticsAction(SemanticsActions.OnClick)
    waitForText(readyText)
}

private fun ComposeContentTestRule.clickExistingTorrServeButton(
    preferredTag: String,
    fallbackTag: String,
): String {
    waitUntil(timeoutMillis = 5_000) {
        onAllNodesWithTag(preferredTag).fetchSemanticsNodes().isNotEmpty() ||
            onAllNodesWithTag(fallbackTag).fetchSemanticsNodes().isNotEmpty()
    }
    val tag = if (onAllNodesWithTag(
            preferredTag,
        ).fetchSemanticsNodes().isNotEmpty()
    ) {
        preferredTag
    } else {
        fallbackTag
    }
    onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    return tag
}

private fun routeTorrServeTag(detailsUrl: String, index: Int) =
    "torrent-torrserve-$detailsUrl-$index"
private fun legacyTorrServeTag(index: Int) = "torrent-torrserve-torrent-row-$index"

// ── Фейки ─────────────────────────────────────────────────────────────────

private class FakeAuthRepository : AuthRepositoryContract {
    override suspend fun getAuthState() = AuthState()
    override fun observeAuthState(): Flow<AuthState> = flowOf(AuthState())
    override suspend fun logout() = Unit
}

private class RecordingReleaseApkLauncher(private val launchResult: Boolean = true) :
    ReleaseApkLauncher(
        appContext = ApplicationProvider.getApplicationContext(),
        httpClient = OkHttpClient(),
    ) {
    val launchedUrls = CopyOnWriteArrayList<String>()
    override suspend fun launch(
        apkUrl: String,
        onDownloadingChange: (Boolean) -> Unit,
        onDownloadProgress: (Int) -> Unit,
    ): ApkLaunchResult {
        launchedUrls.add(apkUrl)
        return if (launchResult) ApkLaunchResult.OPENED else ApkLaunchResult.FAILED
    }
}

private fun defaultTestAppUpdateCoordinator(): AppUpdateCoordinator {
    val context = ApplicationProvider.getApplicationContext<Context>()
    return AppUpdateCoordinator(
        installedVersion = "0.1.0",
        store = AppUpdateAvailabilityStore(context, prefsName = "app-nav-default-update"),
        checkForUpdates = { AppUpdateInfo.UpToDate(installedVersion = "0.1.0") },
    )
}

private fun testAppUpdateCoordinator(
    context: Context,
    prefsName: String,
    savedUpdate: SavedAppUpdate?,
    checkForUpdates: suspend () -> AppUpdateInfo = {
        AppUpdateInfo.UpToDate(installedVersion = "0.1.0")
    },
): AppUpdateCoordinator {
    context.deleteSharedPreferences(prefsName)
    val store = AppUpdateAvailabilityStore(context, prefsName = prefsName)
    if (savedUpdate != null) store.writeSavedUpdate(savedUpdate)
    return AppUpdateCoordinator(
        installedVersion = "0.1.0",
        store = store,
        checkForUpdates = checkForUpdates,
    )
}

private fun fakeAppUpdateRepository(
    installedVersion: String,
    latestVersion: String,
    apkUrl: String,
): AppUpdateRepository = AppUpdateRepository(
    strings = AppStrings(ApplicationProvider.getApplicationContext()),
    installedVersion = installedVersion,
    releaseClient = object : GitHubReleaseClient(OkHttpClient()) {
        override suspend fun fetchLatestRelease() =
            GitHubRelease(version = latestVersion, apkUrl = apkUrl)
    },
)

private fun unavailableTorrServeActionHandler(): TorrServeActionHandler = TorrServeActionHandler(
    builder = object : TorrServeSourceBuilder {
        override fun build(rawUrl: String) = rawUrl
    },
    probe = object : TorrServeAvailabilityChecker {
        override suspend fun isAvailable(): Boolean {
            torrServeOpenCalls.incrementAndGet()
            return false
        }
    },
    launcher = object : TorrServeUrlLauncher {
        override suspend fun launch(
            context: Context,
            torrServeUrl: String,
            title: String,
            poster: String,
        ): Boolean = false
    },
)

private fun testHomeChannelSyncManager(): HomeChannelSyncManager = HomeChannelSyncManager(
    programSource = object : HomeChannelProgramSource {
        override suspend fun loadPrograms(mode: AndroidTvChannelMode, limit: Int) = listOf(
            HomeChannelProgram(
                detailsUrl = TEST_SUMMARY.detailsUrl,
                title = TEST_SUMMARY.titleRu,
                description = TEST_SUMMARY.episodeTitleRu.orEmpty(),
                posterUrl = TEST_SUMMARY.posterUrl,
                internalProviderId = TEST_SUMMARY.detailsUrl,
            ),
        )
    },
    preferences = object : HomeChannelPreferences {
        private var storedChannelId: Long? = null
        override suspend fun readMode() = AndroidTvChannelMode.ALL_NEW
        override suspend fun readChannelId() = storedChannelId
        override suspend fun writeChannelId(channelId: Long) {
            storedChannelId = channelId
        }
        override suspend fun clearChannelId() {
            storedChannelId = null
        }
    },
    publisher = object : HomeChannelPublisher {
        override suspend fun reconcile(
            mode: AndroidTvChannelMode,
            existingChannelId: Long?,
            programs: List<HomeChannelProgram>,
        ) = HomeChannelPublisherResult(channelId = existingChannelId ?: 1L)
        override suspend fun deleteChannel(channelId: Long) = Unit
    },
)

private fun countingHomeChannelSyncManager(syncCalls: AtomicInteger): HomeChannelSyncManager =
    HomeChannelSyncManager(
        programSource = object : HomeChannelProgramSource {
            override suspend fun loadPrograms(mode: AndroidTvChannelMode, limit: Int) = listOf(
                HomeChannelProgram(
                    detailsUrl = TEST_SUMMARY.detailsUrl,
                    title = TEST_SUMMARY.titleRu,
                    description = TEST_SUMMARY.episodeTitleRu.orEmpty(),
                    posterUrl = TEST_SUMMARY.posterUrl,
                    internalProviderId = TEST_SUMMARY.detailsUrl,
                ),
            )
        },
        preferences = object : HomeChannelPreferences {
            private var storedChannelId: Long? = null
            override suspend fun readMode() = AndroidTvChannelMode.ALL_NEW
            override suspend fun readChannelId() = storedChannelId
            override suspend fun writeChannelId(channelId: Long) {
                storedChannelId = channelId
            }
            override suspend fun clearChannelId() {
                storedChannelId = null
            }
        },
        publisher = object : HomeChannelPublisher {
            override suspend fun reconcile(
                mode: AndroidTvChannelMode,
                existingChannelId: Long?,
                programs: List<HomeChannelProgram>,
            ): HomeChannelPublisherResult {
                syncCalls.incrementAndGet()
                return HomeChannelPublisherResult(channelId = existingChannelId ?: 1L)
            }

            override suspend fun deleteChannel(channelId: Long) = Unit
        },
    )

private fun testHomeChannelBackgroundScheduler(): HomeChannelBackgroundScheduler =
    HomeChannelBackgroundScheduler(
        readMode = { AndroidTvChannelMode.ALL_NEW },
        workManager = mock(androidx.work.WorkManager::class.java),
    )

private fun testAppUpdateBackgroundScheduler(): QuietAppUpdateBackgroundScheduler =
    QuietAppUpdateBackgroundScheduler(
        readMode = { UpdateCheckMode.QUIET_CHECK },
        workManager = mock(androidx.work.WorkManager::class.java),
    )

private fun testSeriesGuide(selectedEpisodeUrl: String): SeriesGuide = SeriesGuide(
    seriesTitleRu = "Третий лишний",
    posterUrl = "https://www.lostfilm.today/Static/Images/810/Posters/image.jpg",
    selectedEpisodeDetailsUrl = selectedEpisodeUrl,
    seasons = listOf(
        SeriesGuideSeason(
            seasonNumber = 2,
            episodes = listOf(
                SeriesGuideEpisode(
                    detailsUrl = TEST_SUMMARY.detailsUrl,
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

// ── Тестовые константы ────────────────────────────────────────────────────

private const val TEST_TORRENT_LABEL = "1080p"
private const val TEST_TORRENT_URL = "https://example.com/file.torrent"
private const val TEST_APK_URL = "https://example.test/releases/lostfilm-tv.apk"
private val torrServeOpenCalls = AtomicInteger(0)

private val TEST_SUMMARY = ReleaseSummary(
    id = "https://example.com/series/app-nav-graph/season_1/episode_1/",
    kind = ReleaseKind.SERIES,
    titleRu = "Smoke Series",
    episodeTitleRu = "Pilot",
    seasonNumber = 1,
    episodeNumber = 1,
    releaseDateRu = "14.03.2026",
    posterUrl = "https://example.com/posters/smoke-series.jpg",
    detailsUrl = "https://example.com/series/app-nav-graph/season_1/episode_1/",
    pageNumber = 1,
    positionInPage = 0,
    fetchedAt = 0L,
)

private val TEST_DETAILS = ReleaseDetails(
    detailsUrl = TEST_SUMMARY.detailsUrl,
    kind = ReleaseKind.SERIES,
    titleRu = "Smoke Series Details",
    seasonNumber = 1,
    episodeNumber = 1,
    releaseDateRu = "14 марта 2026",
    posterUrl = "https://example.com/posters/smoke-series-details.jpg",
    fetchedAt = 0L,
    torrentLinks = listOf(TorrentLink(label = TEST_TORRENT_LABEL, url = TEST_TORRENT_URL)),
)

private val TEST_DETAILS_WITH_MULTIPLE_QUALITIES = TEST_DETAILS.copy(
    titleRu = "Smoke Series Details Multi",
    torrentLinks = listOf(
        TorrentLink(label = "1080p", url = "https://example.com/file-1080.torrent"),
        TorrentLink(label = "720p", url = "https://example.com/file-720.torrent"),
    ),
)
