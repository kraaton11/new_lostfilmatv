package com.kraat.lostfilmnewtv.playback

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.data.db.ProgressDatabase
import com.kraat.lostfilmnewtv.data.db.ProgressEntity
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ViewingProgressTest {
    @Test
    fun durablePerEpisodeProgressSurvivesMirrorAndPreferenceChanges() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "resume-${System.nanoTime()}"
        fun open() = Room.databaseBuilder(context, ProgressDatabase::class.java, name).build()
        val prefs = PlaybackPreferencesStore(context, name)
        prefs.awaitInitialRead()
        assertTrue(prefs.readRememberPosition())
        val mirror = LostFilmBaseUrl()
        val first = ProgressEntity(
            "/series/Test/season_1/episode_3/", "Test", "A", 1, 3,
            "SERIES", "", 35000, 100000, 1,
        )
        val second = first.copy(
            path = "/series/Test/season_2/episode_1/",
            season = 2,
            episode = 1,
            position = 44000,
            updated = 3,
        )
        val movie = first.copy(
            path = "/movies/Test/",
            kind = "MOVIE",
            season = null,
            episode = null,
            updated = 2,
        )
        val db = open()
        listOf(movie, second, first).forEach { db.progress().save(it) }
        db.close()

        val reopened = open()
        val dao = reopened.progress()
        val progress = ViewingProgress(dao, prefs, mirror)
        mirror.set("https://www.lostfilm.tv")
        val list = progress.entries.first()
        assertEquals(listOf(second.path, movie.path), list.latest.map { it.key })
        assertEquals(35000L, list["https://www.lostfilm.today${first.path}?x=1"]?.position)
        assertEquals(44000L, list[second.path]?.position)
        assertEquals(mirror.get() + movie.path, list.latest.last().detailsUrl)
        prefs.writeRememberPosition(false).getOrThrow()
        assertTrue(progress.entries.first().latest.isEmpty())
        assertEquals(3, dao.observe().first().size)
        prefs.writeRememberPosition(true).getOrThrow()
        dao.remove(second.path)
        assertEquals(listOf(movie.path, first.path), progress.entries.first().latest.map { it.key })
        dao.clear()
        assertTrue(progress.entries.first().latest.isEmpty())
        reopened.close()
        context.deleteDatabase(name)
        Unit
    }
}
