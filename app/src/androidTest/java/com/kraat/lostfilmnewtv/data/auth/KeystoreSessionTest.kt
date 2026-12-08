package com.kraat.lostfilmnewtv.data.auth

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import com.kraat.lostfilmnewtv.data.model.LostFilmSession
import com.kraat.lostfilmnewtv.data.security.KeystoreCipher
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class KeystoreSessionTest {
    @Test
    fun sessionCanBeReadWithItsKeyAndRecoversAfterKeyLoss() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val id = UUID.randomUUID().toString()
        val directory = app.noBackupFilesDir.resolve(id)
        val context = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir(): File = directory
            override fun deleteSharedPreferences(name: String): Boolean = false
        }
        val cipher = KeystoreCipher("lostfilm.test.$id")
        val session = LostFilmSession(emptyList())
        try {
            EncryptedSessionStore(context, cipher).save(session)
            assertEquals(session, EncryptedSessionStore(context, cipher).read())

            cipher.reset()
            val reopened = EncryptedSessionStore(context, cipher)
            assertNull(reopened.read())
            assertFalse(directory.resolve("lostfilm_session.enc").exists())

            reopened.save(session)
            assertEquals(session, EncryptedSessionStore(context, cipher).read())
        } finally {
            cipher.reset()
            directory.deleteRecursively()
        }
    }
}
