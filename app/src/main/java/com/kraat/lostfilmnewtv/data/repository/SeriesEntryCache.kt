package com.kraat.lostfilmnewtv.data.repository

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private const val ENTRY_TTL_MS = 5 * 60 * 1000L
private const val MAX_ENTRIES = 32

internal class SeriesEntryCache(private val clock: () -> Long) {
    data class Key(
        val url: String,
        val sessionRevision: Long,
        val authenticated: Boolean,
        val mirrorRevision: Long = 0,
    )

    private data class Entry(val episode: String, val savedAt: Long)

    private val entries = linkedMapOf<Key, Entry>()
    private val pending = SingleFlight<Key, String?>()

    suspend fun resolve(key: Key, load: suspend () -> String?): String? = pending.read(key) {
        synchronized(entries) {
            val entry = entries[key]
            if (entry != null && clock() - entry.savedAt in 0 until ENTRY_TTL_MS) {
                return@read entry.episode
            }
        }
        val episode = load() ?: return@read null
        currentCoroutineContext().ensureActive()
        synchronized(entries) {
            entries.remove(key)
            if (entries.size >= MAX_ENTRIES) entries.remove(entries.keys.first())
            entries[key] = Entry(episode, clock())
        }
        episode
    }
}
