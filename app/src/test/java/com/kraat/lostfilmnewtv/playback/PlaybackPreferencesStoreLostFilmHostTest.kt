package com.kraat.lostfilmnewtv.playback

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackPreferencesStoreLostFilmHostTest {

    @Test
    fun returnsDefaultWhenUnset() {
        val store = PlaybackPreferencesStore(
            ApplicationProvider.getApplicationContext(),
            "test_lostfilm_host_prefs_unset",
        )
        runBlocking { store.awaitInitialRead() }
        assertEquals("https://www.lostfilm.today", store.readLostFilmBaseUrl())
        assertEquals(true, store.readLostFilmAutomaticMirror())
        runBlocking { store.writeLostFilmBaseUrl("https://www.lostfilm.one") }
        assertEquals(true, store.readLostFilmAutomaticMirror())
        runBlocking { store.writeLostFilmAutomaticMirror(false) }
        assertEquals(false, store.readLostFilmAutomaticMirror())
    }

    @Test
    fun persistsWrittenValueAndResets() {
        val store = PlaybackPreferencesStore(
            ApplicationProvider.getApplicationContext(),
            "test_lostfilm_host_prefs_persist",
        )
        runBlocking { store.awaitInitialRead() }
        runBlocking { store.writeLostFilmBaseUrl("https://mirror.example.com") }
        assertEquals("https://mirror.example.com", store.readLostFilmBaseUrl())

        runBlocking { store.resetLostFilmBaseUrl() }
        assertEquals("https://www.lostfilm.today", store.readLostFilmBaseUrl())
    }
}
