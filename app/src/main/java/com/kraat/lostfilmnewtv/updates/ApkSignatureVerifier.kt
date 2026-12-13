package com.kraat.lostfilmnewtv.updates

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import java.io.File

/**
 * Проверяет скачанный APK перед запуском системного установщика:
 * пакет должен совпадать с установленным приложением, а подпись — текущему
 * ключу релиза (с учётом ротации: прошлые сертификаты тоже допустимы).
 */
internal object ApkSignatureVerifier {

    fun verifyDownloadedApk(context: Context, apkFile: File): Boolean {
        val packageManager = context.packageManager
        val archiveInfo = packageManager.getPackageArchiveInfo(
            apkFile.absolutePath,
            PackageManager.GET_SIGNING_CERTIFICATES,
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
        val installedCerts = installed.signaturesBytes()
        val archiveCerts = archive.signaturesBytes()
        val installedSigning = installed.signingInfo
        val archiveSigning = archive.signingInfo

        // Ротация ключей: новый APK может быть подписан тем же ключом, что и
        // установленное приложение, или одним из прошлых. Достаточно совпадения
        // множества актуальных сертификатов либо любого прошлого.
        if (installedCerts.isNotEmpty() && archiveCerts.matches(installedCerts)) {
            return true
        }
        if (
            installedSigning != null &&
            archiveSigning != null &&
            installedSigning.hasPastSigningCertificates()
        ) {
            val past = installedSigning.signingCertificateHistory
                ?.map { it.toByteArray() }
                ?.toSet()
                .orEmpty()
            if (past.isNotEmpty()) {
                return archiveCerts.isNotEmpty() &&
                    archiveCerts.all { candidate -> past.containsBytes(candidate) }
            }
        }
        return false
    }

    private fun PackageInfo.signaturesBytes(): Set<ByteArray> =
        signingInfo?.apkContentsSigners?.map { it.toByteArray() }?.toSet().orEmpty()
}

/** Сравнение сертификатов как байтовых множеств (ByteArray не равен по значению в Set). */
private fun Set<ByteArray>.containsBytes(value: ByteArray): Boolean =
    any { it.contentEquals(value) }

private fun Set<ByteArray>.matches(other: Set<ByteArray>): Boolean =
    size == other.size && all { candidate -> other.containsBytes(candidate) }
