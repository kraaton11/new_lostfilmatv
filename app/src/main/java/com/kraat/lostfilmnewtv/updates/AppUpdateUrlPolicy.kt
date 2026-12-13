package com.kraat.lostfilmnewtv.updates

import com.kraat.lostfilmnewtv.BuildConfig
import okhttp3.HttpUrl

internal object AppUpdateUrlPolicy {
    private val githubDownloadPathPrefix =
        BuildConfig.GITHUB_REPOSITORY.split('/') + listOf("releases", "download")

    fun isAllowedReleaseApkUrl(url: HttpUrl): Boolean {
        if (url.scheme != "https" || url.host != "github.com") {
            return false
        }
        if (!url.encodedPath.endsWith(".apk", ignoreCase = true)) {
            return false
        }
        return url.pathSegments.size >= githubDownloadPathPrefix.size + 2 &&
            url.pathSegments.take(githubDownloadPathPrefix.size) == githubDownloadPathPrefix
    }
}
