package com.kraat.lostfilmnewtv.data.repository

import com.kraat.lostfilmnewtv.data.network.RequestDemand
import com.kraat.lostfilmnewtv.data.network.lostFilmAdmission
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SingleFlightTest {
    @Test
    fun onlyLastCancellationStopsSource() = runTest {
        val reads = SingleFlight<String, Int>()
        val stopped = CompletableDeferred<Unit>()
        var calls = 0
        fun consumer() = async {
            reads.read("a") {
                calls++
                try {
                    awaitCancellation()
                } finally {
                    stopped.complete(Unit)
                }
            }
        }
        val first = consumer()
        val second = consumer()
        val third = consumer()
        testScheduler.runCurrent()
        first.cancelAndJoin()
        third.cancelAndJoin()
        assertFalse(stopped.isCompleted)
        assertEquals(1, calls)
        second.cancelAndJoin()
        stopped.await()
        assertEquals(42, reads.read("a") { 42 })
    }

    @Test
    fun oldCompletionCannotRemoveReplacement() = runTest {
        val reads = SingleFlight<String, Int>()
        val cleanup = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
        val old = async {
            reads.read("key") {
                try {
                    awaitCancellation()
                } finally {
                    withContext(NonCancellable) { cleanup.await() }
                    finished.complete(Unit)
                }
            }
        }
        testScheduler.runCurrent()
        old.cancelAndJoin()
        val gate = CompletableDeferred<Int>()
        val replacement = async { reads.read("key") { gate.await() } }
        testScheduler.runCurrent()
        cleanup.complete(Unit)
        finished.await()
        val joined = async { reads.read("key") { error("Duplicate") } }
        testScheduler.runCurrent()
        gate.complete(7)
        assertEquals(7, replacement.await())
        assertEquals(7, joined.await())
    }

    @Test
    fun failureAndSuccessAreNotCached() = runTest {
        val reads = SingleFlight<Int, Int>()
        assertTrue(
            runCatching {
                reads.read(1) { throw IOException() }
            }.exceptionOrNull() is IOException,
        )
        assertEquals(2, reads.read(1) { 2 })
        assertEquals(3, reads.read(1) { 3 })
    }

    @Test
    fun userJoiningQueuedBackgroundReadPromotesIt() = runTest {
        val reads = SingleFlight<Int, Int>()
        val gate = CompletableDeferred<Unit>()
        val background = List(5) {
            async(RequestDemand.background) { lostFilmAdmission.execute { gate.await() } }
        }
        val prefetch = async(RequestDemand.background) {
            reads.read(1) { lostFilmAdmission.execute { 42 } }
        }
        testScheduler.runCurrent()
        assertFalse(prefetch.isCompleted)
        val user = async { reads.read(1) { error("Duplicate") } }
        testScheduler.runCurrent()
        assertTrue(user.isCompleted)
        assertEquals(42, user.await())
        assertEquals(42, prefetch.await())
        gate.complete(Unit)
        background.forEach { it.await() }
    }

    @Test
    fun userCanPromotePrefetchBehindFullPreviewQueue() = runTest {
        val reads = SingleFlight<Int, Int>()
        val release = CompletableDeferred<Unit>()
        val posters = List(16) {
            async(RequestDemand.preview) { lostFilmAdmission.execute { release.await() } }
        }
        testScheduler.runCurrent()
        val prefetch = async(RequestDemand.preview) {
            reads.read(1) { lostFilmAdmission.execute { 42 } }
        }
        testScheduler.runCurrent()
        assertFalse(prefetch.isCompleted)
        val user = async { reads.read(1) { error("Duplicate") } }
        testScheduler.runCurrent()
        val promoted = user.isCompleted
        release.complete(Unit)
        posters.forEach { it.await() }
        assertEquals(42, user.await())
        assertEquals(42, prefetch.await())
        assertTrue("User must use the reserved slot before posters finish", promoted)
    }
}
