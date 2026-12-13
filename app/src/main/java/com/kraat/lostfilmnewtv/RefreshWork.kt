package com.kraat.lostfilmnewtv

import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

internal val connectedNetwork = Constraints.Builder()
    .setRequiredNetworkType(NetworkType.CONNECTED)
    .build()
internal const val REFRESH_INTERVAL_HOURS = 6L

internal inline fun <reified T : ListenableWorker> WorkManager.scheduleRefresh(name: String) =
    enqueueUniquePeriodicWork(
        name,
        ExistingPeriodicWorkPolicy.UPDATE,
        PeriodicWorkRequestBuilder<T>(REFRESH_INTERVAL_HOURS, TimeUnit.HOURS)
            .setConstraints(connectedNetwork).build(),
    )

internal inline fun <reified T : ListenableWorker> WorkManager.enqueueRefresh(name: String) =
    enqueueUniqueWork(
        name,
        ExistingWorkPolicy.KEEP,
        OneTimeWorkRequestBuilder<T>().setConstraints(connectedNetwork).build(),
    )
