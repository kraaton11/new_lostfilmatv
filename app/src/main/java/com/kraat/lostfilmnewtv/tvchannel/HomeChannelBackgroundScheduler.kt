package com.kraat.lostfilmnewtv.tvchannel

import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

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
                    workManager.enqueueUniquePeriodicWork(
                        UNIQUE_WORK_NAME,
                        ExistingPeriodicWorkPolicy.UPDATE,
                        PeriodicWorkRequestBuilder<HomeChannelRefreshWorker>(
                            REFRESH_INTERVAL_HOURS,
                            TimeUnit.HOURS,
                        )
                            .setConstraints(
                                Constraints.Builder()
                                    .setRequiredNetworkType(NetworkType.CONNECTED)
                                    .build(),
                            )
                            .build(),
                    )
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
                    workManager.enqueueUniqueWork(
                        IMMEDIATE_WORK_NAME,
                        ExistingWorkPolicy.KEEP,
                        OneTimeWorkRequestBuilder<HomeChannelRefreshWorker>()
                            .setConstraints(
                                Constraints.Builder()
                                    .setRequiredNetworkType(NetworkType.CONNECTED)
                                    .build(),
                            )
                            .build(),
                    )
                }
            }
        } catch (error: RuntimeException) {
            Log.e(TAG, "Failed to request immediate home channel refresh", error)
        }
    }

    companion object {
        internal const val UNIQUE_WORK_NAME = "android-tv-home-channel-refresh"
        internal const val IMMEDIATE_WORK_NAME = "android-tv-home-channel-refresh-immediate"
        private const val REFRESH_INTERVAL_HOURS = 6L
        private const val TAG = "HomeChannelScheduler"
    }
}
