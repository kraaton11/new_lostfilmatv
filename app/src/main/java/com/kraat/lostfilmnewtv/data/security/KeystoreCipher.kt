package com.kraat.lostfilmnewtv.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class KeystoreCipher(
    private val key: (create: Boolean) -> SecretKey,
    private val deleteKey: () -> Unit,
) {
    constructor(alias: String) : this({ getKey(alias, it) }, { keyStore().deleteEntry(alias) })

    fun encrypt(data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key(true))
        check(cipher.iv.size == IV_BYTES)
        return cipher.iv + cipher.doFinal(data)
    }

    fun decrypt(data: ByteArray): ByteArray {
        require(data.size >= IV_BYTES + TAG_BITS / 8)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(TAG_BITS, data, 0, IV_BYTES))
        return cipher.doFinal(data, IV_BYTES, data.size - IV_BYTES)
    }

    fun reset() = deleteKey()

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val PROVIDER = "AndroidKeyStore"
        const val IV_BYTES = 12
        const val TAG_BITS = 128

        fun keyStore(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

        @Synchronized
        fun getKey(alias: String, create: Boolean): SecretKey {
            (keyStore().getKey(alias, null) as? SecretKey)?.let { return it }
            check(create) { "Encryption key is missing" }
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
                init(
                    KeyGenParameterSpec.Builder(
                        alias,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build(),
                )
                generateKey()
            }
        }
    }
}
