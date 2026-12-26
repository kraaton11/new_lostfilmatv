package com.kraat.lostfilmnewtv.di

import android.content.Context
import androidx.work.WorkManager
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.BuildConfig
import com.kraat.lostfilmnewtv.data.auth.EncryptedSessionStore
import com.kraat.lostfilmnewtv.data.db.ReleaseDao
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.parser.hasLegacyArtwork
import com.kraat.lostfilmnewtv.data.repository.DetailsResult
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeActionHandler
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeAvailabilityProbe
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeLauncher
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeLinkBuilder
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeTorrentDownloader
import com.kraat.lostfilmnewtv.platform.torrserve.TorrentServerClient
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.playback.TorrServeFinder
import com.kraat.lostfilmnewtv.tvchannel.AndroidHomeChannelPublisher
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelBackgroundRefreshRunner
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelBackgroundScheduler
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelContentRepository
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelSyncManager
import com.kraat.lostfilmnewtv.ui.settings.OkHttpTorrServeEndpointChecker
import com.kraat.lostfilmnewtv.ui.settings.TorrServeEndpointChecker
import com.kraat.lostfilmnewtv.updates.AppUpdateAvailabilityStore
import com.kraat.lostfilmnewtv.updates.AppUpdateBackgroundScheduler
import com.kraat.lostfilmnewtv.updates.AppUpdateCoordinator
import com.kraat.lostfilmnewtv.updates.AppUpdateRepository
import com.kraat.lostfilmnewtv.updates.GitHubReleaseClient
import com.kraat.lostfilmnewtv.updates.UpdateCheckMode
import com.kraat.lostfilmnewtv.updates.UpdateHttpClientFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.flow.last
import okhttp3.OkHttpClient

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class UpdateOkHttpClient

