package com.kraat.lostfilmnewtv

import android.app.Application
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.NetworkFetcher
import com.kraat.lostfilmnewtv.data.db.LostFilmDatabase
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.network.ArtworkCacheStrategy
import com.kraat.lostfilmnewtv.data.network.ArtworkDiskKey
import com.kraat.lostfilmnewtv.data.network.ArtworkNetworkClient
import com.kraat.lostfilmnewtv.data.network.LostFilmPortraitInterceptor
import com.kraat.lostfilmnewtv.data.network.artworkClient
import com.kraat.lostfilmnewtv.data.network.artworkEvents
import com.kraat.lostfilmnewtv.data.network.artworkPortrait
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelSyncManager
import com.kraat.lostfilmnewtv.ui.settings.LastCrash
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

@HiltAndroidApp
class LostFilmApplication :
    Application(),
    Configuration.Provider,
    SingletonImageLoader.Factory {

    @Inject
    lateinit var workerConfiguration: Configuration

    @Inject
    lateinit var playbackPreferencesStore: PlaybackPreferencesStore

    @Inject
    lateinit var okHttpClient: dagger.Lazy<OkHttpClient>

    @Inject
    lateinit var database: dagger.Lazy<LostFilmDatabase>

    override val workManagerConfiguration: Configuration
        get() = workerConfiguration

    @Inject
    lateinit var lostFilmMirror: LostFilmBaseUrl

    @Inject
    lateinit var favorites: dagger.Lazy<FavoritesRepository>

    @Inject
    lateinit var channels: dagger.Lazy<HomeChannelSyncManager>

    private val startupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var settingsReady: Deferred<Unit>

    internal suspend fun awaitSettings(retry: Boolean = false) {
        val initialization = synchronized(this) {
            if (retry && settingsReady.isCancelled) settingsReady = loadSettings()
            settingsReady
        }
        initialization.await()
    }

    private fun loadSettings() = startupScope.async {
        playbackPreferencesStore.awaitInitialRead()
        lostFilmMirror.set(playbackPreferencesStore.readLostFilmBaseUrl())
        lostFilmMirror.setAutomatic(playbackPreferencesStore.readLostFilmAutomaticMirror())
    }

    override fun onCreate() {
        super.onCreate()
        LastCrash.install(noBackupFilesDir)
        settingsReady = loadSettings()
        startupScope.launch {
            okHttpClient.get()
            database.get()
            favorites.get().sessionChanges.collectLatest { revision ->
                if (revision != 0L) channels.get().syncAfterSessionChange()
            }
        }
    }

    override fun newImageLoader(context: android.content.Context): ImageLoader =
        ImageLoader.Builder(context)
            .artworkEvents(context)
            .components {
                add(
                    NetworkFetcher.Factory(
                        networkClient = {
                            ArtworkNetworkClient(okHttpClient.get().artworkClient())
                        },
                        cacheStrategy = { ArtworkCacheStrategy },
                    ),
                )
                artworkPortrait(LostFilmPortraitInterceptor { lostFilmMirror.get() })
                add(ArtworkDiskKey)
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_image_cache"))
                    .maxSizePercent(0.05)
                    .build()
            }
            .build()
}
