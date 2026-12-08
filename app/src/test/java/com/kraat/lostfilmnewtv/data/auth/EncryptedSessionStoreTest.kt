package com.kraat.lostfilmnewtv.data.auth

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.data.model.LostFilmSession
import com.kraat.lostfilmnewtv.data.security.KeystoreCipher
import com.kraat.lostfilmnewtv.data.security.testKeystoreCipher
import java.security.KeyStoreException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EncryptedSessionStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val file = context.noBackupFilesDir.resolve("lostfilm_session.enc")
    private val session = LostFilmSession(emptyList())

    @Test
    fun sessionAndExpirationSurviveReopeningUntilLogout() = runBlocking {
        val cipher = testKeystoreCipher()
        val store = EncryptedSessionStore(context, cipher)
        store.save(session)
        store.markExpired()

        val reopened = EncryptedSessionStore(context, cipher)
        assertEquals(session, reopened.read())
        assertTrue(reopened.isExpired())
        reopened.clear()
        assertNull(EncryptedSessionStore(context, cipher).read())
        assertFalse(file.exists())
    }

    @Test
    fun brokenKeystoreClearsSessionAndRequestsKeyDeletion() = runBlocking {
        EncryptedSessionStore(context, testKeystoreCipher()).save(session)
        var reset = false
        val broken = KeystoreCipher(
            key = { throw KeyStoreException("Unavailable") },
            deleteKey = {
                reset = true
                throw KeyStoreException("Unavailable")
            },
        )

        val reopened = EncryptedSessionStore(context, broken)
        assertNull(reopened.read())
        assertFalse(reopened.isExpired())
        assertTrue(reset)
        assertFalse(file.exists())
        EncryptedSessionStore(context, testKeystoreCipher()).save(session)
        assertEquals(session, EncryptedSessionStore(context, testKeystoreCipher()).read())
    }
}
