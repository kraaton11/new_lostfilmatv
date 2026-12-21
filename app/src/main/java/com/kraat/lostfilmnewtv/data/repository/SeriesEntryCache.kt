package com.kraat.lostfilmnewtv.data.repository

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val ENTRY_TTL_MS = 5 * 60 * 1000L
private const val MAX_ENTRIES = 32

internal class SeriesEntryCache(private val clock: () -> Long) {
    data class Key(val url: String, val sessionRevision: Long, val authenticated: Boolean)

    private class Entry {
        val mutex = Mutex()
        var episode: String? = null
        var savedAt = 0L
    }

    private val entries = linkedMapOf<Key, Entry>()

    // ОК ждёт предзагрузку только своего сериала.
    suspend fun resolve(key: Key, load: suspend () -> String?): String? {
        val entry = synchronized(entries) {
            entries.getOrPut(key) {
                if (entries.size >= MAX_ENTRIES) entries.remove(entries.keys.first())
                Entry()
            }
        }
        return entry.mutex.withLock {
            if (entry.episode != null && clock() - entry.savedAt in 0 until ENTRY_TTL_MS) {
                return@withLock entry.episode
            }
            entry.episode = null
            val episode = load() ?: return@withLock null
            currentCoroutineContext().ensureActive()
            entry.episode = episode
            entry.savedAt = clock()
            episode
        }
    }
}
