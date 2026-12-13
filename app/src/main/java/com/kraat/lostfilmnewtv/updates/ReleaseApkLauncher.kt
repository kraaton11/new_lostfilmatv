package com.kraat.lostfilmnewtv.updates

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.di.IoDispatcher
import com.kraat.lostfilmnewtv.di.MainDispatcher
import com.kraat.lostfilmnewtv.di.UpdateOkHttpClient
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

private const val MAX_CHECKSUM_BYTES = 1024L
private const val COMPLETE_PERCENT = 100
private const val MAX_TRANSFER_PERCENT = COMPLETE_PERCENT - 1

enum class ApkLaunchResult(val message: Int) {
    OPENED(R.string.update_installer_open),
    NO_SPACE(R.string.update_no_space),
    CHECKSUM_FAILED(R.string.update_checksum_failed),
    PACKAGE_REJECTED(R.string.update_package_rejected),
    FAILED(R.string.update_open_failed),
}

private class InvalidChecksum : IOException()

/**
 * Скачивает APK по HTTPS во внутренний кэш и открывает системный установщик (один тап в UI).
 */
@Singleton
open class ReleaseApkLauncher @Inject constructor(
    @ApplicationContext private val appContext: Context,
    @UpdateOkHttpClient private val httpClient: OkHttpClient,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    @MainDispatcher private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
) {
    private val minRequiredSpaceBytes = 100L * 1024 * 1024 // 100 MB

    protected open fun hasEnoughDiskSpace(): Boolean {
        val cacheDir = appContext.cacheDir.apply { mkdirs() }
        return cacheDir.freeSpace >= minRequiredSpaceBytes
    }

    open suspend fun launch(
        apkUrl: String,
        onDownloadingChange: (Boolean) -> Unit = {},
        onDownloadProgress: (Int) -> Unit = {},
    ): ApkLaunchResult {
        val parsed = apkUrl.toHttpUrlOrNull()
        val failure = when {
            parsed == null || !isAllowedDirectDownloadUrl(parsed) -> ApkLaunchResult.FAILED
            !hasEnoughDiskSpace() -> ApkLaunchResult.NO_SPACE
            else -> null
        }
        if (failure != null) return failure

        return try {
            withContext(mainDispatcher) {
                onDownloadingChange(true)
            }
            val apkFile = withContext(ioDispatcher) {
                downloadApkToCache(apkUrl, onDownloadProgress)
            }
            // Проверяем пакет и подпись до установщика: чужой или подменённый APK
            // не должен даже открывать экран установки.
            val verified = withContext(ioDispatcher) {
                verifyDownloadedApk(apkFile)
            }
            if (!verified) {
                apkFile.delete()
                ApkLaunchResult.PACKAGE_REJECTED
            } else {
                withContext(mainDispatcher) {
                    if (startPackageInstaller(apkFile)) {
                        ApkLaunchResult.OPENED
                    } else {
                        ApkLaunchResult.FAILED
                    }
                }
            }
        } catch (_: InvalidChecksum) {
            currentCoroutineContext().ensureActive()
            ApkLaunchResult.CHECKSUM_FAILED
        } catch (_: IOException) {
            currentCoroutineContext().ensureActive()
            ApkLaunchResult.FAILED
        } catch (_: ActivityNotFoundException) {
            ApkLaunchResult.FAILED
        } catch (_: SecurityException) {
            ApkLaunchResult.FAILED
        } finally {
            withContext(mainDispatcher + NonCancellable) { onDownloadingChange(false) }
        }
    }

    private suspend fun <T> readDownload(url: HttpUrl, read: (Response) -> T): T =
        suspendCancellableCoroutine { continuation ->
            val call = httpClient.newCall(downloadRequest(url))
            continuation.invokeOnCancellation { call.cancel() }
            continuation.resumeWith(runCatching { call.execute().use(read) })
        }

    private fun Response.writeApk(
        partial: File,
        digest: MessageDigest,
        hasChecksum: Boolean,
        onProgress: (Int) -> Unit,
        context: kotlin.coroutines.CoroutineContext,
    ) {
        if (code != HttpURLConnection.HTTP_OK) invalidDownload("HTTP $code")
        val body = this.body ?: invalidDownload("Empty APK body")
        val contentLength = body.contentLength()
        if (!hasChecksum && contentLength <= 0) {
            invalidDownload("Release without a checksum must provide an APK length")
        }
        var total = 0L
        val input = body.byteStream()
        partial.outputStream().use { output ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                context.ensureActive()
                val count = input.read(buffer)
                if (count == -1) break
                output.write(buffer, 0, count)
                digest.update(buffer, 0, count)
                total += count
                if (contentLength > 0) {
                    val percent = ((total * COMPLETE_PERCENT) / contentLength).toInt()
                    onProgress(percent.coerceIn(0, MAX_TRANSFER_PERCENT))
                }
            }
        }
        if (total == 0L || (contentLength >= 0 && total != contentLength)) {
            invalidDownload("Unexpected APK length")
        }
    }

    private suspend fun downloadApkToCache(apkUrl: String, onProgress: (Int) -> Unit): File {
        val url = apkUrl.toHttpUrlOrNull() ?: invalidDownload("Invalid APK URL")
        val expectedHash = downloadChecksum(url)
        val dir = File(appContext.cacheDir, CACHE_SUBDIR).apply { mkdirs() }
        deleteStaleDownloads(dir)
        val partial = File.createTempFile("release-", ".part", dir)
        val target = dir.resolve("${partial.nameWithoutExtension}.apk")
        try {
            val context = currentCoroutineContext()
            val digest = MessageDigest.getInstance("SHA-256")
            readDownload(url) { response ->
                response.writeApk(partial, digest, expectedHash != null, onProgress, context)
            }
            if (expectedHash != null &&
                !digest.digest().joinToString("") { "%02x".format(it) }
                    .equals(expectedHash, ignoreCase = true)
            ) {
                throw InvalidChecksum()
            }
            if (!partial.renameTo(target)) invalidDownload("Could not publish downloaded APK")
            onProgress(COMPLETE_PERCENT)
            return target
        } finally {
            partial.delete()
        }
    }

    private suspend fun downloadChecksum(apkUrl: HttpUrl): String? {
        val url = apkUrl.newBuilder()
            .setPathSegment(apkUrl.pathSegments.lastIndex, apkUrl.pathSegments.last() + ".sha256")
            .build()
        return readDownload(url) { response ->
            // Releases published before checksum assets were introduced still have an APK length.
            if (response.code == HttpURLConnection.HTTP_NOT_FOUND) return@readDownload null
            if (response.code != HttpURLConnection.HTTP_OK) {
                invalidDownload("Checksum HTTP ${response.code}")
            }
            val source = response.body?.source()
            if (source == null || source.request(MAX_CHECKSUM_BYTES + 1)) {
                throw InvalidChecksum()
            }
            val hash = source.readUtf8().trim().split(Regex("\\s+"), limit = 2).first()
            if (!hash.matches(
                    Regex("[a-fA-F0-9]{64}"),
                )
            ) {
                throw InvalidChecksum()
            }
            hash
        }
    }

    private fun downloadRequest(url: HttpUrl): Request = Request.Builder()
        .url(url)
        .header("User-Agent", USER_AGENT)
        .header("Accept-Encoding", "identity")
        .build()

    protected open fun isAllowedDirectDownloadUrl(url: HttpUrl): Boolean =
        AppUpdateUrlPolicy.isAllowedReleaseApkUrl(url)

    protected open fun verifyDownloadedApk(apkFile: File): Boolean =
        ApkSignatureVerifier.verifyDownloadedApk(appContext, apkFile)

    protected open fun startPackageInstaller(apkFile: File): Boolean {
        val authority = "${appContext.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(appContext, authority, apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        appContext.startActivity(intent)
        return true
    }

    private companion object {
        const val CACHE_SUBDIR = "updates"
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        const val USER_AGENT = "LostFilmNewTV-Update/1 (OkHttp)"
    }
}

private fun invalidDownload(message: String): Nothing = throw IOException(message)

/**
 * Удаляет APK и недокачанные файлы прошлых попыток. Каталог лежит в кэше приложения и
 * иначе растёт на каждое обновление (десятки МБ на приставках с маленькой памятью).
 */
private fun deleteStaleDownloads(dir: File) {
    dir.listFiles().orEmpty().forEach { it.delete() }
}
