package com.kraat.lostfilmnewtv.playback

import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeTrace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PositionTrackerTest {
    private val writes = mutableListOf<Pair<Int, Long>>()

    @Test
    fun returnDiagnosticsKeepMissingExtrasDistinctFromZeroAndIsolateAttempts() {
        val trace = TorrServeTrace.startPlayback()
        trace.vimuLaunching(5000)
        trace.vimuReturned(4, -1, null, null)
        val failed = trace.snapshot().last()
        assertTrue("code=4, item=unknown" in failed)
        assertTrue("positionMs=missing, durationMs=missing" in failed)
        assertTrue(Regex("elapsedMs=[0-9]+").containsMatchIn(failed))
        val next = TorrServeTrace.startPlayback()
        trace.event("late callback")
        next.vimuReturned(0, 1, 15000, 0)
        PositionTracker(1, false, next) { _, _, _ -> error("unexpected save") }
            .finish(0, 1, 15000, 0)
        val report = TorrServeTrace.report().joinToString()
        assertTrue("code=0, item=2" in report)
        assertTrue("positionMs=15000, durationMs=0" in report)
        assertTrue("below threshold" in report)
        assertFalse("late callback" in report)
    }

    private fun tracker(restart: Boolean = false) =
        PositionTracker(1, restart) { index, position, _ -> writes += index to position }

    @Test
    fun playlistExitWithoutDurationKeepsPositionWithoutGuessingCompletion() {
        assertFalse(tracker().finish(0, 1, 42000, 0))
        assertEquals(listOf(1 to 42000L), writes)
    }

    @Test
    fun resumeOffsetAndClock() {
        val entry =
            ViewingPosition("/movies/test/", "Test", "", null, null, 1395000, 2700000, false)
        assertEquals(null, entry.copy(duration = 0).fraction)
        assertEquals(1390000, entry.startFrom)
        assertEquals("23:15", playbackTime(entry.position))
        assertEquals("01:23:15", playbackTime(4995000))
        assertEquals(0, entry.copy(position = 3000).startFrom)
    }

    @Test
    fun thresholdAndCompletionRequireValidPosition() {
        assertFalse(tracker().finish(0, 0, 29999, 100000))
        assertFalse(tracker().finish(0, 0, 0, 0))
        assertFalse(tracker().finish(0, 0, 52000, -1))
        assertTrue(writes.isEmpty())
        assertFalse(tracker().finish(0, 0, 30000, 100000))
        assertFalse(tracker().finish(0, 1, 94999, 100000))
        assertFalse(tracker().finish(0, 1, 95000, 100000))
        assertEquals(listOf(0 to 30000L, 1 to 94999L, 1 to 0L), writes)
    }

    @Test
    fun restartClearsOnlyOnConfirmedPlaybackOfFirstItem() {
        tracker(restart = true).finish(0, 0, 0, 0)
        tracker(restart = true).finish(0, 1, 500, 100000)
        assertTrue(writes.isEmpty())
        tracker(restart = true).finish(0, 0, 500, 100000)
        assertEquals(listOf(0 to 0L), writes)
    }

    @Test
    fun onlyConfirmedLastEpisodeCanBeMarkedOnce() {
        assertFalse(tracker().finish(1, 0, 0, 0))
        assertFalse(tracker().finish(2, 1, 99900, 0))
        assertTrue(writes.isEmpty())
        val tracker = tracker()
        assertTrue(tracker.finish(2, 1, 99900, 100000))
        assertFalse(tracker.finish(2, 1, 99900, 100000))
        assertEquals(listOf(1 to 0L), writes)
    }

    @Test
    fun resultWithoutSessionUsesOnlyKnownItemAndValidEof() {
        assertFalse(tracker().finish(4, 1, 50000, 100000))
        assertFalse(tracker().finish(2, 1, 50000, 100000))
        assertFalse(tracker().finish(0, -1, 50000, 100000))
        assertTrue(writes.isEmpty())
        assertFalse(tracker().finish(0, 0, 50000, 100000))
        assertTrue(tracker().finish(1, 1, 0, 0))
        assertEquals(listOf(0 to 50000L, 1 to 0L), writes)
    }
}
