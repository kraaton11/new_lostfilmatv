package com.kraat.lostfilmnewtv.updates

import android.util.Log
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import java.io.IOException
import java.util.concurrent.CancellationException

class AppUpdateRepository(
    private val strings: AppStrings,
    private val installedVersion: String,
    private val releaseClient: GitHubReleaseClient,
) {
    suspend fun checkForUpdate(): AppUpdateInfo = try {
        val latestRelease = releaseClient.fetchLatestRelease()
        when {
            latestRelease.apkUrl.isNullOrBlank() -> AppUpdateInfo.Error(
                installedVersion = installedVersion,
                message = strings[R.string.update_missing_apk],
            )

            !VersionComparator.isNewerThan(
                latestRelease.version,
                installedVersion,
            ) -> AppUpdateInfo.UpToDate(
                installedVersion = installedVersion,
            )

            else -> AppUpdateInfo.UpdateAvailable(
                installedVersion = installedVersion,
                latestVersion = latestRelease.version,
                apkUrl = latestRelease.apkUrl,
            )
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: RateLimitException) {
        Log.w(TAG, "GitHub API rate limit exceeded", error)
        AppUpdateInfo.Error(
            installedVersion = installedVersion,
            reason = UpdateFailureReason.RATE_LIMIT,
            message = strings[R.string.update_rate_limit],
        )
    } catch (error: java.net.SocketTimeoutException) {
        Log.w(TAG, "Update check timed out", error)
        AppUpdateInfo.Error(
            installedVersion = installedVersion,
            reason = UpdateFailureReason.TIMEOUT,
            message = strings[R.string.update_timeout],
        )
    } catch (error: java.net.UnknownHostException) {
        Log.w(TAG, "No network connectivity", error)
        AppUpdateInfo.Error(
            installedVersion = installedVersion,
            reason = UpdateFailureReason.NETWORK,
            message = strings[R.string.update_offline],
        )
    } catch (error: IOException) {
        Log.e(TAG, "Update check failed with IO error", error)
        AppUpdateInfo.Error(
            reason = (error as? ReleaseHttpException)?.reason ?: UpdateFailureReason.NETWORK,
            installedVersion = installedVersion,
            message = strings[R.string.update_failed],
        )
    } catch (error: RuntimeException) {
        Log.e(TAG, "Unexpected error during update check", error)
        AppUpdateInfo.Error(
            installedVersion = installedVersion,
            message = strings[R.string.update_failed],
        )
    }

    private companion object {
        const val TAG = "AppUpdateRepository"
    }
}
