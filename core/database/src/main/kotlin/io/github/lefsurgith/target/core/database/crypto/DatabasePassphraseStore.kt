package io.github.lefsurgith.target.core.database.crypto

import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.SecureRandom

/** Thrown when an existing passphrase can no longer be decrypted (Keystore key lost or file corrupted). */
class PassphraseUnavailableException(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)

/**
 * Generates the SQLCipher passphrase once and keeps it wrapped by [cipher] in [file].
 *
 * The file must live in `noBackupFilesDir`: the passphrase is useless without the device-bound
 * Keystore key, and Android backup is disabled for secrets anyway (spec 10).
 *
 * Never regenerates silently: losing the passphrase means losing the database, so the caller
 * must decide (e.g. "Tout effacer"). Safer than an automatic wipe.
 */
class DatabasePassphraseStore(
    private val file: File,
    private val cipher: PassphraseCipher,
    private val random: SecureRandom = SecureRandom(),
) {
    private val lock = Any()

    /** Returns a fresh copy of the passphrase; callers may wipe it after use. */
    fun getOrCreate(): ByteArray = synchronized(lock) {
        if (file.exists()) read() else create()
    }

    private fun read(): ByteArray = try {
        cipher.decrypt(file.readBytes()).also {
            if (it.size != PASSPHRASE_SIZE) throw PassphraseUnavailableException("Unexpected passphrase size")
        }
    } catch (e: GeneralSecurityException) {
        throw PassphraseUnavailableException("Database passphrase cannot be decrypted", e)
    } catch (e: IOException) {
        throw PassphraseUnavailableException("Database passphrase cannot be read", e)
    }

    private fun create(): ByteArray {
        val passphrase = ByteArray(PASSPHRASE_SIZE).also(random::nextBytes)
        val blob = cipher.encrypt(passphrase)
        file.parentFile?.mkdirs()
        // Atomic write: a crash mid-write must not leave a truncated passphrase behind.
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeBytes(blob)
        if (!tmp.renameTo(file)) {
            tmp.delete()
            throw PassphraseUnavailableException("Cannot persist database passphrase")
        }
        return passphrase
    }

    companion object {
        const val PASSPHRASE_SIZE = 32
        const val FILE_NAME = "target_db.key"
    }
}
