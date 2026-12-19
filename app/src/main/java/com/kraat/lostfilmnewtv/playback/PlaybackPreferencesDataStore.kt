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
import java.security.GeneralSecurityException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.retry
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Обёртка над DataStore с синхронным снимком в памяти и подтверждаемой записью.
 *
 * Чтения ([get]) берут значение из снимка и никогда не блокируют поток и не ходят
 * в IO: пока снимок ещё не загружен, возвращается отсутствующее значение (вызывающий
 * код подставит дефолт). Корректное чтение до загрузки снимка гарантируется тем, что
 * приложение ждёт [awaitInitialRead] перед показом UI, а фоновые воркеры — через
 * `LostFilmApplication.awaitSettings()`.
 *
 * Записи ([update]) приостанавливаются до фактической записи на диск, делают не более
 * [MAX_UPDATE_ATTEMPTS] попыток и при неуспехе откатывают снимок к предыдущему
 * сохранённому состоянию.
 */
internal class PlaybackPreferencesDataStore(private val store: DataStore<Preferences>) {
    val data = store.data

    private val snapshot = MutableStateFlow<Preferences?>(null)

    private val initializationMutex = Mutex()
    private val updateMutex = Mutex()

    // Снимок ведём сами, без коллектора: в приложении один инстанс стора на файл
    // и внешних записей нет, а коллектор создавал гонку «старая эмиссия затирает
    // оптимистичную». Загружается в awaitInitialRead(), обновляется в update().

    suspend fun awaitInitialRead(): Preferences = initializationMutex.withLock {
        snapshot.value ?: data.retry(2) { failure ->
            val transient = failure is IOException && failure !is CorruptionException
            if (transient) delay(100)
            transient
        }.first().also { snapshot.value = it }
    }

    suspend fun awaitSnapshot(): Preferences = snapshot.value ?: awaitInitialRead()

    /** Последний загруженный снимок или `null`, если загрузка ещё не завершилась. */
    fun peekSnapshot(): Preferences? = snapshot.value

    operator fun <T> get(key: Preferences.Key<T>): T? = snapshot.value?.get(key)

    suspend fun update(change: MutablePreferences.() -> Unit): Result<Unit> = updateMutex.withLock {
        val previous = snapshot.value ?: awaitInitialRead()
        val updated = previous.toMutablePreferences().apply(change).toPreferences()
        // Оптимистично показываем новое значение синхронным чтениям, но запись
        // на диск всё равно подтверждаем ниже; при неудаче откатываем снимок.
        snapshot.value = updated
        var lastFailure: IOException? = null
        try {
            for (attempt in 0 until MAX_UPDATE_ATTEMPTS) {
                try {
                    store.updateData { updated }
                    return@withLock Result.success(Unit)
                } catch (failure: IOException) {
                    lastFailure = failure
                    if (attempt < MAX_UPDATE_ATTEMPTS - 1) {
                        Log.w(
                            TAG,
                            "Could not persist settings. " +
                                "Retrying attempt ${attempt + 2}/$MAX_UPDATE_ATTEMPTS.",
                            failure,
                        )
                        delay(RETRY_DELAYS_MS[attempt])
                    }
                }
            }
        } catch (failure: CancellationException) {
            snapshot.value = previous
            throw failure
        }
        snapshot.value = previous
        Log.e(
            TAG,
            "Could not persist settings after $MAX_UPDATE_ATTEMPTS attempts.",
            lastFailure,
        )
        Result.failure(lastFailure ?: IOException("Could not persist settings"))
    }

    companion object {
        private const val TAG = "PlaybackPreferences"
        private const val MAX_UPDATE_ATTEMPTS = 3
        private val RETRY_DELAYS_MS = listOf(200L, 400L)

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
                            } catch (_: GeneralSecurityException) {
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
