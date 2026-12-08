package com.kraat.lostfilmnewtv.data.security

import javax.crypto.spec.SecretKeySpec

internal fun testKeystoreCipher() = KeystoreCipher(
    key = { SecretKeySpec(ByteArray(32), "AES") },
    deleteKey = {},
)
