package com.kraat.lostfilmnewtv.data.repository

import com.kraat.lostfilmnewtv.data.model.ReleaseSummary
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull

private const val FAVORITE_BATCH_MS = 350L

// One refresh owns this accumulator. Signals may coalesce, episodes never do.
internal class FavoriteReleaseBatch {
    private val items = linkedMapOf<String, ReleaseSummary>()
    private val dates = ConcurrentHashMap<String, LocalDate>()
    private val changes = Channel<Unit>(Channel.CONFLATED)
    private val finished = CompletableDeferred<Unit>()
    private var count = 0
    private val first = CompletableDeferred<AllFavoriteReleasesFetch?>()

    fun date(item: ReleaseSummary): LocalDate = dates.computeIfAbsent(item.releaseDateRu) {
        parseFavoriteReleaseDate(item.releaseDateRu) ?: LocalDate.MIN
    }

    fun confirmed(item: ReleaseSummary, today: LocalDate): Boolean =
        item.releaseDateRu.isBlank() || date(item).let { it != LocalDate.MIN && it < today }

    fun add(episodes: List<ReleaseSummary>, total: Int, today: LocalDate) {
        val confirmed = episodes.filter { confirmed(it, today) }
        synchronized(items) {
            val size = items.size
            count = total
            confirmed.forEach { items.putIfAbsent(it.detailsUrl, it) }
            if (items.size == size) return
            if (size == 0) first.complete(snapshot()) else changes.trySend(Unit)
        }
    }

    fun snapshot(): AllFavoriteReleasesFetch = synchronized(items) {
        AllFavoriteReleasesFetch(items.values.toList(), count, isComplete = false)
    }

    fun finish() {
        first.complete(null)
        finished.complete(Unit)
        changes.close()
    }

    suspend fun publish(onPartial: suspend (AllFavoriteReleasesFetch) -> Unit) {
        val initial = first.await() ?: return
        onPartial(initial)
        var published = initial.allItems.size
        while (withTimeoutOrNull(FAVORITE_BATCH_MS) { finished.await() } == null) {
            if (changes.receiveCatching().isClosed || finished.isCompleted) return
            val next = snapshot()
            if (next.allItems.size > published) {
                onPartial(next)
                published = next.allItems.size
            }
        }
    }
}
