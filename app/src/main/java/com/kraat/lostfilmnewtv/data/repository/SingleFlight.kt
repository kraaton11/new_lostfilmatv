package com.kraat.lostfilmnewtv.data.repository

import com.kraat.lostfilmnewtv.data.network.RequestDemand
import com.kraat.lostfilmnewtv.data.network.RequestPriority
import com.kraat.lostfilmnewtv.data.network.lostFilmAdmission
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class SingleFlight<K, V> {
    private class Flight<V> {
        val consumers = CopyOnWriteArrayList<RequestDemand>()
        val demand = RequestDemand {
            consumers.minOfOrNull { it.priority() } ?: RequestPriority.Background
        }
        lateinit var result: Deferred<V>
    }

    private val flights = mutableMapOf<K, Flight<V>>()

    suspend fun read(key: K, load: suspend () -> V): V {
        val context = currentCoroutineContext()
        context.ensureActive()
        val consumer = context[RequestDemand] ?: RequestDemand.user
        val flight = synchronized(flights) {
            val existing = flights[key]?.takeUnless {
                it.result.isCompleted || it.result.isCancelled
            }
            val current = existing ?: Flight<V>().also { fresh ->
                // The consumers jointly own this job. No parent tied to the first caller.
                val scope = object : CoroutineScope {
                    override val coroutineContext = context.minusKey(Job) + fresh.demand
                }
                fresh.result = scope.async(start = CoroutineStart.LAZY) { load() }
                flights[key] = fresh
                fresh.result.invokeOnCompletion {
                    synchronized(flights) { flights.remove(key, fresh) }
                }
            }
            current.consumers.add(consumer)
            current
        }
        try {
            lostFilmAdmission.reconsider()
            return flight.result.await()
        } finally {
            val last = synchronized(flights) {
                flight.consumers.remove(consumer)
                if (flight.consumers.isEmpty()) flights.remove(key, flight) else false
            }
            if (last) flight.result.cancel()
        }
    }
}