@Module
@InstallIn(SingletonComponent::class)
object PlaybackPreferencesModule {
    @Provides
    @Singleton
    fun providePlaybackPreferencesStore(
        @ApplicationContext context: Context,
    ): PlaybackPreferencesStore = PlaybackPreferencesStore(context)
}

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    // region Session / Preferences

    @Provides
    @Singleton
    fun provideEncryptedSessionStore(@ApplicationContext context: Context): EncryptedSessionStore =
        EncryptedSessionStore(context)

    @Provides
    @Singleton
    fun provideAppUpdateAvailabilityStore(
        @ApplicationContext context: Context,
    ): AppUpdateAvailabilityStore = AppUpdateAvailabilityStore(context)

    // endregion

    // region WorkManager

    @Provides
    @Singleton
    fun provideWorkManager(@ApplicationContext context: Context): WorkManager =
        WorkManager.getInstance(context)

    // endregion

    // region TorrServe

    @Provides
    @Singleton
    fun provideTorrServeLinkBuilder(): TorrServeLinkBuilder = TorrServeLinkBuilder()

    @Provides
    @Singleton
    fun provideTorrServeAvailabilityProbe(
        @ApplicationContext context: Context,
    ): TorrServeAvailabilityProbe = TorrServeAvailabilityProbe(context)

    @Provides
    @Singleton
    fun provideTorrServeEndpointChecker(
        okHttpClient: OkHttpClient,
        probe: TorrServeAvailabilityProbe,
        server: TorrentServerClient,
        finder: TorrServeFinder,
    ): TorrServeEndpointChecker =
        OkHttpTorrServeEndpointChecker(okHttpClient, probe, server = server, search = finder::find)

    @Provides
    @Singleton
    fun provideTorrServeLauncher(preferences: PlaybackPreferencesStore): TorrServeLauncher =
        TorrServeLauncher(saveTorrents = preferences::awaitSaveTorrents)

    @Provides
    @Singleton
    fun provideTorrServeTorrentDownloader(
        okHttpClient: OkHttpClient,
        mirror: LostFilmBaseUrl,
    ): TorrServeTorrentDownloader = TorrServeTorrentDownloader(okHttpClient, mirror::get)

    @Provides
    @Singleton
    fun provideTorrentServerClient(
        downloader: TorrServeTorrentDownloader,
        okHttpClient: OkHttpClient,
        preferences: PlaybackPreferencesStore,
    ): TorrentServerClient = TorrentServerClient(
        okHttpClient,
        downloader = downloader,
        saveTorrents = preferences::awaitSaveTorrents,
    )

    @Provides
    @Singleton
    @Suppress("LongParameterList")
    fun provideTorrServeActionHandler(
        linkBuilder: TorrServeLinkBuilder,
        probe: TorrServeAvailabilityProbe,
        launcher: TorrServeLauncher,
        torrentDownloader: TorrServeTorrentDownloader,
        serverClient: TorrentServerClient,
        playbackPreferencesStore: PlaybackPreferencesStore,
    ): TorrServeActionHandler = TorrServeActionHandler(
        builder = linkBuilder,
        probe = probe,
        launcher = launcher,
        torrentDownloader = torrentDownloader,
        clientResolver = probe,
        serverBaseUrl = playbackPreferencesStore::readTorrServeBaseUrl,
        matrixAuthorization = playbackPreferencesStore::readMatrixAuthorization,
        serverClient = serverClient,
    )

    // endregion

    // region Home Channel

    @Provides
    @Singleton
    fun provideHomeChannelContentRepository(
        repository: LostFilmRepository,
        releaseDao: ReleaseDao,
        favoritesRepository: FavoritesRepository,
        mirror: LostFilmBaseUrl,
    ): HomeChannelContentRepository = HomeChannelContentRepository(
        releaseDao = releaseDao,
        mirror = mirror,
        loadMovieDetails = { url ->
            (repository.loadMovieDetailsPreview(url) as? DetailsResult.Success)?.details
        },
        loadFavoriteReleases = { favoritesRepository.observeFavoriteReleases().last() },
    )

    @Provides
    @Singleton
    fun provideHomeChannelSyncManager(
        contentRepository: HomeChannelContentRepository,
        playbackPreferencesStore: PlaybackPreferencesStore,
        @ApplicationContext context: Context,
    ): HomeChannelSyncManager = HomeChannelSyncManager(
        programSource = contentRepository,
        preferences = PlaybackStoreHomeChannelPreferences(playbackPreferencesStore),
        publisher = AndroidHomeChannelPublisher(context),
    )

    @Provides
    @Singleton
    fun provideHomeChannelBackgroundScheduler(
        playbackPreferencesStore: PlaybackPreferencesStore,
        workManager: WorkManager,
    ): HomeChannelBackgroundScheduler = HomeChannelBackgroundScheduler(
        readMode = playbackPreferencesStore::readAndroidTvChannelMode,
        workManager = workManager,
    )

    @Provides
    @Singleton
    fun provideHomeChannelBackgroundRefreshRunner(
        playbackPreferencesStore: PlaybackPreferencesStore,
        sessionStore: EncryptedSessionStore,
        repository: LostFilmRepository,
        homeChannelSyncManager: HomeChannelSyncManager,
        releaseDao: ReleaseDao,
        mirror: LostFilmBaseUrl,
    ): HomeChannelBackgroundRefreshRunner = HomeChannelBackgroundRefreshRunner(
        readMode = playbackPreferencesStore::readAndroidTvChannelMode,
        readSession = sessionStore::read,
        isSessionExpired = sessionStore::isExpired,
        refreshFirstPage = { repository.loadPage(pageNumber = 1) },
        syncChannel = homeChannelSyncManager::syncNow,
        readFirstPageFetchedAt = {
            releaseDao.getPageMetadata(pageNumber = 1)?.fetchedAt?.takeUnless {
                releaseDao.getPageSummaries(pageNumber = 1).any {
                    hasLegacyArtwork(it.posterUrl, it.backdropUrl, mirror.get())
                }
            }
        },
    )

    // endregion

    // region App Updates

    @Provides
    @Singleton
    @UpdateOkHttpClient
    fun provideUpdateOkHttpClient(): OkHttpClient = UpdateHttpClientFactory.create()

    @Provides
    @Singleton
    fun provideAppUpdateRepository(
        strings: AppStrings,
        @UpdateOkHttpClient okHttpClient: OkHttpClient,
    ): AppUpdateRepository = AppUpdateRepository(
        strings = strings,
        installedVersion = BuildConfig.VERSION_NAME,
        releaseClient = GitHubReleaseClient(okHttpClient),
    )

    @Provides
    @Singleton
    fun provideAppUpdateCoordinator(
        store: AppUpdateAvailabilityStore,
        appUpdateRepository: AppUpdateRepository,
    ): AppUpdateCoordinator = AppUpdateCoordinator(
        installedVersion = BuildConfig.VERSION_NAME,
        store = store,
        checkForUpdates = appUpdateRepository::checkForUpdate,
        remindersEnabled = !BuildConfig.DEBUG,
    )

    @Provides
    @Singleton
    fun provideAppUpdateBackgroundScheduler(
        playbackPreferencesStore: PlaybackPreferencesStore,
        workManager: WorkManager,
    ): AppUpdateBackgroundScheduler = AppUpdateBackgroundScheduler(
        readMode = {
            if (BuildConfig.DEBUG) {
                UpdateCheckMode.MANUAL
            } else {
                playbackPreferencesStore.readUpdateCheckMode()
            }
        },
        workManager = workManager,
    )

    // endregion
}
