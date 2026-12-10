package com.kraat.lostfilmnewtv.updates

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.kraat.lostfilmnewtv.di.IoDispatcher
import com.kraat.lostfilmnewtv.di.MainDispatcher
import com.kraat.lostfilmnewtv.di.UpdateOkHttpClient
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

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
    ): Boolean {
        val parsed = apkUrl.toHttpUrlOrNull() ?: return false
        if (!isAllowedDirectDownloadUrl(parsed)) {
            return false
        }

        if (!hasEnoughDiskSpace()) {
            return false
        }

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
                withContext(mainDispatcher) {
                    onDownloadingChange(false)
                }
                return false
            }
            withContext(mainDispatcher) {
                onDownloadingChange(false)
                startPackageInstaller(apkFile)
            }
        } catch (_: IOException) {
            withContext(mainDispatcher) {
                onDownloadingChange(false)
            }
            false
        } catch (_: ActivityNotFoundException) {
            withContext(mainDispatcher) {
                onDownloadingChange(false)
            }
            false
        } catch (_: SecurityException) {
            withContext(mainDispatcher) {
                onDownloadingChange(false)
            }
            false
        }
    }

    private fun downloadApkToCache(apkUrl: String, onProgress: (Int) -> Unit): File {
        val url = apkUrl.toHttpUrlOrNull() ?: throw IOException("Invalid APK URL")
        val expectedHash = downloadChecksum(url)
        val dir = File(appContext.cacheDir, CACHE_SUBDIR).apply { mkdirs() }
        deleteStaleDownloads(dir)
        val partial = File.createTempFile("release-", ".part", dir)
        val target = dir.resolve("${partial.nameWithoutExtension}.apk")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            httpClient.newCall(downloadRequest(url)).execute().use { response ->
                if (response.code != 200) throw IOException("HTTP ${response.code}")
                val body = response.body ?: throw IOException("Empty APK body")
                val contentLength = body.contentLength()
                if (expectedHash == null && contentLength <= 0) {
                    throw IOException("Release without a checksum must provide an APK length")
                }
                var total = 0L
                body.byteStream().use { input ->
                    partial.outputStream().use { output ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = input.read(buffer)
                            if (count == -1) break
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                            total += count
                            if (contentLength > 0) {
                                onProgress(((total * 100) / contentLength).toInt().coerceIn(0, 99))
                            }
                        }
                    }
                }
                if (total == 0L || (contentLength >= 0 && total != contentLength)) {
                    throw IOException("Unexpected APK length")
                }
            }
            if (expectedHash != null &&
                !digest.digest().joinToString("") { "%02x".format(it) }
                    .equals(expectedHash, ignoreCase = true)
            ) {
                throw IOException("APK checksum mismatch")
            }
            if (!partial.renameTo(target)) throw IOException("Could not publish downloaded APK")
            onProgress(100)
            return target
        } finally {
            partial.delete()
        }
    }

    /**
     * Удаляет APK и недокачанные файлы прошлых попыток. Каталог лежит в кэше приложения и
     * иначе растёт на каждое обновление (десятки МБ на приставках с маленькой памятью).
     */
    private fun deleteStaleDownloads(dir: File) {
        dir.listFiles().orEmpty().forEach { it.delete() }
    }

    private fun downloadChecksum(apkUrl: HttpUrl): String? {
        val url = apkUrl.newBuilder()
            .setPathSegment(apkUrl.pathSegments.lastIndex, apkUrl.pathSegments.last() + ".sha256")
            .build()
        httpClient.newCall(downloadRequest(url)).execute().use { response ->
            // Releases published before checksum assets were introduced still have an APK length.
            if (response.code == 404) return null
            if (response.code != 200) throw IOException("Checksum HTTP ${response.code}")
            val source = response.body?.source() ?: throw IOException("Empty checksum")
            if (source.request(1025)) throw IOException("Checksum file is too large")
            val hash = source.readUtf8().trim().split(Regex("\\s+"), limit = 2).first()
            if (!hash.matches(
                    Regex("[a-fA-F0-9]{64}"),
                )
            ) {
                throw IOException("Invalid SHA-256 checksum")
            }
            return hash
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
