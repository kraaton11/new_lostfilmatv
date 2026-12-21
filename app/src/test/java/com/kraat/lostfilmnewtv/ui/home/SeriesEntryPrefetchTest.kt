package com.kraat.lostfilmnewtv.ui.home

import com.kraat.lostfilmnewtv.data.repository.SeriesEntryCache
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SeriesEntryPrefetchTest {
    @Test
    fun scrollingSkipsRequestsAndLeavingCancelsStartedRequest() = runTest {
        val calls = mutableListOf<String>()
        var cancelled = false
        val prefetch = SeriesEntryPrefetch(this) {
            calls += it
            try {
                awaitCancellation()
            } finally {
                cancelled = true
            }
        }
        prefetch.focus("first")
        advanceTimeBy(699)
        prefetch.focus("second")
        advanceTimeBy(700)
        assertTrue(calls.isEmpty())
        runCurrent()
        assertEquals(listOf("second"), calls)
        prefetch.focus(null)
        runCurrent()
        assertTrue(cancelled)
    }

    @Test
    fun openingDuringPrefetchSharesRequestAndRespectsExpiryAndSession() = runTest {
        val cache = SeriesEntryCache { testScheduler.currentTime }
        val key = SeriesEntryCache.Key("series", 1, true)
        val gate = CompletableDeferred<String>()
        var calls = 0
        suspend fun load(): String {
            calls++
            return gate.await()
        }
        val prefetch = SeriesEntryPrefetch(this) { cache.resolve(key, ::load) }
        prefetch.focus(key.url)
        advanceTimeBy(701)
        assertEquals(1, calls)
        prefetch.opening(key.url)
        prefetch.focus(null)
        val opened = async { cache.resolve(key, ::load) }
        runCurrent()
        gate.complete("episode")
        assertEquals("episode", opened.await())
        advanceTimeBy(299_999)
        assertEquals("episode", cache.resolve(key, ::load))
        assertEquals(1, calls)
        advanceTimeBy(1)
        cache.resolve(key, ::load)
        cache.resolve(key.copy(sessionRevision = 2), ::load)
        assertEquals(3, calls)
    }

    @Test
    fun earlyClickCancelsTimerAndMissingEpisodeIsNotCached() = runTest {
        val prefetch = SeriesEntryPrefetch(this) { throw AssertionError("Unexpected prefetch") }
        prefetch.focus("series")
        prefetch.opening("series")
        advanceTimeBy(701)
        val cache = SeriesEntryCache { 0L }
        val key = SeriesEntryCache.Key("series", 1, true)
        assertNull(cache.resolve(key) { null })
        assertEquals("episode", cache.resolve(key) { "episode" })
    }
}
