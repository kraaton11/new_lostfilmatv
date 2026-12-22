package com.kraat.lostfilmnewtv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PositionTrackerTest {
    private val writes = mutableListOf<Pair<Int, Long>>()

    private fun tracker(start: Int = 0, restart: Boolean = false) =
        PositionTracker(1, start, restart) { index, position, _ -> writes += index to position }

    @Test
    fun resumeOffsetAndClock() {
        val entry =
            ViewingPosition("/movies/test/", "Test", "", null, null, 1395000, 2700000, false)
        assertEquals(1390000, entry.startFrom)
        assertEquals("23:15", playbackTime(entry.position))
        assertEquals("01:23:15", playbackTime(4995000))
        assertEquals(0, entry.copy(position = 3000).startFrom)
    }

    @Test
    fun thresholdPauseAndCheckpointsDoNotWriteEveryEvent() {
        val tracker = tracker()
        tracker.sample(0, 29999, 100000, 1, false)
        assertTrue(writes.isEmpty())
        tracker.sample(0, 30000, 100000, 2, false)
        tracker.sample(0, 41000, 100000, 11002, false)
        tracker.sample(0, 42000, 100000, 12002, false)
        repeat(3) { tracker.sample(0, 31000, 100000, 13000, true) }
        assertEquals(listOf(0 to 30000L, 0 to 42000L, 0 to 31000L), writes)
    }

    @Test
    fun badStartupAndZeroExitDoNotOverwriteResume() {
        val tracker = tracker(50000)
        tracker.sample(0, 0, 100000, 1, false)
        tracker.sample(0, 2000, 100000, 2, false)
        tracker.sample(0, 52000, -1, 3, false)
        assertFalse(tracker.finish(0, 0, 0, -1))
        assertTrue(writes.isEmpty())
    }

    @Test
    fun restartClearsOnlyOnConfirmedPlayback() {
        val tracker = tracker(restart = true)
        tracker.sample(0, 0, 100000, 1, false)
        assertTrue(writes.isEmpty())
        tracker.sample(0, 500, 100000, 2, false)
        tracker.sample(0, 32000, 100000, 16000, false)
        assertEquals(listOf(0 to 0L, 0 to 32000L), writes)
    }

    @Test
    fun manualSwitchFlushesEachEpisodeAndExitCanSeekBack() {
        val tracker = tracker()
        tracker.sample(0, 41000, 100000, 1, false)
        tracker.sample(0, 44000, 100000, 3001, false)
        tracker.sample(1, 50000, 100000, 3500, false)
        assertFalse(tracker.finish(0, 1, 36000, 100000))
        assertEquals(listOf(0 to 41000L, 0 to 44000L, 1 to 50000L, 1 to 36000L), writes)
    }

    @Test
    fun automaticTransitionAndLastEofClearIndependently() {
        val tracker = tracker()
        tracker.sample(0, 94999, 100000, 1, false)
        tracker.sample(0, 95000, 100000, 2, false)
        tracker.sample(1, 1000, 100000, 3, false)
        assertTrue(tracker.finish(2, 1, 99900, 100000))
        assertFalse(tracker.finish(2, 1, 99900, 100000))
        assertEquals(listOf(0 to 94999L, 0 to 0L, 1 to 0L), writes)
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
