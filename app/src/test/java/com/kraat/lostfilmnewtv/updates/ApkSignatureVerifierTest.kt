package com.kraat.lostfilmnewtv.updates

import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.content.pm.SigningInfo
import java.security.PublicKey
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ApkSignatureVerifierTest {

    @Test
    fun sameCertificate_matches() {
        val installed = packageInfo(certificates = listOf(CERT_A))
        val archive = packageInfo(certificates = listOf(CERT_A))

        assertTrue(ApkSignatureVerifier.certificatesMatch(installed, archive))
    }

    @Test
    fun differentCertificate_rejected() {
        val installed = packageInfo(certificates = listOf(CERT_A))
        val archive = packageInfo(certificates = listOf(CERT_B))

        assertFalse(ApkSignatureVerifier.certificatesMatch(installed, archive))
    }

    @Test
    fun archiveSignedWithPastCertificate_matchesAfterRotation() {
        val installed = packageInfo(
            certificates = listOf(CERT_B),
            pastCertificates = listOf(CERT_A, CERT_B),
        )
        val archive = packageInfo(certificates = listOf(CERT_A))

        assertTrue(ApkSignatureVerifier.certificatesMatch(installed, archive))
    }

    @Test
    fun emptyInstalledCertificates_rejected() {
        val installed = packageInfo(certificates = emptyList())
        val archive = packageInfo(certificates = listOf(CERT_A))

        assertFalse(ApkSignatureVerifier.certificatesMatch(installed, archive))
    }

    private fun packageInfo(
        certificates: List<ByteArray>,
        pastCertificates: List<ByteArray> = emptyList(),
    ): PackageInfo {
        val info = PackageInfo()
        val current = certificates.map { Signature(it) }.toTypedArray()
        val past = pastCertificates.map { Signature(it) }.toTypedArray()
        info.signingInfo = SigningInfo(0, current.toList(), emptyList<PublicKey>(), past.toList())
        @Suppress("DEPRECATION")
        // Robolectric теряет signers в SigningInfo([] -> null); legacy-поле несёт
        // актуальный + прошлые сертификаты, как на устройстве до API 28.
        info.signatures = (certificates + pastCertificates)
            .map { Signature(it) }
            .toTypedArray()
        return info
    }

    private companion object {
        val CERT_A = byteArrayOf(1, 2, 3, 4)
        val CERT_B = byteArrayOf(9, 9, 9, 9)
    }
}
