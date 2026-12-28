package com.kraat.lostfilmnewtv.data.network

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class RequestAdmissionTest {
    @Test
    fun reservesCapacityPromotesSelectedSectionAndDrainsBackground() = runTest {
        val gate = RequestAdmission()
        val order = mutableListOf<Int>()
        val release = List(12) { CompletableDeferred<Unit>() }
        var active = 0
        var peak = 0
        var selected = false
        fun submit(index: Int, demand: RequestDemand) = launch(demand) {
            gate.execute {
                order.add(index)
                peak = maxOf(peak, ++active)
                release[index].await()
                active--
            }
        }
        repeat(6) { submit(it, RequestDemand.background) }
        submit(
            6,
            RequestDemand {
                if (selected) RequestPriority.Screen else RequestPriority.Background
            },
        )
        testScheduler.runCurrent()
        assertEquals((0..4).toList(), order)
        selected = true
        gate.reconsider()
        testScheduler.runCurrent()
        assertEquals(6, order.last())
        submit(7, RequestDemand { RequestPriority.Screen })
        submit(8, RequestDemand.preview)
        submit(9, RequestDemand.user)
        submit(10, RequestDemand.user)
        testScheduler.runCurrent()
        assertEquals(listOf(7, 9), order.takeLast(2))
        release[0].complete(Unit)
        testScheduler.runCurrent()
        assertEquals(10, order.last())
        release.forEach { it.complete(Unit) }
        testScheduler.advanceUntilIdle()
        assertEquals(8, peak)
        assertEquals((0..10).toList(), order.sorted())
        assertEquals(0, active)
    }

    @Test
    fun backgroundMakesProgressEvenWithQueuedUserRequests() = runTest {
        val gate = RequestAdmission()
        val start = CompletableDeferred<Unit>()
        val order = mutableListOf<Int>()
        repeat(8) { launch { gate.execute { start.await() } } }
        launch(RequestDemand.background) { gate.execute { order.add(-1) } }
        repeat(12) { index -> launch { gate.execute { order.add(index) } } }
        testScheduler.runCurrent()
        start.complete(Unit)
        testScheduler.advanceUntilIdle()
        assertEquals(8, order.indexOf(-1))
        assertEquals(13, order.size)
    }
}
