package com.kraat.lostfilmnewtv.data.network

import coil3.Extras
import coil3.network.NetworkClient
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import com.kraat.lostfilmnewtv.data.repository.SingleFlight
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtworkNetworkClientTest {
    @Test
    fun reservesDataSlotsAndReleasesCancelledTransfers() = runTest {
        val admission = RequestAdmission()
        val starts = mutableListOf<String>()
        val client = client(admission, starts)
        fun submit(url: String, backdrop: Boolean = false) = launch {
            val extras = Extras.Builder().apply { set(IS_BACKDROP, backdrop) }.build()
            client.executeRequest(NetworkRequest(url, extras = extras)) { awaitCancellation() }
        }
        val posters = List(8) { submit("poster$it") }
        val background = submit("background", true)
        testScheduler.runCurrent()
        assertEquals(List(6) { "poster$it" }, starts)
        val screen = launch(RequestDemand { RequestPriority.Screen }) {
            admission.execute {
                starts.add("screen")
                awaitCancellation()
            }
        }
        launch(RequestDemand.user) { admission.execute { starts.add("user") } }
        testScheduler.runCurrent()
        assertEquals(listOf("screen", "user"), starts.takeLast(2))
        screen.cancel()
        posters.first().cancel()
        testScheduler.runCurrent()
        assertEquals("poster6", starts.last())
        posters.forEach { it.cancel() }
        testScheduler.runCurrent()
        assertEquals("background", starts.last())
        background.cancel()
    }

    @Test
    fun mixedTrafficLeavesRoomForOpeningAndRecoversAllSlots() = runTest {
        val starts = mutableListOf<String>()
        val client = client(lostFilmAdmission, starts)
        val favorites = RequestAdmission(limit = 6, reserveSlots = false)
        val release = CompletableDeferred<Unit>()
        val jobs = List(60) {
            launch(RequestDemand.background) {
                favorites.execute { lostFilmAdmission.execute { release.await() } }
            }
        }
        val images = List(20) { index ->
            launch {
                val extras = Extras.Builder().apply { set(IS_BACKDROP, index == 0) }.build()
                client.executeRequest(NetworkRequest("art$index", extras = extras)) {
                    release.await()
                }
            }
        }
        testScheduler.runCurrent()
        assertEquals(listOf("art1"), starts)
        val reads = SingleFlight<Int, Int>()
        val preview = async(RequestDemand.preview) {
            reads.read(1) { lostFilmAdmission.execute { 42 } }
        }
        testScheduler.runCurrent()
        val user = async { reads.read(1) { error("Duplicate") } }
        testScheduler.runCurrent()
        assertTrue(user.isCompleted)
        assertEquals(42, user.await())
        assertEquals(42, preview.await())
        images.drop(1).forEach { it.cancel() }
        release.complete(Unit)
        (jobs + images).forEach { it.join() }
        assertTrue("art0" in starts)
        val finish = CompletableDeferred<Unit>()
        var count = 0
        repeat(8) {
            launch {
                lostFilmAdmission.execute {
                    count++
                    finish.await()
                }
            }
        }
        testScheduler.runCurrent()
        finish.complete(Unit)
        assertEquals(8, count)
    }

    private fun client(admission: RequestAdmission, starts: MutableList<String>) =
        ArtworkNetworkClient(
            object : NetworkClient {
                override suspend fun <T> executeRequest(
                    request: NetworkRequest,
                    block: suspend (NetworkResponse) -> T,
                ): T {
                    starts.add(request.url)
                    return block(NetworkResponse(code = 200))
                }
            },
            admission,
        )
}
