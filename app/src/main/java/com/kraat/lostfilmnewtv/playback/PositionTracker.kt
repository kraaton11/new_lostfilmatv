package com.kraat.lostfilmnewtv.playback

import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeTrace

private const val MIN_POSITION_MS = 30_000
private const val COMPLETED_FRACTION = 0.95

internal class PositionTracker(
    private val lastIndex: Int,
    private val restart: Boolean,
    private val trace: TorrServeTrace? = null,
    private val save: (Int, Long, Long) -> Unit,
) {
    private var finished = false

    fun finish(code: Int, index: Int, position: Int, duration: Int): Boolean {
        if (finished || index !in 0..lastIndex) return false
        finished = true
        val ended = index == lastIndex && vimuCompleted(code, position, duration)
        if (ended) {
            save(index, 0, duration.toLong())
        } else if (code == 0 && position > 0 && duration >= 0) {
            saveInterruption(index, position, duration)
        } else {
            trace?.event("Position: skipped, no valid interruption or completion")
        }
        return ended
    }

    private fun saveInterruption(index: Int, position: Int, duration: Int) {
        // ViMu can return only url and position when a playlist is interrupted.
        val saved = when {
            duration > 0 && position >= duration * COMPLETED_FRACTION -> 0
            position >= MIN_POSITION_MS -> position
            restart && index == 0 -> 0
            else -> {
                trace?.event("Position: skipped, below threshold")
                return
            }
        }
        save(index, saved.toLong(), duration.toLong())
    }
}
