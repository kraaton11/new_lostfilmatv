package com.kraat.lostfilmnewtv.tvchannel

import android.util.Log
import androidx.work.WorkManager
import com.kraat.lostfilmnewtv.enqueueRefresh
import com.kraat.lostfilmnewtv.scheduleRefresh

class HomeChannelBackgroundScheduler(
    private val readMode: suspend () -> AndroidTvChannelMode,
    private val workManager: WorkManager,
) {
    suspend fun syncForCurrentMode() {
        try {
            when (readMode()) {
                AndroidTvChannelMode.DISABLED -> {
                    workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
                }

                AndroidTvChannelMode.ALL_NEW,
                AndroidTvChannelMode.UNWATCHED,
                -> {
                    workManager.scheduleRefresh<HomeChannelRefreshWorker>(UNIQUE_WORK_NAME)
                }
            }
        } catch (error: RuntimeException) {
            Log.e(TAG, "Failed to sync home channel schedule", error)
        }
    }

    suspend fun requestImmediateRefresh() {
        try {
            when (readMode()) {
                AndroidTvChannelMode.DISABLED -> {
                    workManager.cancelUniqueWork(IMMEDIATE_WORK_NAME)
                }

                AndroidTvChannelMode.ALL_NEW,
                AndroidTvChannelMode.UNWATCHED,
                -> {
                    workManager.enqueueRefresh<HomeChannelRefreshWorker>(IMMEDIATE_WORK_NAME)
                }
            }
        } catch (error: RuntimeException) {
            Log.e(TAG, "Failed to request immediate home channel refresh", error)
        }
    }

    companion object {
        internal const val UNIQUE_WORK_NAME = "android-tv-home-channel-refresh"
        internal const val IMMEDIATE_WORK_NAME = "android-tv-home-channel-refresh-immediate"
        private const val TAG = "HomeChannelScheduler"
    }
}
