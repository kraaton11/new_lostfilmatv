package com.kraat.lostfilmnewtv.ui.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.work.Operation
import androidx.work.WorkManager
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.data.mirror.LostFilmMirrorChecker
import com.kraat.lostfilmnewtv.data.repository.AppCacheCleaner
import com.kraat.lostfilmnewtv.data.security.testKeystoreCipher
import com.kraat.lostfilmnewtv.data.settings.PhoneAddressServer
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesDataStore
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
import com.kraat.lostfilmnewtv.ui.home.HomeFeedMode
import com.kraat.lostfilmnewtv.ui.theme.ThemeController
import com.kraat.lostfilmnewtv.updates.ApkLaunchResult
import com.kraat.lostfilmnewtv.updates.AppUpdateAvailabilityStore
import com.kraat.lostfilmnewtv.updates.AppUpdateBackgroundScheduler
import com.kraat.lostfilmnewtv.updates.AppUpdateCoordinator
import com.kraat.lostfilmnewtv.updates.AppUpdateInfo
import com.kraat.lostfilmnewtv.updates.AppUpdateRefreshResult
import com.kraat.lostfilmnewtv.updates.ReleaseApkLauncher
import com.kraat.lostfilmnewtv.updates.SavedAppUpdate
import com.kraat.lostfilmnewtv.updates.UpdateCheckMode
import java.io.IOException
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class SettingsViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Test
    fun clearCacheReportsCompletionAndIgnoresRepeatedClicks() = runTest(dispatcher) {
        val cacheCleaner = mock(AppCacheCleaner::class.java)
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
            cacheCleaner = cacheCleaner,
        )
        viewModel.clearCache()
        viewModel.clearCache()
        assertEquals(CacheClearState.CLEARING, viewModel.uiState.value.cacheClearState)
        advanceUntilIdle()
        verify(cacheCleaner).clear()
        assertEquals(CacheClearState.CLEARED, viewModel.uiState.value.cacheClearState)
    }

    @Test
    fun manualMode_onScreenShown_doesNotRefreshButStillShowsSavedUpdate() = runTest(dispatcher) {
        val savedUpdateState = MutableStateFlow<SavedAppUpdate?>(
            SavedAppUpdate(
                latestVersion = "1.1.0",
                apkUrl = "https://example.test/app-1.1.0.apk",
            ),
        )
        val refresher = FakeUpdateRefresher()
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            savedUpdateState = savedUpdateState,
            refreshSavedUpdateState = refresher::invoke,
            ioDispatcher = dispatcher,
        )

        advanceUntilIdle()
        viewModel.onScreenShown()
        advanceUntilIdle()

        assertEquals(0, refresher.callCount)
        assertEquals(savedUpdateState.value, viewModel.uiState.value.savedAppUpdate)
        assertEquals("https://example.test/app-1.1.0.apk", viewModel.uiState.value.installUrl)
    }

    @Test
    fun quietMode_onScreenShown_runsAutoCheck() = runTest(dispatcher) {
        val refresher = FakeUpdateRefresher().apply {
            enqueue(AppUpdateRefreshResult.UpToDate(installedVersion = "1.0.0"))
        }
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.QUIET_CHECK,
            savedUpdateState = MutableStateFlow(null),
            refreshSavedUpdateState = refresher::invoke,
            ioDispatcher = dispatcher,
        )

        viewModel.onScreenShown()
        advanceUntilIdle()

        assertEquals(1, refresher.callCount)
        assertEquals("1.0.0", viewModel.uiState.value.installedVersionText)
        assertEquals("1.0.0", viewModel.uiState.value.latestVersionText)
        assertEquals("Установлена последняя версия", viewModel.uiState.value.statusText)
    }

    @Test
    fun installIgnoresRepeatedClicksAndChecksUntilInstallerOpens() = runTest(dispatcher) {
        val refresher = FakeUpdateRefresher()
        val pending = refresher.enqueueDeferred()
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = refresher::invoke,
            ioDispatcher = dispatcher,
        )

        viewModel.installUpdate()
        advanceUntilIdle()
        viewModel.installUpdate()
        viewModel.onCheckForUpdatesClick()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isCheckingForUpdates)
        assertEquals(1, refresher.callCount)

        pending.complete(
            AppUpdateRefreshResult.UpdateSaved(
                SavedAppUpdate("1.1.0", "https://example.test/app.apk"),
            ),
        )
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertEquals("Открыт установщик обновления", state.statusText)
        assertEquals(false, state.updateFailed)
        assertFalse(state.isCheckingForUpdates)
        assertFalse(state.isDownloadingUpdate)
        assertEquals(null, state.installDownloadProgress)
    }

    @Test
    fun onCheckForUpdatesClick_emitsUpdateAvailableState() = runTest(dispatcher) {
        val refresher = FakeUpdateRefresher().apply {
            enqueue(
                AppUpdateRefreshResult.UpdateSaved(
                    savedUpdate = SavedAppUpdate(
                        latestVersion = "1.1.0",
                        apkUrl = "https://example.test/app-1.1.0.apk",
                    ),
                ),
            )
        }
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            savedUpdateState = MutableStateFlow(null),
            refreshSavedUpdateState = refresher::invoke,
            ioDispatcher = dispatcher,
        )

        viewModel.onCheckForUpdatesClick()
        advanceUntilIdle()

        assertEquals(1, refresher.callCount)
        assertEquals("1.1.0", viewModel.uiState.value.latestVersionText)
        assertEquals("Доступно обновление", viewModel.uiState.value.statusText)
        assertEquals("https://example.test/app-1.1.0.apk", viewModel.uiState.value.installUrl)
    }

    @Test
    fun onCheckForUpdatesClick_showsLoadingState_andKeepsSavedInstallActionWhenAlreadyPresent() =
        runTest(dispatcher) {
            val savedUpdate = SavedAppUpdate(
                latestVersion = "1.1.0",
                apkUrl = "https://example.test/app-1.1.0.apk",
            )
            val refresher = FakeUpdateRefresher()
            refresher.enqueueDeferred()
            val viewModel = createViewModel(
                installedVersion = "1.0.0",
                initialPlaybackQuality = PlaybackQualityPreference.Q1080,
                initialUpdateMode = UpdateCheckMode.MANUAL,
                savedUpdateState = MutableStateFlow(savedUpdate),
                refreshSavedUpdateState = refresher::invoke,
                ioDispatcher = dispatcher,
            )

            advanceUntilIdle()
            viewModel.onCheckForUpdatesClick()
            runCurrent()

            assertEquals(1, refresher.callCount)
            assertEquals("Проверяем обновления...", viewModel.uiState.value.statusText)
            assertEquals(true, viewModel.uiState.value.isCheckingForUpdates)
            assertEquals(savedUpdate, viewModel.uiState.value.savedAppUpdate)
            assertEquals(savedUpdate.apkUrl, viewModel.uiState.value.installUrl)
        }

    @Test
    fun onUpdateModeSelected_persistsMode_triggersRefreshWhenQuiet_andSyncsBackgroundSchedule() =
        runTest(dispatcher) {
            val persistedModes = mutableListOf<UpdateCheckMode>()
            var scheduleCalls = 0
            val refresher = FakeUpdateRefresher().apply {
                enqueue(AppUpdateRefreshResult.UpToDate(installedVersion = "1.0.0"))
            }
            val viewModel = createViewModel(
                installedVersion = "1.0.0",
                initialPlaybackQuality = PlaybackQualityPreference.Q1080,
                initialUpdateMode = UpdateCheckMode.MANUAL,
                persistUpdateMode = { persistedModes += it },
                savedUpdateState = MutableStateFlow(null),
                refreshSavedUpdateState = refresher::invoke,
                syncAppUpdateBackgroundSchedule = { scheduleCalls += 1 },
                ioDispatcher = dispatcher,
            )

            viewModel.onUpdateModeSelected(UpdateCheckMode.QUIET_CHECK)
            awaitStoreCondition { lastAppUpdateScheduleCallCount >= 1 && refresher.callCount >= 1 }

            assertEquals(
                UpdateCheckMode.QUIET_CHECK,
                checkNotNull(lastSettingsPreferencesStore).readUpdateCheckMode(),
            )
            assertEquals(UpdateCheckMode.QUIET_CHECK, viewModel.uiState.value.updateMode)
            assertEquals(1, refresher.callCount)
            assertEquals(1, lastAppUpdateScheduleCallCount)
        }

    @Test
    fun onUpdateModeSelected_sameMode_doesNotPersistAgainTriggerRefreshOrReschedule() =
        runTest(dispatcher) {
            val persistedModes = mutableListOf<UpdateCheckMode>()
            var scheduleCalls = 0
            val refresher = FakeUpdateRefresher()
            val viewModel = createViewModel(
                installedVersion = "1.0.0",
                initialPlaybackQuality = PlaybackQualityPreference.Q1080,
                initialUpdateMode = UpdateCheckMode.QUIET_CHECK,
                persistUpdateMode = { persistedModes += it },
                savedUpdateState = MutableStateFlow(null),
                refreshSavedUpdateState = refresher::invoke,
                syncAppUpdateBackgroundSchedule = { scheduleCalls += 1 },
                ioDispatcher = dispatcher,
            )

            viewModel.onUpdateModeSelected(UpdateCheckMode.QUIET_CHECK)
            advanceUntilIdle()

            assertEquals(
                UpdateCheckMode.QUIET_CHECK,
                checkNotNull(lastSettingsPreferencesStore).readUpdateCheckMode(),
            )
            assertEquals(0, refresher.callCount)
            assertEquals(0, lastAppUpdateScheduleCallCount)
            assertEquals(UpdateCheckMode.QUIET_CHECK, viewModel.uiState.value.updateMode)
        }

    @Test
    fun onUpdateModeSelected_switchingBackToManual_persistsAndReschedulesWithoutRefresh() =
        runTest(dispatcher) {
            val persistedModes = mutableListOf<UpdateCheckMode>()
            var scheduleCalls = 0
            val refresher = FakeUpdateRefresher()
            val viewModel = createViewModel(
                installedVersion = "1.0.0",
                initialPlaybackQuality = PlaybackQualityPreference.Q1080,
                initialUpdateMode = UpdateCheckMode.QUIET_CHECK,
                persistUpdateMode = { persistedModes += it },
                savedUpdateState = MutableStateFlow(null),
                refreshSavedUpdateState = refresher::invoke,
                syncAppUpdateBackgroundSchedule = { scheduleCalls += 1 },
                ioDispatcher = dispatcher,
            )

            viewModel.onUpdateModeSelected(UpdateCheckMode.MANUAL)
            awaitStoreCondition { lastAppUpdateScheduleCallCount >= 2 }

            assertEquals(
                UpdateCheckMode.MANUAL,
                checkNotNull(lastSettingsPreferencesStore).readUpdateCheckMode(),
            )
            assertEquals(UpdateCheckMode.MANUAL, viewModel.uiState.value.updateMode)
            assertEquals(0, refresher.callCount)
            assertEquals(2, lastAppUpdateScheduleCallCount)
        }

    @Test
    fun refreshError_keepsExistingInstallUrl_whenSavedUpdateWasAlreadyPresent() =
        runTest(dispatcher) {
            val savedUpdate = SavedAppUpdate(
                latestVersion = "1.1.0",
                apkUrl = "https://example.test/app-1.1.0.apk",
            )
            val refresher = FakeUpdateRefresher().apply {
                enqueue(
                    AppUpdateRefreshResult.FailedKeptPrevious(
                        installedVersion = "1.0.0",
                        message = "Не удалось проверить обновления.",
                    ),
                )
            }
            val viewModel = createViewModel(
                installedVersion = "1.0.0",
                initialPlaybackQuality = PlaybackQualityPreference.Q1080,
                initialUpdateMode = UpdateCheckMode.MANUAL,
                savedUpdateState = MutableStateFlow(savedUpdate),
                refreshSavedUpdateState = refresher::invoke,
                ioDispatcher = dispatcher,
            )

            advanceUntilIdle()
            viewModel.onCheckForUpdatesClick()
            advanceUntilIdle()

            assertEquals("Не удалось проверить обновления.", viewModel.uiState.value.statusText)
            assertEquals(savedUpdate, viewModel.uiState.value.savedAppUpdate)
            assertEquals(savedUpdate.apkUrl, viewModel.uiState.value.installUrl)
        }

    @Test
    fun onHomeFavoritesRailVisibilitySelected_persistsState_andNotifiesCaller() =
        runTest(dispatcher) {
            val viewModel = createViewModel(
                installedVersion = "1.0.0",
                initialPlaybackQuality = PlaybackQualityPreference.Q1080,
                initialUpdateMode = UpdateCheckMode.MANUAL,
                initialHomeFavoritesRailEnabled = false,
                savedUpdateState = MutableStateFlow(null),
                refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
                ioDispatcher = dispatcher,
            )
            val event =
                async(start = CoroutineStart.UNDISPATCHED) {
                    viewModel.railVisibilityEvents.first()
                }

            viewModel.onHomeFavoritesRailVisibilitySelected(true)
            advanceUntilIdle()

            assertEquals(
                true,
                checkNotNull(lastSettingsPreferencesStore).readHomeFavoritesRailEnabled(),
            )
            assertEquals(true, event.await())
            assertEquals(true, viewModel.uiState.value.isHomeFavoritesRailEnabled)
        }

    @Test
    fun toggleTorrentHistoryUpdatesStateAndStorage() = runTest(dispatcher) {
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            savedUpdateState = MutableStateFlow(null),
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
        )
        val store = checkNotNull(lastSettingsPreferencesStore)
        assertEquals(true, viewModel.uiState.value.saveTorrents)
        viewModel.onToggleSaveTorrents()
        awaitStoreCondition { !store.readSaveTorrents() }
        assertEquals(false, viewModel.uiState.value.saveTorrents)
        viewModel.onToggleSaveTorrents()
        awaitStoreCondition { store.readSaveTorrents() }
        assertEquals(true, viewModel.uiState.value.saveTorrents)
    }

    @Test
    fun menuAutoHidePersistsIndependentlyOfLabels() = runTest(dispatcher) {
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            savedUpdateState = MutableStateFlow(null),
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
        )
        val store = checkNotNull(lastSettingsPreferencesStore)
        assertEquals(false, viewModel.uiState.value.isHomeMenuAutoHideEnabled)
        viewModel.onToggleHomeMenuAutoHide()
        awaitStoreCondition { store.readHomeMenuAutoHideEnabled() }
        assertEquals(true, viewModel.uiState.value.isHomeMenuAutoHideEnabled)
        assertEquals(true, store.readHomeMenuLabelsEnabled())
        viewModel.onHomeMenuLabelsVisibilitySelected(false)
        awaitStoreCondition { !store.readHomeMenuLabelsEnabled() }
        assertEquals(true, store.readHomeMenuAutoHideEnabled())
        viewModel.onToggleHomeMenuAutoHide()
        awaitStoreCondition { !store.readHomeMenuAutoHideEnabled() }
        assertEquals(false, store.readHomeMenuLabelsEnabled())
    }

    @Test
    fun onHomeModeVisibilitySelected_persistsState_andNotifiesCaller() = runTest(dispatcher) {
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            savedUpdateState = MutableStateFlow(null),
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
        )
        val events = mutableListOf<Pair<HomeFeedMode, Boolean>>()
        val eventJob = launch(start = CoroutineStart.UNDISPATCHED) {
            viewModel.homeModeVisibilityEvents.collect { events += it }
        }

        viewModel.onHomeMoviesVisibilitySelected(false)
        viewModel.onHomeSeriesVisibilitySelected(false)
        awaitStoreCondition {
            !checkNotNull(lastSettingsPreferencesStore).readHomeMoviesEnabled() &&
                !checkNotNull(lastSettingsPreferencesStore).readHomeSeriesEnabled()
        }

        assertEquals(false, checkNotNull(lastSettingsPreferencesStore).readHomeMoviesEnabled())
        assertEquals(false, checkNotNull(lastSettingsPreferencesStore).readHomeSeriesEnabled())
        assertEquals(false, viewModel.uiState.value.isHomeMoviesEnabled)
        assertEquals(false, viewModel.uiState.value.isHomeSeriesEnabled)
        assertEquals(
            listOf(
                HomeFeedMode.Movies to false,
                HomeFeedMode.Series to false,
            ),
            events,
        )

        eventJob.cancel()
    }

    @Test
    fun overlappingRefreshes_doNotLetOlderResultOverwriteLatestState() = runTest(dispatcher) {
        val refresher = FakeUpdateRefresher()
        val firstResult = refresher.enqueueDeferred()
        val secondResult = refresher.enqueueDeferred()
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            savedUpdateState = MutableStateFlow(null),
            refreshSavedUpdateState = refresher::invoke,
            ioDispatcher = dispatcher,
        )

        viewModel.onCheckForUpdatesClick()
        runCurrent()

        ShadowSystemClock.advanceBy(Duration.ofMillis(999))
        viewModel.onCheckForUpdatesClick()
        runCurrent()
        assertEquals(1, refresher.callCount)

        ShadowSystemClock.advanceBy(Duration.ofMillis(1))
        viewModel.onCheckForUpdatesClick()
        runCurrent()

        secondResult.complete(
            AppUpdateRefreshResult.UpdateSaved(
                savedUpdate = SavedAppUpdate(
                    latestVersion = "1.2.0",
                    apkUrl = "https://example.test/app-1.2.0.apk",
                ),
            ),
        )
        advanceUntilIdle()

        firstResult.complete(
            AppUpdateRefreshResult.FailedEmpty(
                installedVersion = "1.0.0",
                message = "stale result",
            ),
        )
        advanceUntilIdle()

        assertEquals(2, refresher.callCount)
        assertEquals("1.2.0", viewModel.uiState.value.latestVersionText)
        assertEquals("Доступно обновление", viewModel.uiState.value.statusText)
        assertEquals("https://example.test/app-1.2.0.apk", viewModel.uiState.value.installUrl)
    }

    @Test
    fun onChannelModeSelected_activeMode_persistsSyncsAndSchedules() = runTest(dispatcher) {
        val persistedModes = mutableListOf<AndroidTvChannelMode>()
        var syncCalls = 0
        var scheduleCalls = 0
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            initialChannelMode = AndroidTvChannelMode.ALL_NEW,
            persistChannelMode = { persistedModes += it },
            savedUpdateState = MutableStateFlow(null),
            refreshSavedUpdateState = {
                AppUpdateRefreshResult.UpToDate(installedVersion = "1.0.0")
            },
            syncAndroidTvChannelBackgroundSchedule = { scheduleCalls += 1 },
            syncAndroidTvChannel = { syncCalls += 1 },
            ioDispatcher = dispatcher,
        )

        viewModel.onChannelModeSelected(AndroidTvChannelMode.UNWATCHED)
        awaitStoreCondition {
            lastHomeChannelScheduleCallCount >= 1 &&
                lastHomeChannelSyncCallCount >= 1
        }

        assertEquals(
            AndroidTvChannelMode.UNWATCHED,
            checkNotNull(lastSettingsPreferencesStore).readAndroidTvChannelMode(),
        )
        assertEquals(AndroidTvChannelMode.UNWATCHED, viewModel.uiState.value.channelMode)
        assertEquals(1, lastHomeChannelScheduleCallCount)
        assertEquals(1, lastHomeChannelSyncCallCount)
    }

    @Test
    fun onChannelModeSelected_disabledMode_persistsSyncsAndCancelsSchedule() = runTest(dispatcher) {
        val persistedModes = mutableListOf<AndroidTvChannelMode>()
        var syncCalls = 0
        var scheduleCalls = 0
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            initialChannelMode = AndroidTvChannelMode.ALL_NEW,
            persistChannelMode = { persistedModes += it },
            savedUpdateState = MutableStateFlow(null),
            refreshSavedUpdateState = {
                AppUpdateRefreshResult.UpToDate(installedVersion = "1.0.0")
            },
            syncAndroidTvChannelBackgroundSchedule = { scheduleCalls += 1 },
            syncAndroidTvChannel = { syncCalls += 1 },
            ioDispatcher = dispatcher,
        )

        viewModel.onChannelModeSelected(AndroidTvChannelMode.DISABLED)
        awaitStoreCondition {
            lastHomeChannelScheduleCallCount >= 1 &&
                lastHomeChannelSyncCallCount >= 1
        }

        assertEquals(
            AndroidTvChannelMode.DISABLED,
            checkNotNull(lastSettingsPreferencesStore).readAndroidTvChannelMode(),
        )
        assertEquals(AndroidTvChannelMode.DISABLED, viewModel.uiState.value.channelMode)
        assertEquals(1, lastHomeChannelScheduleCallCount)
        assertEquals(1, lastHomeChannelSyncCallCount)
    }

    @Test
    fun onChannelModeSelected_sameMode_doesNotPersistSyncOrScheduleAgain() = runTest(dispatcher) {
        val persistedModes = mutableListOf<AndroidTvChannelMode>()
        var syncCalls = 0
        var scheduleCalls = 0
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            initialChannelMode = AndroidTvChannelMode.DISABLED,
            persistChannelMode = { persistedModes += it },
            savedUpdateState = MutableStateFlow(null),
            refreshSavedUpdateState = {
                AppUpdateRefreshResult.UpToDate(installedVersion = "1.0.0")
            },
            syncAndroidTvChannelBackgroundSchedule = { scheduleCalls += 1 },
            syncAndroidTvChannel = { syncCalls += 1 },
            ioDispatcher = dispatcher,
        )

        viewModel.onChannelModeSelected(AndroidTvChannelMode.DISABLED)
        advanceUntilIdle()

        assertEquals(
            AndroidTvChannelMode.DISABLED,
            checkNotNull(lastSettingsPreferencesStore).readAndroidTvChannelMode(),
        )
        assertEquals(AndroidTvChannelMode.DISABLED, viewModel.uiState.value.channelMode)
        assertEquals(0, lastHomeChannelScheduleCallCount)
        assertEquals(0, lastHomeChannelSyncCallCount)
    }

    @Test
    fun onPlaybackQualitySelected_persistsQualityAndUpdatesState() = runTest(dispatcher) {
        val persistedQualities = mutableListOf<PlaybackQualityPreference>()
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            persistPlaybackQuality = { persistedQualities += it },
            savedUpdateState = MutableStateFlow(null),
            refreshSavedUpdateState = {
                AppUpdateRefreshResult.UpToDate(installedVersion = "1.0.0")
            },
            ioDispatcher = dispatcher,
        )

        viewModel.onPlaybackQualitySelected(PlaybackQualityPreference.Q720)
        advanceUntilIdle()

        assertEquals(
            PlaybackQualityPreference.Q720,
            checkNotNull(lastSettingsPreferencesStore).readDefaultQuality(),
        )
        assertEquals(PlaybackQualityPreference.Q720, viewModel.uiState.value.playbackQuality)
    }

    @Test
    fun onInstallUpdateFailed_showsUserFacingErrorMessage() = runTest(dispatcher) {
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            savedUpdateState = MutableStateFlow(null),
            refreshSavedUpdateState = {
                AppUpdateRefreshResult.UpToDate(installedVersion = "1.0.0")
            },
            ioDispatcher = dispatcher,
        )

        viewModel.onInstallUpdateFailed()

        assertEquals("Не удалось открыть обновление.", viewModel.uiState.value.statusText)
        assertEquals(true, viewModel.uiState.value.updateFailed)
    }

    @Test
    fun phoneAddressChangesOnlyDraftUntilSave() = runTest(dispatcher) {
        checkPhoneAddress("nas.local:8090", "http://nas.local:8090", warn = false)
    }

    @Test
    fun phoneAddressWarnsBeforeSavingExternalHttp() = runTest(dispatcher) {
        checkPhoneAddress("http://example.org:8090", "http://example.org:8090", warn = true)
    }

    private suspend fun TestScope.checkPhoneAddress(
        input: String,
        expected: String,
        warn: Boolean,
    ) {
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
            phoneAddressServer = phoneServer { "127.0.0.1" },
        )
        val store = checkNotNull(lastSettingsPreferencesStore)
        val original = store.readTorrServeBaseUrl()
        viewModel.onTorrServeLoginChanged("viewer")
        viewModel.startPhoneAddressInput()
        runCurrent()

        val session = viewModel.uiState.value.phoneAddressInput as PhoneAddressInput.Waiting
        val url = session.url.toHttpUrl()
        val form = FormBody.Builder().add("t", requireNotNull(url.fragment).removePrefix("t="))
            .add("address", input).build()
        val request = Request.Builder().url(
            requireNotNull(url.resolve("/address")),
        ).post(form).build()
        OkHttpClient().newCall(request).execute().use {
            assertEquals(200, it.code)
            assertEquals(warn, it.body.string().contains("без шифрования"))
        }
        awaitPhoneAddress(viewModel)

        assertEquals(PhoneAddressInput.Received, viewModel.uiState.value.phoneAddressInput)
        assertEquals(expected, viewModel.uiState.value.torrServeBaseUrl)
        assertEquals("viewer", viewModel.uiState.value.torrServeLogin)
        assertEquals(original, store.readTorrServeBaseUrl())

        viewModel.onSaveTorrServeBaseUrlClick()
        advanceUntilIdle()
        assertEquals(expected, store.readTorrServeBaseUrl())
    }

    @Test
    fun phoneMirrorAddressChangesOnlyTheMirrorDraft() = runTest(dispatcher) {
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
            phoneAddressServer = phoneServer { "127.0.0.1" },
        )
        val store = checkNotNull(lastSettingsPreferencesStore)
        val original = store.readLostFilmBaseUrl()
        viewModel.onSectionSelected(SettingsSection.SOURCE)
        viewModel.startPhoneMirrorAddressInput()
        runCurrent()

        val state = viewModel.uiState.value
        assertEquals(SettingsSection.SOURCE, state.phoneAddressSection)
        val url = (state.phoneAddressInput as PhoneAddressInput.Waiting).url.toHttpUrl()
        val client = OkHttpClient()
        client.newCall(Request.Builder().url(url).build()).execute().use {
            org.junit.Assert.assertTrue(it.body!!.string().contains("Адрес зеркала LostFilm"))
        }
        val submitUrl = requireNotNull(url.resolve("/address"))
        fun submit(address: String): Int {
            val form = FormBody.Builder().add("t", requireNotNull(url.fragment).removePrefix("t="))
                .add("address", address).build()
            return client.newCall(
                Request.Builder().url(submitUrl).post(form).build(),
            ).execute().use {
                it.body?.string()
                it.code
            }
        }
        assertEquals(400, submit("http://mirror.example.com"))
        assertEquals(200, submit("mirror.example.com"))
        awaitPhoneAddress(viewModel)

        assertEquals(PhoneAddressInput.Received, viewModel.uiState.value.phoneAddressInput)
        assertEquals("https://mirror.example.com", viewModel.uiState.value.lostFilmHost)
        assertEquals(original, viewModel.uiState.value.appliedLostFilmHost)
        assertEquals(original, store.readLostFilmBaseUrl())
        assertEquals(state.torrServeBaseUrl, viewModel.uiState.value.torrServeBaseUrl)
    }

    @Test
    fun replacingCancellingAndExpiringPhoneInputKeepTheDraft() = runTest(dispatcher) {
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
            phoneAddressServer = phoneServer { "127.0.0.1" },
        )
        viewModel.onTorrServeBaseUrlChanged("previous.local:8090")
        viewModel.startPhoneAddressInput()
        runCurrent()
        val first = (viewModel.uiState.value.phoneAddressInput as PhoneAddressInput.Waiting)
            .url.toHttpUrl()

        viewModel.startPhoneAddressInput()
        runCurrent()
        val second = (viewModel.uiState.value.phoneAddressInput as PhoneAddressInput.Waiting)
            .url.toHttpUrl()
        val http = OkHttpClient()
        val staleForm = FormBody.Builder()
            .add("t", requireNotNull(first.fragment).removePrefix("t="))
            .add("address", "stale.local:8090").build()
        val staleRequest = Request.Builder().url(
            requireNotNull(second.resolve("/address")),
        ).post(staleForm).build()
        http.newCall(staleRequest).execute().use {
            assertEquals(401, it.code)
        }
        viewModel.stopPhoneAddressInput()
        runCurrent()
        assertEquals(PhoneAddressInput.Idle, viewModel.uiState.value.phoneAddressInput)
        org.junit.Assert.assertThrows(java.io.IOException::class.java) {
            http.newCall(Request.Builder().url(second).build()).execute().close()
        }

        viewModel.startPhoneAddressInput()
        runCurrent()
        advanceTimeBy(5 * 60 * 1000L)
        runCurrent()
        assertEquals(
            PhoneAddressInput.Error("Срок действия QR-кода истёк."),
            viewModel.uiState.value.phoneAddressInput,
        )
        assertEquals("previous.local:8090", viewModel.uiState.value.torrServeBaseUrl)
    }

    @Test
    fun phoneAddressShowsErrorWhenLanIsUnavailable() = runTest(dispatcher) {
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
        )
        viewModel.startPhoneAddressInput()
        advanceUntilIdle()
        org.junit.Assert.assertTrue(
            viewModel.uiState.value.phoneAddressInput is PhoneAddressInput.Error,
        )
    }

    @Test
    fun firstLaunchResultUpdatesOpenSettingsUnlessUserIsEditing() = runTest(dispatcher) {
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
        )
        val store = checkNotNull(lastSettingsPreferencesStore)
        val address = "http://192.168.1.10:8090"
        store.saveMatrixAddressIfUnset(address)
        awaitStoreCondition { viewModel.uiState.value.savedServerAddress == address }
        assertEquals(address, viewModel.uiState.value.torrServeBaseUrl)
        assertEquals(false, viewModel.uiState.value.hasUnsavedTorrServeChanges)

        store.resetTorrServeBaseUrl().getOrThrow()
        viewModel.onTorrServeBaseUrlChanged("nas.local")
        val second = "http://192.168.1.22:8090"
        store.saveMatrixAddressIfUnset(second)
        awaitStoreCondition { viewModel.uiState.value.savedServerAddress == second }
        assertEquals(second, viewModel.uiState.value.savedServerAddress)
        assertEquals("nas.local", viewModel.uiState.value.torrServeBaseUrl)
        assertEquals(true, viewModel.uiState.value.hasUnsavedTorrServeChanges)
    }

    @Test
    fun selectingDiscoveredServerOnlyChangesDraftAndDropsOldCredentials() = runTest(dispatcher) {
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
        )
        val original = viewModel.uiState.value.savedServerAddress
        viewModel.onTorrServeLoginChanged("viewer")
        viewModel.onTorrServePasswordChanged("test-password")
        viewModel.onSelectTorrServe("http://10.0.0.5:8090")
        val state = viewModel.uiState.value
        assertEquals("http://10.0.0.5:8090", state.torrServeBaseUrl)
        assertEquals("", state.torrServeLogin)
        assertEquals("", state.torrServePassword)
        assertEquals(true, state.hasUnsavedTorrServeChanges)
        assertEquals(original, checkNotNull(lastSettingsPreferencesStore).readTorrServeBaseUrl())
    }

    @Test
    fun saveTorrServeSettings_checksSavedCredentialsAndShowsConnected() = runTest(dispatcher) {
        val requests = mutableListOf<Triple<String, String, String>>()
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
            torrServeEndpointChecker = object : TorrServeEndpointChecker {
                override suspend fun isClientAvailable(): Boolean = true

                override suspend fun check(
                    baseUrl: String,
                    login: String,
                    password: String,
                ): TorrServeEndpointCheck {
                    requests += Triple(baseUrl, login, password)
                    return TorrServeEndpointCheck(
                        baseUrl,
                        isAppInstalled = false,
                        isEndpointReachable = true,
                    )
                }
            },
        )

        viewModel.onTorrServeBaseUrlChanged("nas.local:8090")
        viewModel.onTorrServeLoginChanged("viewer")
        viewModel.onTorrServePasswordChanged("test-password")
        awaitStoreCondition { viewModel.uiState.value.hasUnsavedTorrServeChanges }
        assertEquals(true, viewModel.uiState.value.hasUnsavedTorrServeChanges)
        viewModel.onSaveTorrServeBaseUrlClick()
        awaitStoreCondition {
            !viewModel.uiState.value.hasUnsavedTorrServeChanges && requests.isNotEmpty()
        }
        assertEquals(false, viewModel.uiState.value.hasUnsavedTorrServeChanges)

        val store = checkNotNull(lastSettingsPreferencesStore)
        assertEquals("http://nas.local:8090", store.readTorrServeBaseUrl())
        assertEquals("viewer", store.readTorrServeLogin())
        assertEquals("test-password", store.readTorrServePassword())
        assertEquals(listOf(Triple("http://nas.local:8090", "viewer", "test-password")), requests)
        assertEquals(true, viewModel.uiState.value.isTorrServeConnected)
        assertEquals("Подключён", viewModel.uiState.value.torrServeStatusText)
        viewModel.onTorrServeLoginChanged("new")
        viewModel.onTorrServePasswordChanged("draft")
        viewModel.onTorrServeBaseUrlChanged("invalid address")
        assertEquals(true, viewModel.uiState.value.hasUnsavedTorrServeChanges)
        viewModel.cancelServerEdits()
        val restored = viewModel.uiState.value
        assertEquals("http://nas.local:8090", restored.torrServeBaseUrl)
        assertEquals("viewer", restored.torrServeLogin)
        assertEquals("test-password", restored.torrServePassword)
        assertEquals(false, restored.hasUnsavedTorrServeChanges)
        assertEquals(false, restored.isTorrServeConnected)

        viewModel.onTorrServeBaseUrlChanged(" nas.local:8090/ ")
        advanceUntilIdle()
        awaitStoreCondition { !viewModel.uiState.value.hasUnsavedTorrServeChanges }
        assertEquals(false, viewModel.uiState.value.hasUnsavedTorrServeChanges)
        viewModel.onTorrServePasswordChanged("changed")
        awaitStoreCondition { viewModel.uiState.value.hasUnsavedTorrServeChanges }
        assertEquals(true, viewModel.uiState.value.hasUnsavedTorrServeChanges)
        viewModel.onTorrServePasswordChanged("test-password")
        awaitStoreCondition { !viewModel.uiState.value.hasUnsavedTorrServeChanges }
        assertEquals(false, viewModel.uiState.value.hasUnsavedTorrServeChanges)
    }

    @Test
    fun checkTorrServe_reportsUnavailableEndpointEvenWhenAppIsInstalled() = runTest(dispatcher) {
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
            torrServeEndpointChecker = object : TorrServeEndpointChecker {
                override suspend fun isClientAvailable(): Boolean = true

                override suspend fun check(
                    baseUrl: String,
                    login: String,
                    password: String,
                ): TorrServeEndpointCheck = TorrServeEndpointCheck(
                    baseUrl,
                    isAppInstalled = true,
                    isEndpointReachable = false,
                )
            },
        )

        viewModel.onCheckTorrServeClick()
        advanceUntilIdle()

        assertEquals(false, viewModel.uiState.value.isTorrServeConnected)
        assertEquals(
            "Сервер по указанному адресу не ответил",
            viewModel.uiState.value.torrServeStatusText,
        )
    }

    @Test
    fun onScreenShown_checksClientWithoutCheckingDefaultTorrServeAddress() = runTest(dispatcher) {
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
        )

        viewModel.onScreenShown()
        advanceUntilIdle()

        assertEquals(true, viewModel.uiState.value.isTorrServeClientAvailable)
        assertEquals(null, viewModel.uiState.value.torrServeStatusText)
        assertEquals(false, viewModel.uiState.value.isCheckingTorrServe)
    }

    @Test
    fun tabsKeepLastChoiceAcrossRecreationAndRevertFailedWrites() = runTest(dispatcher) {
        val backing = ControlledPreferencesDataStore()
        controlledDataStore = backing
        suspend fun create() = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
        )
        val vm = create()
        runCurrent()
        vm.onHomeScheduleVisibilitySelected(false)
        vm.onHomeScheduleVisibilitySelected(true)
        vm.onHomeHistoryVisibilitySelected(false)
        vm.onHomeFiltersVisibilitySelected(false)
        advanceUntilIdle()
        sharedStore = checkNotNull(lastSettingsPreferencesStore)
        controlledDataStore = null
        val restored = create()
        advanceUntilIdle()
        assertEquals(true, restored.uiState.value.isHomeScheduleEnabled)
        assertEquals(false, restored.uiState.value.isHomeHistoryEnabled)
        assertEquals(false, restored.uiState.value.isHomeFiltersEnabled)
        backing.failuresBeforeSuccess = backing.updateDataCalls.get() + 3
        restored.onHomeFiltersVisibilitySelected(true)
        advanceUntilIdle()
        assertEquals(false, restored.uiState.value.isHomeFiltersEnabled)
        assertEquals(true, restored.uiState.value.settingsSaveErrorText != null)
    }

    @Test
    fun recreatedSettings_showsPendingWriteOnceItCompletes() = runTest(dispatcher) {
        val reorderingDispatcher = ReorderingDispatcher(dispatcher)
        val backing = ControlledPreferencesDataStore()
        controlledDataStore = backing
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = reorderingDispatcher,
        )
        runCurrent()
        reorderingDispatcher.deferNextDispatch = true
        viewModel.onPlaybackQualitySelected(PlaybackQualityPreference.Q720)
        viewModel.viewModelScope.cancel()
        sharedStore = checkNotNull(lastSettingsPreferencesStore)
        controlledDataStore = null
        val recreated = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
        )
        runCurrent()
        reorderingDispatcher.releaseDeferred()
        advanceUntilIdle()

        assertEquals(PlaybackQualityPreference.Q720, recreated.uiState.value.playbackQuality)
    }

    @Test
    fun recreatedSettings_olderPendingWriteCannotOverwriteNewSelection() = runTest(dispatcher) {
        val reorderingDispatcher = ReorderingDispatcher(dispatcher)
        val backing = ControlledPreferencesDataStore()
        controlledDataStore = backing
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = reorderingDispatcher,
        )
        runCurrent()
        reorderingDispatcher.deferNextDispatch = true
        viewModel.onPlaybackQualitySelected(PlaybackQualityPreference.Q720)
        viewModel.viewModelScope.cancel()
        sharedStore = checkNotNull(lastSettingsPreferencesStore)
        controlledDataStore = null
        val recreated = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
        )
        recreated.onPlaybackQualitySelected(PlaybackQualityPreference.Q480)
        runCurrent()
        reorderingDispatcher.releaseDeferred()
        advanceUntilIdle()

        assertEquals(
            PlaybackQualityPreference.Q480,
            lastSettingsPreferencesStore?.readDefaultQuality(),
        )
    }

    @Test
    fun auditEditDuringSave() = runTest(dispatcher) {
        val reorderingDispatcher = ReorderingDispatcher(dispatcher)
        val backing = ControlledPreferencesDataStore()
        controlledDataStore = backing
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = reorderingDispatcher,
        )
        val original = viewModel.uiState.value.torrServeBaseUrl
        viewModel.onTorrServeBaseUrlChanged("nas.local:8090")
        runCurrent()
        reorderingDispatcher.deferNextDispatch = true
        viewModel.onSaveTorrServeBaseUrlClick()
        viewModel.onTorrServeBaseUrlChanged(original)
        runCurrent()
        reorderingDispatcher.releaseDeferred()
        advanceUntilIdle()
        assertEquals(original, viewModel.uiState.value.torrServeBaseUrl)
        val saved = checkNotNull(lastSettingsPreferencesStore).readTorrServeBaseUrl()
        assertEquals(true, saved.contains("nas.local"))
        assertEquals(true, viewModel.uiState.value.hasUnsavedTorrServeChanges)
    }

    @Test
    fun torrServeResetAfterSave_winsEvenWhenSaveIsDelayed() = runTest(dispatcher) {
        val reorderingDispatcher = ReorderingDispatcher(dispatcher)
        val backing = ControlledPreferencesDataStore()
        controlledDataStore = backing
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = reorderingDispatcher,
        )
        val original = viewModel.uiState.value.torrServeBaseUrl
        viewModel.onTorrServeBaseUrlChanged("nas.local:8090")
        runCurrent()
        reorderingDispatcher.deferNextDispatch = true
        viewModel.onSaveTorrServeBaseUrlClick()
        viewModel.onResetTorrServeBaseUrlClick()
        runCurrent()
        reorderingDispatcher.releaseDeferred()
        advanceUntilIdle()

        assertEquals(original, lastSettingsPreferencesStore?.readTorrServeBaseUrl())
        assertEquals(original, viewModel.uiState.value.torrServeBaseUrl)
    }

    @Test
    fun rapidQualityChanges_doNotPersistOlderValueAfterNewerValue() = runTest(dispatcher) {
        val reorderingDispatcher = ReorderingDispatcher(dispatcher)
        val backing = ControlledPreferencesDataStore()
        controlledDataStore = backing
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = reorderingDispatcher,
        )
        runCurrent()

        reorderingDispatcher.deferNextDispatch = true
        viewModel.onPlaybackQualitySelected(PlaybackQualityPreference.Q720)
        viewModel.onPlaybackQualitySelected(PlaybackQualityPreference.Q480)
        runCurrent()

        reorderingDispatcher.releaseDeferred()
        runCurrent()

        assertEquals(PlaybackQualityPreference.Q480, viewModel.uiState.value.playbackQuality)
        assertEquals(
            PlaybackQualityPreference.Q480,
            lastSettingsPreferencesStore?.readDefaultQuality(),
        )
        assertEquals(null, viewModel.uiState.value.settingsSaveErrorText)
    }

    @Test
    fun failedOlderQualityWrite_doesNotRevertNewerSuccessfulValue() = runTest(dispatcher) {
        val backing = ControlledPreferencesDataStore()
        controlledDataStore = backing
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
        )
        backing.failuresBeforeSuccess = 3

        viewModel.onPlaybackQualitySelected(PlaybackQualityPreference.Q720)
        viewModel.onPlaybackQualitySelected(PlaybackQualityPreference.Q480)
        advanceUntilIdle()

        assertEquals(PlaybackQualityPreference.Q480, viewModel.uiState.value.playbackQuality)
        assertEquals(
            PlaybackQualityPreference.Q480,
            lastSettingsPreferencesStore?.readDefaultQuality(),
        )
        assertEquals(null, viewModel.uiState.value.settingsSaveErrorText)
    }

    @Test
    fun failedRapidQualityWrites_restoreDurableValue() = runTest(dispatcher) {
        val backing = ControlledPreferencesDataStore()
        controlledDataStore = backing
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
        )
        backing.failuresBeforeSuccess = 6
        val expectedError = AppStrings(ApplicationProvider.getApplicationContext())[
            com.kraat.lostfilmnewtv.R.string.settings_save_failed,
        ]

        viewModel.onPlaybackQualitySelected(PlaybackQualityPreference.Q720)
        viewModel.onPlaybackQualitySelected(PlaybackQualityPreference.Q480)
        advanceUntilIdle()

        assertEquals(PlaybackQualityPreference.Q1080, viewModel.uiState.value.playbackQuality)
        assertEquals(
            PlaybackQualityPreference.Q1080,
            lastSettingsPreferencesStore?.readDefaultQuality(),
        )
        assertEquals(expectedError, viewModel.uiState.value.settingsSaveErrorText)
    }

    @Test
    fun failedServerSaveShowsOnlyTheSettingsError() = runTest(dispatcher) {
        val backing = ControlledPreferencesDataStore()
        controlledDataStore = backing
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
        )
        backing.failuresBeforeSuccess = 3
        viewModel.onTorrServeBaseUrlChanged("http://192.168.1.10:8090")
        viewModel.onSaveTorrServeBaseUrlClick()
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertEquals(false, state.settingsSaveErrorText.isNullOrBlank())
        assertEquals(null, state.torrServeStatusText)
    }

    @Test
    fun failedMirrorSave_keepsAppliedHostAndEditableDraft() = runTest(dispatcher) {
        val backing = ControlledPreferencesDataStore()
        controlledDataStore = backing
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
        )
        val original = viewModel.uiState.value.appliedLostFilmHost
        backing.failuresBeforeSuccess = 3
        viewModel.onLostFilmHostChanged("mirror.example.com")
        viewModel.onSaveLostFilmHostClick()
        advanceUntilIdle()

        assertEquals(original, viewModel.uiState.value.appliedLostFilmHost)
        assertEquals("mirror.example.com", viewModel.uiState.value.lostFilmHost)
        assertEquals(original, lastSettingsPreferencesStore?.readLostFilmBaseUrl())
    }

    @Test
    fun independentSettings_keepBothChangesWhenSavedTogether() = runTest(dispatcher) {
        val backing = ControlledPreferencesDataStore()
        controlledDataStore = backing
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
        )
        viewModel.onPlaybackQualitySelected(PlaybackQualityPreference.Q720)
        viewModel.onFavoriteSeriesSelected(true)
        advanceUntilIdle()

        assertEquals(
            PlaybackQualityPreference.Q720,
            lastSettingsPreferencesStore?.readDefaultQuality(),
        )
        assertEquals(true, lastSettingsPreferencesStore?.readHomeFavoriteSeriesEnabled())
    }

    @Test
    fun pendingSettingsWrite_completesWhenViewModelScopeIsCancelled() = runTest(dispatcher) {
        val backing = ControlledPreferencesDataStore()
        controlledDataStore = backing
        val viewModel = createViewModel(
            installedVersion = "1.0.0",
            initialPlaybackQuality = PlaybackQualityPreference.Q1080,
            initialUpdateMode = UpdateCheckMode.MANUAL,
            refreshSavedUpdateState = FakeUpdateRefresher()::invoke,
            ioDispatcher = dispatcher,
        )
        runCurrent()

        viewModel.onPlaybackQualitySelected(PlaybackQualityPreference.Q720)
        val job = checkNotNull(viewModel.viewModelScope.coroutineContext[kotlinx.coroutines.Job])
        viewModel.viewModelScope.cancel()
        advanceUntilIdle()
        assertEquals(true, job.isCompleted)

        assertEquals(
            PlaybackQualityPreference.Q720,
            lastSettingsPreferencesStore?.readDefaultQuality(),
        )
    }

    @Suppress("UNUSED_PARAMETER")
    private fun TestScope.awaitStoreCondition(timeoutMs: Long = 5_000, read: () -> Boolean) {
        // Записи persist идут через реальный IO DataStore: advanceUntilIdle не ждёт
        // его завершение, а продолжения после IO встают в очередь тест-диспетчера.
        // Крутим scheduler и реальное время, пока условие не выполнится.
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            advanceUntilIdle()
            if (read()) return
            if (System.currentTimeMillis() > deadline) return
            Thread.sleep(10)
        }
    }

    private fun TestScope.awaitPhoneAddress(viewModel: SettingsViewModel) {
        // NanoHTTPD sends the response on a real socket thread. Drain ready
        // coroutines without advancing the virtual clock to the session timeout.
        val deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos()
        do {
            runCurrent()
            if (viewModel.uiState.value.phoneAddressInput == PhoneAddressInput.Received) return
            Thread.sleep(10)
        } while (System.nanoTime() < deadline)
        assertEquals(PhoneAddressInput.Received, viewModel.uiState.value.phoneAddressInput)
    }

    private var controlledDataStore: ControlledPreferencesDataStore? = null
    private var sharedStore: PlaybackPreferencesStore? = null

    private suspend fun createViewModel(
        installedVersion: String,
        initialPlaybackQuality: PlaybackQualityPreference,
        initialUpdateMode: UpdateCheckMode,
        initialChannelMode: AndroidTvChannelMode = AndroidTvChannelMode.ALL_NEW,
        initialHomeFavoritesRailEnabled: Boolean = false,
        persistUpdateMode: (UpdateCheckMode) -> Unit = {},
        persistChannelMode: (AndroidTvChannelMode) -> Unit = {},
        persistPlaybackQuality: (PlaybackQualityPreference) -> Unit = {},
        savedUpdateState: MutableStateFlow<SavedAppUpdate?> = MutableStateFlow(null),
        refreshSavedUpdateState: suspend () -> AppUpdateRefreshResult,
        syncAppUpdateBackgroundSchedule: () -> Unit = {},
        syncAndroidTvChannelBackgroundSchedule: () -> Unit = {},
        syncAndroidTvChannel: () -> Unit = {},
        ioDispatcher: CoroutineDispatcher,
        torrServeEndpointChecker: TorrServeEndpointChecker = FakeTorrServeEndpointChecker(),
        phoneAddressServer: PhoneAddressServer = phoneServer { null },
        cacheCleaner: AppCacheCleaner = mock(AppCacheCleaner::class.java),
    ): SettingsViewModel {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "settings-view-model-test-${settingsPrefsCounter++}"
        context.deleteSharedPreferences(prefsName)
        val preferencesStore = sharedStore ?: PlaybackPreferencesStore(
            context,
            prefsName,
            testKeystoreCipher(),
        ).also { store ->
            store.awaitInitialRead()
            store.writeDefaultQuality(initialPlaybackQuality)
            store.writeUpdateCheckMode(initialUpdateMode)
            store.writeAndroidTvChannelMode(initialChannelMode)
            store.writeHomeFavoritesRailEnabled(initialHomeFavoritesRailEnabled)
        }
        lastSettingsPreferencesStore = preferencesStore
        controlledDataStore?.let { backing ->
            backing.seed(preferencesStore.snapshot())
            val replacement = PlaybackPreferencesDataStore(backing)
            replacement.awaitInitialRead()
            val prefsField = PlaybackPreferencesStore::class.java.getDeclaredField("prefs")
            prefsField.isAccessible = true
            prefsField.set(preferencesStore, replacement)
        }

        val savedUpdatePrefsName = "settings-view-model-updates-${settingsUpdatePrefsCounter++}"
        context.deleteSharedPreferences(savedUpdatePrefsName)
        val updateStore = AppUpdateAvailabilityStore(context, prefsName = savedUpdatePrefsName)
        savedUpdateState.value?.let(updateStore::writeSavedUpdate)

        lastAppUpdateScheduleCallCount = 0
        val appUpdateWorkManager = recordingWorkManager(
            onInvocation = {
                lastAppUpdateScheduleCallCount += 1
                syncAppUpdateBackgroundSchedule()
            },
        )
        val appUpdateBackgroundScheduler = AppUpdateBackgroundScheduler(
            readMode = preferencesStore::readUpdateCheckMode,
            workManager = appUpdateWorkManager,
        )

        lastHomeChannelScheduleCallCount = 0
        val homeChannelWorkManager = recordingWorkManager(
            onInvocation = {
                lastHomeChannelScheduleCallCount += 1
                syncAndroidTvChannelBackgroundSchedule()
            },
        )
        val homeChannelBackgroundScheduler = HomeChannelBackgroundScheduler(
            readMode = preferencesStore::readAndroidTvChannelMode,
            workManager = homeChannelWorkManager,
        )

        lastHomeChannelSyncCallCount = 0
        val homeChannelSyncManager = HomeChannelSyncManager(
            programSource = object : HomeChannelProgramSource {
                override suspend fun loadPrograms(
                    mode: AndroidTvChannelMode,
                    limit: Int,
                ): List<HomeChannelProgram> = emptyList()
            },
            preferences = object : HomeChannelPreferences {
                private var channelId: Long? = 1L

                override suspend fun readMode(): AndroidTvChannelMode =
                    preferencesStore.readAndroidTvChannelMode()

                override suspend fun readChannelId(): Long? = channelId

                override suspend fun writeChannelId(channelId: Long) {
                    this.channelId = channelId
                }

                override suspend fun clearChannelId() {
                    channelId = null
                }
            },
            publisher = object : HomeChannelPublisher {
                override suspend fun reconcile(
                    mode: AndroidTvChannelMode,
                    existingChannelId: Long?,
                    programs: List<HomeChannelProgram>,
                ): HomeChannelPublisherResult {
                    lastHomeChannelSyncCallCount += 1
                    syncAndroidTvChannel()
                    return HomeChannelPublisherResult(channelId = existingChannelId ?: 1L)
                }

                override suspend fun deleteChannel(channelId: Long) {
                    lastHomeChannelSyncCallCount += 1
                    syncAndroidTvChannel()
                }
            },
        )

        val appUpdateCoordinator = AppUpdateCoordinator(
            installedVersion = installedVersion,
            store = updateStore,
            checkForUpdates = {
                when (val result = refreshSavedUpdateState()) {
                    is AppUpdateRefreshResult.UpToDate -> AppUpdateInfo.UpToDate(
                        result.installedVersion,
                    )
                    is AppUpdateRefreshResult.UpdateSaved -> AppUpdateInfo.UpdateAvailable(
                        installedVersion = installedVersion,
                        latestVersion = result.savedUpdate.latestVersion,
                        apkUrl = result.savedUpdate.apkUrl,
                    )
                    is AppUpdateRefreshResult.FailedKeptPrevious -> AppUpdateInfo.Error(
                        installedVersion = result.installedVersion,
                        message = result.message,
                    )
                    is AppUpdateRefreshResult.FailedEmpty -> AppUpdateInfo.Error(
                        installedVersion = result.installedVersion,
                        message = result.message,
                    )
                }
            },
        )

        val releaseApkLauncher = object : ReleaseApkLauncher(context, OkHttpClient()) {
            override suspend fun launch(
                apkUrl: String,
                onDownloadingChange: (Boolean) -> Unit,
                onDownloadProgress: (Int) -> Unit,
            ): ApkLaunchResult = ApkLaunchResult.OPENED
        }

        return SettingsViewModel(
            strings = AppStrings(ApplicationProvider.getApplicationContext()),
            preferencesStore = preferencesStore,
            appUpdateCoordinator = appUpdateCoordinator,
            homeChannelSyncManager = homeChannelSyncManager,
            homeChannelBackgroundScheduler = homeChannelBackgroundScheduler,
            appUpdateBackgroundScheduler = appUpdateBackgroundScheduler,
            releaseApkLauncher = releaseApkLauncher,
            torrServeEndpointChecker = torrServeEndpointChecker,
            lostFilmMirrorChecker = LostFilmMirrorChecker(OkHttpClient()),
            themeController = ThemeController(preferencesStore),
            phoneAddressServer = phoneAddressServer,
            cacheCleaner = cacheCleaner,
            ioDispatcher = ioDispatcher,
        )
    }

    private class FakeUpdateRefresher {
        private val deferredResults = ArrayDeque<CompletableDeferred<AppUpdateRefreshResult>>()
        var callCount: Int = 0
            private set

        fun enqueue(result: AppUpdateRefreshResult) {
            deferredResults += CompletableDeferred(result)
        }

        fun enqueueDeferred(): CompletableDeferred<AppUpdateRefreshResult> =
            CompletableDeferred<AppUpdateRefreshResult>().also {
                deferredResults += it
            }

        suspend operator fun invoke(): AppUpdateRefreshResult {
            callCount += 1
            return checkNotNull(deferredResults.removeFirstOrNull()) {
                "Missing fake refresh result for call $callCount"
            }.await()
        }
    }

    private class FakeTorrServeEndpointChecker : TorrServeEndpointChecker {
        override suspend fun isClientAvailable(): Boolean = true

        override suspend fun check(
            baseUrl: String,
            login: String,
            password: String,
        ): TorrServeEndpointCheck = TorrServeEndpointCheck(
            normalizedBaseUrl = normalizeTorrServeBaseUrl(baseUrl),
            isAppInstalled = true,
            isEndpointReachable = true,
        )
    }
}

