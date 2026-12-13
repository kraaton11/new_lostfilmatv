package com.kraat.lostfilmnewtv.updates

import com.kraat.lostfilmnewtv.BuildConfig
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

internal class ReleaseHttpException(code: Int, message: String) : IOException(message) {
    val reason = if (code in 400..499 && code != 408) {
        UpdateFailureReason.PERMANENT
    } else {
        UpdateFailureReason.NETWORK
    }
}

class RateLimitException(val statusCode: Int, message: String) : IOException(message)

open class GitHubReleaseClient(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = "https://api.github.com",
) {
    private val json = Json {
        ignoreUnknownKeys = true
    }

    open suspend fun fetchLatestRelease(): GitHubRelease = withContext(Dispatchers.IO) {
        val url = "$baseUrl/repos/${BuildConfig.GITHUB_REPOSITORY}/releases/latest"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        httpClient.newCall(request).execute().use { response ->
            when (response.code) {
                403, 429 -> throw RateLimitException(
                    statusCode = response.code,
                    message = "GitHub API rate limit exceeded. HTTP ${response.code}",
                )
                !in 200..299 -> throw ReleaseHttpException(
                    response.code,
                    "Failed to fetch latest release from $url: HTTP ${response.code}",
                )
            }

            val body = response.body?.string() ?: throw IOException("Empty response body for $url")
            val release = json.decodeFromString(GitHubLatestReleaseDto.serializer(), body)
            GitHubRelease(
                version = release.tagName,
                apkUrl = release.assets.firstOrNull { it.isAllowedApk() }?.browserDownloadUrl,
            )
        }
    }

    @Serializable
    private data class GitHubLatestReleaseDto(
        @SerialName("tag_name")
        val tagName: String,
        // GitHub отдаёт null, если у релиза нет заголовка; поле нам не нужно, но не должно ломать разбор.
        val name: String? = null,
        val assets: List<GitHubReleaseAssetDto> = emptyList(),
    )

    @Serializable
    private data class GitHubReleaseAssetDto(
        val name: String,
        @SerialName("content_type")
        val contentType: String? = null,
        @SerialName("browser_download_url")
        val browserDownloadUrl: String,
    ) {
        fun isAllowedApk(): Boolean {
            val normalizedName = name.lowercase()
            val normalizedContentType = contentType.orEmpty().lowercase()
            val looksLikeApk = normalizedName.endsWith(".apk") ||
                "android.package-archive" in normalizedContentType
            val parsedUrl = browserDownloadUrl.toHttpUrlOrNull() ?: return false
            return looksLikeApk && AppUpdateUrlPolicy.isAllowedReleaseApkUrl(parsedUrl)
        }
    }

    private companion object {
        const val USER_AGENT = "LostFilmNewTV-Update/1.0"
    }
}

data class GitHubRelease(val version: String, val apkUrl: String?)
