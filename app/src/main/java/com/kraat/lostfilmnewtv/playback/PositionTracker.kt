package com.kraat.lostfilmnewtv.playback

private const val CHECKPOINT_MS = 12_000L
private const val MIN_POSITION_MS = 30_000L
private const val SEEK_TOLERANCE_MS = 2_000L
private const val COMPLETED_FRACTION = 0.95

internal class PositionTracker(
    private val lastIndex: Int,
    private val startFrom: Int,
    private val restart: Boolean,
    private val save: (Int, Long, Long) -> Unit,
) {
    private data class Sample(val index: Int, val position: Long, val duration: Long)

    private var latest: Sample? = null
    private var written: Sample? = null
    private var checkpoint = 0L
    private var first = true
    private var finished = false

    fun sample(index: Int, position: Long, duration: Long, time: Long, paused: Boolean) {
        if (finished || index !in 0..lastIndex || minOf(position, duration) <= 0) return
        if (first && index == 0 && position < startFrom - SEEK_TOLERANCE_MS) return
        if (index != latest?.index) {
            flush()
            written = null
        }
        val startingOver = first && restart && index == 0
        first = false
        latest = Sample(index, position, duration)
        val due = written == null || time - checkpoint >= CHECKPOINT_MS
        if (startingOver || paused || due) {
            flush(startingOver)
            checkpoint = time
        }
    }

    private fun flush(restarting: Boolean = false) {
        val value = latest ?: return
        val position = when {
            value.position >= value.duration * COMPLETED_FRACTION -> 0L
            value.position >= MIN_POSITION_MS -> value.position
            restarting || written != null -> 0L
            else -> return
        }
        val next = value.copy(position = position)
        if (next != written) save(next.index, position, next.duration)
        written = next
    }

    fun finish(code: Int, index: Int, position: Int, duration: Int): Boolean {
        if (finished) return false
        val known = index in 0..lastIndex
        val ended = index == lastIndex && vimuCompleted(code, position, duration)
        if (ended) {
            if (latest?.index != index) flush()
            if (written?.index != index || written?.position != 0L) {
                save(index, 0, duration.toLong())
            }
        } else {
            if (known && code == 0) {
                sample(index, position.toLong(), duration.toLong(), 0, true)
            }
            flush()
        }
        finished = true
        return ended
    }
}
