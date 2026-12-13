package com.kraat.lostfilmnewtv.updates

import android.util.Log
import androidx.work.WorkManager
import com.kraat.lostfilmnewtv.enqueueRefresh
import com.kraat.lostfilmnewtv.scheduleRefresh
import java.util.concurrent.TimeUnit

class AppUpdateBackgroundScheduler(
    private val readMode: suspend () -> UpdateCheckMode,
    private val workManager: WorkManager,
    private val now: () -> Long = { TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) },
) {
    private var lastRequest: Long? = null

    suspend fun syncForCurrentMode() {
        try {
            when (readMode()) {
                UpdateCheckMode.MANUAL -> {
                    workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
                    workManager.cancelUniqueWork(IMMEDIATE_WORK_NAME)
                }

                UpdateCheckMode.QUIET_CHECK -> {
                    workManager.scheduleRefresh<AppUpdateBackgroundWorker>(UNIQUE_WORK_NAME)
                }
            }
        } catch (error: RuntimeException) {
            Log.e(TAG, "Failed to sync update schedule", error)
        }
    }

    suspend fun requestImmediateRefresh() {
        try {
            when (readMode()) {
                UpdateCheckMode.MANUAL -> {
                    workManager.cancelUniqueWork(IMMEDIATE_WORK_NAME)
                }

                UpdateCheckMode.QUIET_CHECK -> {
                    enqueueIfDue()
                }
            }
        } catch (error: RuntimeException) {
            Log.e(TAG, "Failed to request immediate refresh", error)
        }
    }

    @Synchronized
    private fun enqueueIfDue() {
        val time = now()
        if (lastRequest?.let { time - it < MIN_INTERVAL_MS } == true) return
        workManager.enqueueRefresh<AppUpdateBackgroundWorker>(IMMEDIATE_WORK_NAME)
        lastRequest = time
    }

    companion object {
        private const val MIN_INTERVAL_MS = 30 * 60 * 1000L
        internal const val UNIQUE_WORK_NAME = "app-update-quiet-check"
        internal const val IMMEDIATE_WORK_NAME = "app-update-quiet-check-immediate"
        private const val TAG = "AppUpdateScheduler"
    }
}
