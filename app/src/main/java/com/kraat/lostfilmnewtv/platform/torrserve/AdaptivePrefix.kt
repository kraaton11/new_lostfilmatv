package com.kraat.lostfilmnewtv.platform.torrserve

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeoutOrNull

private const val MIB = 1024L * 1024
private const val STEP_MS = 5000L

// Only bytes consumed from the start of the file count, never server-wide cache counters.
internal class AdaptivePrefix(private val trace: TorrServeTrace?) {
    private val one = CompletableDeferred<Unit>()
    private val two = CompletableDeferred<Unit>()

    fun firstByte() {
        trace?.event("Buffer: first prefix byte")
    }

    fun consumed(bytes: Long) {
        if (bytes >= MIB && !one.isCompleted) one.complete(Unit)
        if (bytes >= 2 * MIB && !two.isCompleted) two.complete(Unit)
    }

    private suspend fun minimumReady(): Int {
        delay(STEP_MS)
        if (withTimeoutOrNull(STEP_MS) { two.await() } != null) return 2
        one.await()
        return if (two.isCompleted) 2 else 1
    }

    suspend fun prepare(read: suspend () -> Unit) = supervisorScope {
        val minimum = async { minimumReady() }
        val full = async { read() }
        try {
            select<Unit> {
                full.onAwait { }
                minimum.onAwait { size ->
                    trace?.event("Buffer: early start, minimumMiB=$size")
                }
            }
        } finally {
            // Cancelling the HTTP read closes its socket even when the next piece stalls.
            full.cancel()
            minimum.cancel()
        }
    }
}
