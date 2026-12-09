package com.kraat.lostfilmnewtv.playback

import android.content.Context
import android.util.Log
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.kraat.lostfilmnewtv.data.security.KeystoreCipher
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.retry
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class PlaybackPreferencesDataStore private constructor(
    private val store: DataStore<Preferences>,
) {
    val data = store.data

    @Volatile
    private var initialSnapshot: Preferences? = null

    private val initializationMutex = Mutex()

    suspend fun awaitInitialRead(): Preferences = initializationMutex.withLock {
        initialSnapshot ?: data.retry(2) { failure ->
            val transient = failure is IOException && failure !is CorruptionException
            if (transient) delay(100)
            transient
        }.first().also { initialSnapshot = it }
    }

    private val pending = MutableStateFlow<Preferences?>(null)
    private val writeLock = Any()

    init {
        scope.launch {
            pending.filterNotNull().collectLatest { snapshot ->
                persist(snapshot)
            }
        }
    }

    operator fun <T> get(key: Preferences.Key<T>): T? = current()[key]

    fun update(change: MutablePreferences.() -> Unit) {
        synchronized(writeLock) {
            pending.value = current().toMutablePreferences().apply(change).toPreferences()
        }
    }

    private fun current(): Preferences =
        pending.value ?: initialSnapshot ?: runBlocking { awaitInitialRead() }

    private suspend fun persist(snapshot: Preferences) {
        while (true) {
            try {
                store.updateData { snapshot }
                return
            } catch (failure: IOException) {
                Log.w("PlaybackPreferences", "Could not persist settings. Retrying.", failure)
                delay(1_000)
            }
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val instances = mutableMapOf<File, PlaybackPreferencesDataStore>()

        private fun passwordMigration(cipher: KeystoreCipher) =
            object : DataMigration<Preferences> {
                override suspend fun shouldMigrate(currentData: Preferences): Boolean =
                    currentData.contains(LEGACY_TORRSERVE_PASSWORD)

                override suspend fun migrate(currentData: Preferences): Preferences =
                    currentData.toMutablePreferences().apply {
                        val password = remove(LEGACY_TORRSERVE_PASSWORD).orEmpty()
                        if (password.isNotEmpty() && !contains(ENCRYPTED_TORRSERVE_PASSWORD)) {
                            try {
                                this[ENCRYPTED_TORRSERVE_PASSWORD] =
                                    cipher.encrypt(password.encodeToByteArray())
                            } catch (_: Exception) {
                                Log.w(
                                    "PlaybackPreferences",
                                    "Could not migrate TorrServe password. Enter it again.",
                                )
                            }
                        }
                    }.toPreferences()

                override suspend fun cleanUp() = Unit
            }

        @Synchronized
        fun get(
            context: Context,
            name: String,
            cipher: KeystoreCipher = KeystoreCipher(TORRSERVE_KEY_ALIAS),
        ): PlaybackPreferencesDataStore {
            val appContext = context.applicationContext
            val file = appContext.preferencesDataStoreFile(name)
            return instances.getOrPut(file) {
                PlaybackPreferencesDataStore(
                    PreferenceDataStoreFactory.create(
                        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
                        migrations = listOf(
                            SharedPreferencesMigration(appContext, name),
                            passwordMigration(cipher),
                        ),
                        scope = scope,
                        produceFile = { file },
                    ),
                )
            }
        }
    }
}
