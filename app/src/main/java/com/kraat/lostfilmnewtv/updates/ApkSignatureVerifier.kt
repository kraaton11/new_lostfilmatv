package com.kraat.lostfilmnewtv.updates

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import java.io.File

/**
 * Проверяет скачанный APK перед запуском системного установщика:
 * пакет должен совпадать с установленным приложением, а подпись — текущему
 * ключу релиза или его преемнику в цепочке ротации.
 */
internal object ApkSignatureVerifier {

    fun verifyDownloadedApk(context: Context, apkFile: File): Boolean {
        val packageManager = context.packageManager

        // На API 28–29 только GET_SIGNATURES запускает сбор сертификатов архива.
        @Suppress("DEPRECATION")
        val archiveInfo = packageManager.getPackageArchiveInfo(
            apkFile.absolutePath,
            PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES,
        ) ?: return false
        if (archiveInfo.packageName != context.packageName) {
            return false
        }
        val installedInfo = packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_SIGNING_CERTIFICATES,
        )
        return certificatesMatch(installedInfo, archiveInfo)
    }

    internal fun certificatesMatch(installed: PackageInfo, archive: PackageInfo): Boolean {
        val installedCerts = installed.signingInfo?.apkContentsSigners?.toSet().orEmpty()
        val archiveSigning = archive.signingInfo ?: return false
        val archiveCerts = archiveSigning.apkContentsSigners?.toSet().orEmpty()
        if (installedCerts.isNotEmpty() && installedCerts == archiveCerts) return true

        // Только новый APK может подтвердить переход с установленного ключа.
        return installedCerts.size == 1 &&
            archiveCerts.size == 1 &&
            archiveSigning.hasPastSigningCertificates() &&
            archiveSigning.signingCertificateHistory?.contains(installedCerts.single()) == true
    }
}