private var settingsPrefsCounter = 0
private var settingsUpdatePrefsCounter = 0
private var lastSettingsPreferencesStore: PlaybackPreferencesStore? = null
private var lastAppUpdateScheduleCallCount = 0
private var lastHomeChannelScheduleCallCount = 0
private var lastHomeChannelSyncCallCount = 0

private fun recordingWorkManager(onInvocation: () -> Unit): WorkManager {
    val operation = mock(Operation::class.java)
    return mock(WorkManager::class.java) { invocation ->
        when (invocation.method.name) {
            "cancelUniqueWork",
            "enqueueUniquePeriodicWork",
            "enqueueUniqueWork",
            -> {
                onInvocation()
                operation
            }
            "toString" -> "recordingWorkManager"
            "hashCode" -> System.identityHashCode(invocation.mock)
            "equals" -> invocation.arguments.firstOrNull() === invocation.mock
            else -> null
        }
    }
}

private fun phoneServer(address: () -> String?) =
    PhoneAddressServer(AppStrings(ApplicationProvider.getApplicationContext()), address)

private class ControlledPreferencesDataStore : DataStore<Preferences> {
    @Volatile
    var failuresBeforeSuccess: Int = 0
    val updateDataCalls = AtomicInteger(0)
    private val state = MutableStateFlow<Preferences>(emptyPreferences())

    override val data: Flow<Preferences> = state

    fun seed(preferences: Preferences) {
        state.value = preferences
    }

    override suspend fun updateData(
        transform: suspend (t: Preferences) -> Preferences,
    ): Preferences {
        val attempt = updateDataCalls.incrementAndGet()
        if (attempt <= failuresBeforeSuccess) {
            throw IOException("simulated write failure #$attempt")
        }
        return transform(state.value).also { state.value = it }
    }
}

private class ReorderingDispatcher(private val delegate: CoroutineDispatcher) :
    CoroutineDispatcher() {
    var deferNextDispatch: Boolean = false
    private var deferred: Runnable? = null

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        if (deferNextDispatch) {
            deferNextDispatch = false
            deferred = block
            return
        }
        delegate.dispatch(context, block)
    }

    fun releaseDeferred() {
        val block = deferred ?: return
        deferred = null
        delegate.dispatch(kotlin.coroutines.EmptyCoroutineContext, block)
    }
}
