package com.kraat.lostfilmnewtv.data.auth

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.kraat.lostfilmnewtv.data.model.LostFilmSession
import com.kraat.lostfilmnewtv.data.security.KeystoreCipher
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.GeneralSecurityException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

class EncryptedSessionStore internal constructor(
    private val context: Context,
    private val cipher: KeystoreCipher,
) : SessionStore {
    constructor(context: Context) : this(context, KeystoreCipher("lostfilm.session.v1"))

    @Serializable
    private data class State(val session: LostFilmSession, val expired: Boolean = false)

    private val file by lazy {
        AtomicFile(context.noBackupFilesDir.resolve("lostfilm_session.enc"))
    }
    private val mutex = Mutex()
    private val changesFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val json = Json { ignoreUnknownKeys = true }
    private var loaded = false
    private var state: State? = null

    override suspend fun read(): LostFilmSession? = access { load()?.session }

    override suspend fun isExpired(): Boolean = access { load()?.expired == true }

    override suspend fun save(session: LostFilmSession) = access {
        load()
        val value = State(session)
        val encrypted = try {
            encrypt(value)
        } catch (_: GeneralSecurityException) {
            // A key can become unusable after a successful read. Retry with a fresh key.
            discard()
            try {
                encrypt(value)
            } catch (failure: GeneralSecurityException) {
                discard()
                throw IOException("Could not encrypt LostFilm session", failure)
            }
        }
        persist(value, encrypted)
    }

    override suspend fun markExpired() = access {
        val current = load() ?: return@access
        if (!current.expired) {
            try {
                val expired = current.copy(expired = true)
                persist(expired, encrypt(expired))
            } catch (_: IOException) {
                discard()
            } catch (_: GeneralSecurityException) {
                discard()
            }
        }
    }

    override suspend fun clear() = access {
        load()
        discard()
    }

    override fun changes(): Flow<Unit> = changesFlow

    private suspend fun <T> access(block: () -> T): T =
        withContext(Dispatchers.IO) { mutex.withLock { block() } }

    private fun load(): State? {
        if (loaded) return state
        loaded = true
        discardLegacySession()
        try {
            state = json.decodeFromString<State>(cipher.decrypt(file.readFully()).decodeToString())
        } catch (_: FileNotFoundException) {
            if (file.baseFile.exists()) discard()
        } catch (_: GeneralSecurityException) {
            Log.w(TAG, "Saved session is unreadable. Sign in again.")
            discard()
        } catch (_: SerializationException) {
            Log.w(TAG, "Saved session is unreadable. Sign in again.")
            discard()
        } catch (_: IOException) {
            Log.w(TAG, "Saved session is unreadable. Sign in again.")
            discard()
        } catch (_: IllegalStateException) {
            // KeystoreCipher.getKey(create = false) signals a lost key with
            // IllegalStateException ("Encryption key is missing") — e.g. after
            // cipher.reset() invalidated the alias. Treat it like any other
            // unreadable session: discard the file and let the user sign in again.
            Log.w(TAG, "Saved session is unreadable. Sign in again.")
            discard()
        }
        return state
    }

    private fun discardLegacySession() {
        // Upgrading from AndroidX Security Crypto requires signing in again.
        val legacy = File(context.applicationInfo.dataDir, "shared_prefs/lostfilm_auth_prefs.xml")
        runCatching {
            if ((legacy.exists() || File("${legacy.path}.bak").exists()) &&
                context.deleteSharedPreferences("lostfilm_auth_prefs")
            ) {
                KeystoreCipher("_androidx_security_master_key_").reset()
            }
        }
    }

    private fun encrypt(value: State): ByteArray =
        cipher.encrypt(json.encodeToString(State.serializer(), value).encodeToByteArray())

    private fun persist(value: State, encrypted: ByteArray) {
        val stream = file.startWrite()
        try {
            stream.write(encrypted)
            file.finishWrite(stream)
        } catch (failure: IOException) {
            file.failWrite(stream)
            throw failure
        }
        state = value
        changesFlow.tryEmit(Unit)
    }

    private fun discard() {
        file.delete()
        runCatching { cipher.reset() }
        state = null
        changesFlow.tryEmit(Unit)
    }

    private companion object {
        const val TAG = "EncryptedSessionStore"
    }
}
