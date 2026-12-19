package com.kraat.lostfilmnewtv.playback

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackPreferencesDataStoreTest {

    private val key = stringPreferencesKey("test_key")

    @Test
    fun update_failureRetriesExactlyThreeTimesThenRollsBackSnapshot() = runTest {
        val store = FakePreferencesDataStore(failuresBeforeSuccess = Int.MAX_VALUE)
        val prefs = PlaybackPreferencesDataStore(store)
        prefs.awaitInitialRead()

        val result = prefs.update { this[key] = "value" }

        assertFalse(result.isSuccess)
        assertEquals(3, store.updateDataCalls.get())
        // Снапшот откачен к предыдущему состоянию: записи нет.
        assertEquals(null, prefs[key])
        assertEquals(null, prefs.peekSnapshot()?.get(key))
    }

    @Test
    fun update_transientFailures_succeedOnThirdAttemptAndKeepValue() = runTest {
        val store = FakePreferencesDataStore(failuresBeforeSuccess = 2)
        val prefs = PlaybackPreferencesDataStore(store)
        prefs.awaitInitialRead()

        val result = prefs.update { this[key] = "value" }

        assertTrue(result.isSuccess)
        assertEquals(3, store.updateDataCalls.get())
        assertEquals("value", prefs[key])
    }

    @Test
    fun update_rapidSequentialChanges_allAppliedInOrder() = runTest {
        val store = FakePreferencesDataStore(failuresBeforeSuccess = 0)
        val prefs = PlaybackPreferencesDataStore(store)
        prefs.awaitInitialRead()

        repeat(20) { index ->
            val result = prefs.update { this[key] = "value-$index" }
            assertTrue(result.isSuccess)
        }

        assertEquals("value-19", prefs[key])
        assertEquals(20, store.updateDataCalls.get())
    }

    @Test
    fun update_afterFailure_nextSuccessfulUpdateStillWorks() = runTest {
        val store = FakePreferencesDataStore(failuresBeforeSuccess = Int.MAX_VALUE)
        val prefs = PlaybackPreferencesDataStore(store)
        prefs.awaitInitialRead()

        val failed = prefs.update { this[key] = "broken" }
        assertFalse(failed.isSuccess)
        assertEquals(null, prefs[key])

        store.failuresBeforeSuccess = 0
        val recovered = prefs.update { this[key] = "recovered" }

        assertTrue(recovered.isSuccess)
        assertEquals("recovered", prefs[key])
    }

    @Test
    fun update_cancelledDuringRetryDelay_restoresPreviousSnapshot() = runTest {
        val store = FakePreferencesDataStore(failuresBeforeSuccess = 1)
        val prefs = PlaybackPreferencesDataStore(store)
        prefs.awaitInitialRead()

        val write = launch {
            prefs.update { this[key] = "updated" }
        }
        runCurrent()
        assertEquals("updated", prefs.peekSnapshot()?.get(key))

        write.cancelAndJoin()

        assertEquals(null, prefs[key])
        assertEquals(null, prefs.peekSnapshot()?.get(key))
    }

    @Test
    fun get_beforeInitialRead_returnsNullWithoutBlocking() = runTest {
        val store = FakePreferencesDataStore(failuresBeforeSuccess = 0)
        val prefs = PlaybackPreferencesDataStore(store)

        // Снимок ещё не загружен: чтение не блокируется и не ходит в IO.
        assertEquals(null, prefs.peekSnapshot())
        assertEquals(null, prefs[key])
        assertEquals(0, store.updateDataCalls.get())

        prefs.awaitInitialRead()
        assertEquals(emptyPreferences(), prefs.peekSnapshot())
    }
}

private class FakePreferencesDataStore(@Volatile var failuresBeforeSuccess: Int) :
    DataStore<Preferences> {
    val updateDataCalls = AtomicInteger(0)
    private val state = MutableStateFlow<Preferences>(emptyPreferences())

    override val data: Flow<Preferences> = state

    override suspend fun updateData(
        transform: suspend (t: Preferences) -> Preferences,
    ): Preferences {
        val attempt = updateDataCalls.incrementAndGet()
        if (attempt <= failuresBeforeSuccess) {
            throw IOException("simulated write failure #$attempt")
        }
        val updated = transform(state.value)
        state.value = updated
        return updated
    }
}
