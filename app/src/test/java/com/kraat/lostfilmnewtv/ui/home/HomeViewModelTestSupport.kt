package com.kraat.lostfilmnewtv.ui.home

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelPreferences
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelProgram
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelProgramSource
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelPublisher
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelPublisherResult
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelSyncManager
import com.kraat.lostfilmnewtv.updates.AppUpdateAvailabilityStore
import com.kraat.lostfilmnewtv.updates.AppUpdateCoordinator
import com.kraat.lostfilmnewtv.updates.AppUpdateInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle

internal fun homeSummary(
    detailsUrl: String,
    titleRu: String = "9-1-1",
    isWatched: Boolean = false,
): ReleaseSummary = ReleaseSummary(
    id = detailsUrl,
    kind = ReleaseKind.SERIES,
    titleRu = titleRu,
    episodeTitleRu = "Маменькин сынок",
    seasonNumber = 9,
    episodeNumber = 13,
    releaseDateRu = "14.03.2026",
    posterUrl = "https://www.lostfilm.today/Static/Images/362/Posters/image_s9.jpg",
    detailsUrl = detailsUrl,
    pageNumber = 1,
    positionInPage = 0,
    fetchedAt = 0L,
    isWatched = isWatched,
)

internal val favoritesTestTime = java.time.Instant.parse("2026-03-14T12:00:00Z").toEpochMilli()

internal var homePrefsCounter = 0
internal var updatePrefsCounter = 0
internal var lastHomePreferencesStore: PlaybackPreferencesStore? = null

internal suspend fun createHomeViewModel(
    repository: LostFilmRepository,
    savedStateHandle: SavedStateHandle,
    initialSelectedMode: HomeFeedMode = HomeFeedMode.AllNew,
    initialFavoritesRailVisible: Boolean = false,
    onChannelContentChanged: () -> Unit = {},
    onChannelSyncStarted: () -> Unit = {},
    channelSyncGate: CompletableDeferred<Unit>? = null,
    ioDispatcher: CoroutineDispatcher,
    clock: () -> Long = { System.currentTimeMillis() },
    prefsName: String = "home-view-model-test-${homePrefsCounter++}",
    reusePreferences: Boolean = false,
): HomeViewModel {
    val context = ApplicationProvider.getApplicationContext<Context>()
    if (!reusePreferences) context.deleteSharedPreferences(prefsName)
    val preferencesStore = PlaybackPreferencesStore(context, prefsName = prefsName)
    preferencesStore.awaitInitialRead()
    if (!reusePreferences) {
        preferencesStore.writeHomeSelectedFeedMode(initialSelectedMode)
        preferencesStore.writeHomeFavoritesRailEnabled(initialFavoritesRailVisible)
    }
    lastHomePreferencesStore = preferencesStore

    val updatePrefsName = "home-view-model-updates-${updatePrefsCounter++}"
    context.deleteSharedPreferences(updatePrefsName)
    val appUpdateCoordinator = AppUpdateCoordinator(
        installedVersion = "0.1.0",
        store = AppUpdateAvailabilityStore(context, prefsName = updatePrefsName),
        checkForUpdates = { AppUpdateInfo.UpToDate(installedVersion = "0.1.0") },
    )

    val homeChannelSyncManager = HomeChannelSyncManager(
        programSource = object : HomeChannelProgramSource {
            override suspend fun loadPrograms(
                mode: AndroidTvChannelMode,
                limit: Int,
            ): List<HomeChannelProgram> = emptyList()
        },
        preferences = object : HomeChannelPreferences {
            private var channelId: Long? = null

            override suspend fun readMode(): AndroidTvChannelMode = AndroidTvChannelMode.ALL_NEW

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
                // channelSyncGate имитирует дорогую синхронизацию: в проде syncNow()
                // ждёт сеть на резолверах TMDB. Без гейта вызов мгновенный и
                // блокировку сбора проверить нечем.
                onChannelSyncStarted()
                channelSyncGate?.await()
                onChannelContentChanged()
                return HomeChannelPublisherResult(channelId = existingChannelId ?: 1L)
            }

            override suspend fun deleteChannel(channelId: Long) {
                onChannelContentChanged()
            }
        },
    )

    return HomeViewModel(
        strings = AppStrings(ApplicationProvider.getApplicationContext()),
        repository = repository,
        favoritesRepository = repository as FavoritesRepository,
        savedStateHandle = savedStateHandle,
        preferencesStore = preferencesStore,
        homeChannelSyncManager = homeChannelSyncManager,
        appUpdateCoordinator = appUpdateCoordinator,
        mainDispatcher = ioDispatcher,
        ioDispatcher = ioDispatcher,
    ).apply {
        this.clock = clock
    }
}

internal fun awaitRealStoreValue(timeoutMs: Long = 5_000, read: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (!read()) {
        if (System.currentTimeMillis() > deadline) return
        Thread.sleep(10)
    }
}

internal fun TestScope.awaitStoreValue(timeoutMs: Long = 5_000, read: () -> Boolean) {
    // Записи идут через реальный IO DataStore: advanceUntilIdle дренирует только
    // виртуальное время, а завершения IO возвращаются в очередь тест-диспетчера.
    // Поэтому крутим оба: дренируем scheduler и даём реальному IO время.
    val deadline = System.currentTimeMillis() + timeoutMs
    while (true) {
        advanceUntilIdle()
        if (read()) return
        // Если все виртуальные задачи выполнены, но реальный IO ещё не завершил
        // запись, scheduler снова пуст при следующем advanceUntilIdle — просто ждём.
        if (System.currentTimeMillis() > deadline) return
        Thread.sleep(10)
    }
}
