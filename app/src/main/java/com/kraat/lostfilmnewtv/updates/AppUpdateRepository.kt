package com.kraat.lostfilmnewtv.updates

import android.util.Log
import java.io.IOException
import java.util.concurrent.CancellationException

class AppUpdateRepository(
    private val installedVersion: String,
    private val releaseClient: GitHubReleaseClient,
) {
    suspend fun checkForUpdate(): AppUpdateInfo = try {
        val latestRelease = releaseClient.fetchLatestRelease()
        when {
            latestRelease.apkUrl.isNullOrBlank() -> AppUpdateInfo.Error(
                installedVersion = installedVersion,
                message = "Не удалось найти APK для обновления.",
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
            message = "Превышен лимит запросов. Попробуйте позже.",
        )
    } catch (error: java.net.SocketTimeoutException) {
        Log.w(TAG, "Update check timed out", error)
        AppUpdateInfo.Error(
            installedVersion = installedVersion,
            reason = UpdateFailureReason.TIMEOUT,
            message = "Превышено время ожидания соединения.",
        )
    } catch (error: java.net.UnknownHostException) {
        Log.w(TAG, "No network connectivity", error)
        AppUpdateInfo.Error(
            installedVersion = installedVersion,
            reason = UpdateFailureReason.NETWORK,
            message = "Нет подключения к сети.",
        )
    } catch (error: IOException) {
        Log.e(TAG, "Update check failed with IO error", error)
        AppUpdateInfo.Error(
            reason = (error as? ReleaseHttpException)?.reason ?: UpdateFailureReason.NETWORK,
            installedVersion = installedVersion,
            message = "Не удалось проверить обновления.",
        )
    } catch (error: RuntimeException) {
        Log.e(TAG, "Unexpected error during update check", error)
        AppUpdateInfo.Error(
            installedVersion = installedVersion,
            message = "Не удалось проверить обновления.",
        )
    }

    private companion object {
        const val TAG = "AppUpdateRepository"
    }
}
