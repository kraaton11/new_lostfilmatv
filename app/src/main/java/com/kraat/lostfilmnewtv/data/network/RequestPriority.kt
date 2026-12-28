package com.kraat.lostfilmnewtv.data.network

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal enum class RequestPriority { User, Screen, Preview, Background }

internal class RequestDemand(val dynamic: Boolean = true, val priority: () -> RequestPriority) :
    AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<RequestDemand> {
        val user = RequestDemand(dynamic = false) { RequestPriority.User }
        val preview = RequestDemand(dynamic = false) { RequestPriority.Preview }
        val background = RequestDemand(dynamic = false) { RequestPriority.Background }
    }
}

// Shared by both clients, before OkHttp's FIFO. Reserve capacity for higher priorities.
internal val lostFilmAdmission = RequestAdmission()

internal class RequestAdmission(
    private val limit: Int = LostFilmConcurrencyLimits.LOSTFILM_MAX_CONCURRENT_REQUESTS,
    private val reserveSlots: Boolean = true,
) {
    private val capacity = RequestPriority.entries.map { Semaphore(limit * 2) }
    private val waiting = mutableListOf<Ticket>()
    private var running = 0

    private class Ticket(val demand: RequestDemand) {
        var bypasses = 0
        val ready = CompletableDeferred<Unit>()
        var admitted = false
    }

    suspend fun <T> execute(block: suspend () -> T): T {
        val demand = currentCoroutineContext()[RequestDemand] ?: RequestDemand.user
        // A shared read must be visible to reconsider() even behind a full poster queue.
        if (reserveSlots && demand.dynamic) return enqueue(demand, block)
        return capacity[demand.priority().ordinal].withPermit { enqueue(demand, block) }
    }

    private suspend fun <T> enqueue(demand: RequestDemand, block: suspend () -> T): T {
        val ticket = synchronized(waiting) {
            Ticket(demand).also { waiting.add(it) }
        }
        return try {
            reconsider()
            ticket.ready.await()
            block()
        } finally {
            synchronized(waiting) {
                if (ticket.admitted) running-- else waiting.remove(ticket)
            }
            reconsider()
        }
    }

    fun reconsider() {
        while (true) {
            val next = synchronized(waiting) {
                if (running >= limit || waiting.isEmpty()) return
                // After a full round even background work may use the next available slot.
                val first = waiting.minBy { rank(it) }
                if (reserveSlots && running >= limit - rank(first)) return
                for (ticket in waiting) {
                    if (ticket === first) break
                    ticket.bypasses++
                }
                waiting.remove(first)
                first.admitted = true
                running++
                first
            }
            next.ready.complete(Unit)
        }
    }

    private fun rank(ticket: Ticket): Int =
        if (ticket.bypasses >= limit) 0 else ticket.demand.priority().ordinal
}
