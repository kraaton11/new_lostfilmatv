package com.kraat.lostfilmnewtv.platform.torrserve

import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AdaptivePrefixTest {
    private val mib = 1024L * 1024

    @Test
    fun fastStreamReadsTheFullPrefix() = runTest {
        val trace = TorrServeTrace()
        val prefix = AdaptivePrefix(trace)
        prefix.prepare {
            prefix.consumed(2 * mib)
            delay(4900)
            prefix.consumed(4 * mib)
        }
        assertEquals(4900L, currentTime)
        assertFalse(trace.snapshot().any { "early start" in it })
    }

    @Test
    fun twoMiBAllowsStartAfterFiveSeconds() = runTest {
        val prefix = AdaptivePrefix(null)
        prefix.prepare {
            prefix.consumed(2 * mib)
            awaitCancellation()
        }
        assertEquals(5000L, currentTime)
    }

    @Test
    fun oneMiBAllowsStartOnlyAfterTenSeconds() = runTest {
        val trace = TorrServeTrace()
        val prefix = AdaptivePrefix(trace)
        prefix.prepare {
            prefix.consumed(mib)
            awaitCancellation()
        }
        assertEquals(10000L, currentTime)
        assertTrue(trace.snapshot().any { "minimumMiB=1" in it })
    }

    @Test
    fun waitsForActualPrefixEvenWhenServerCacheIsFull() = runTest {
        val trace = TorrServeTrace()
        val prefix = AdaptivePrefix(trace)
        val milestones = BufferMilestones(trace)
        prefix.prepare {
            milestones.observe(StreamProgress.Stats(0, cachedBytes = 0))
            assertEquals(1, trace.snapshot().size)
            repeat(2) { milestones.observe(StreamProgress.Stats(1, cachedBytes = 8 * mib)) }
            prefix.consumed(mib - 1)
            delay(15000)
            prefix.consumed(mib)
            awaitCancellation()
        }
        assertEquals(15000L, currentTime)
        assertEquals(1, trace.snapshot().count { "first active peer" in it })
        assertEquals(1, trace.snapshot().count { "first cached bytes" in it })
    }

    @Test(expected = IOException::class)
    fun failedReadIsNotAnEarlyStart() = runTest {
        val prefix = AdaptivePrefix(null)
        prefix.prepare {
            prefix.consumed(mib)
            delay(6000)
            throw IOException("Connection lost")
        }
    }
}
