package com.kraat.lostfilmnewtv

import android.app.Application
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import com.kraat.lostfilmnewtv.data.db.LostFilmDatabase
import com.kraat.lostfilmnewtv.data.network.LostFilmPortraitInterceptor
import javax.inject.Inject
import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.data.parser.LostFilmBaseUrl

@HiltAndroidApp
class LostFilmApplication : Application(), Configuration.Provider, ImageLoaderFactory {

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
        settingsReady = loadSettings()
        startupScope.launch {
            okHttpClient.get()
            database.get()
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .callFactory { okHttpClient.get() }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_image_cache"))
                    .maxSizePercent(0.05)
                    .build()
            }
            .components { add(LostFilmPortraitInterceptor { lostFilmMirror.get() }) }
            .crossfade(false)
            .build()
    }
}
