package com.kraat.lostfilmnewtv.playback

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.data.db.ProgressDatabase
import com.kraat.lostfilmnewtv.data.db.ProgressEntity
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeTrace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ViewingProgressTest {
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun reportsCompletedWritesAndDisabledProgressWithoutReleaseData() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ProgressDatabase::class.java).build()
        val prefs = PlaybackPreferencesStore(context, "diagnostics-${System.nanoTime()}")
        prefs.awaitInitialRead()
        val details = ReleaseDetails(
            "/private/",
            ReleaseKind.MOVIE,
            "private",
            null,
            null,
            "",
            "",
            fetchedAt = 1,
        )
        val trace = TorrServeTrace()
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val progress = ViewingProgress(db.progress(), prefs, LostFilmBaseUrl())
            suspend fun checkWrite(position: Long, expected: String) {
                progress.save(details, position, 90000, trace)
                withTimeout(5000) {
                    while (!trace.snapshot().last().endsWith("Position: $expected")) delay(10)
                }
            }
            checkWrite(35000, "saved")
            assertEquals(35000L, db.progress().find("/private/")?.position)
            checkWrite(0, "cleared")
            assertEquals(null, db.progress().find("/private/"))
            prefs.writeRememberPosition(false).getOrThrow()
            checkWrite(40000, "disabled")
            assertEquals(null, db.progress().find("/private/"))
            assertTrue(trace.snapshot().none { "private" in it })
        } finally {
            Dispatchers.resetMain()
            db.close()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun removalCanOnlyRestoreLatestRecordDuringFiveSeconds() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ProgressDatabase::class.java).build()
        val prefs = PlaybackPreferencesStore(context, "undo-${System.nanoTime()}")
        val dispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            val dao = db.progress()
            val progress = ViewingProgress(dao, prefs, LostFilmBaseUrl())
            val first = ProgressEntity(
                "/series/Test/season_1/episode_1/", "Test", "A", 1, 1,
                "SERIES", "", 35000, 100000, 1,
            )
            val second = first.copy(path = "/series/Test/season_1/episode_2/", updated = 2)
            dao.save(first)
            dao.save(second)
            withTimeout(10000) {
                progress.remove(second.path)
                val list = progress.entries.first { it.removedKey == second.path }
                assertEquals(first.path, list.latest.single().key)
                dispatcher.scheduler.advanceTimeBy(4999)
                progress.undoRemoval(second.path)
                assertEquals(listOf(second, first), dao.observe().first { it.size == 2 })
                progress.remove(second.path)
                progress.entries.first { it.removedKey == second.path }
                progress.remove(first.path)
                progress.entries.first { it.removedKey == first.path }
                progress.undoRemoval(second.path)
                dispatcher.scheduler.advanceTimeBy(5001)
                progress.undoRemoval(first.path)
                assertTrue(progress.entries.first().latest.isEmpty())
                assertEquals(null, progress.entries.first().removedKey)
            }
        } finally {
            Dispatchers.resetMain()
            db.close()
        }
    }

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
