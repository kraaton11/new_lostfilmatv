package com.kraat.lostfilmnewtv.navigation

import android.content.Context
import com.kraat.lostfilmnewtv.ui.components.TvErrorEvent
import com.kraat.lostfilmnewtv.updates.ApkLaunchResult
import com.kraat.lostfilmnewtv.updates.AppUpdateRefreshResult

internal fun AppUpdateRefreshResult.updateError(): TvErrorEvent? = when (this) {
    is AppUpdateRefreshResult.FailedEmpty -> TvErrorEvent(message)
    is AppUpdateRefreshResult.FailedKeptPrevious -> TvErrorEvent(message)
    is AppUpdateRefreshResult.UpToDate, is AppUpdateRefreshResult.UpdateSaved -> null
}

internal fun ApkLaunchResult.launchError(context: Context): TvErrorEvent? =
    if (this == ApkLaunchResult.OPENED) null else TvErrorEvent(context.getString(message))
