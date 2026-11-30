package io.github.lefsurgith.target.core.database.crypto

/** Wraps / unwraps small secrets (the database passphrase). */
interface PassphraseCipher {
    fun encrypt(plain: ByteArray): ByteArray

    /** @throws java.security.GeneralSecurityException when [blob] cannot be decrypted. */
    fun decrypt(blob: ByteArray): ByteArray
}
