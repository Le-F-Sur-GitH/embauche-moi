package io.github.lefsurgith.target.core.database.crypto

import java.io.File
import net.zetetic.database.sqlcipher.SQLiteDatabase

/**
 * The database key is 32 random bytes from the Keystore-protected store, not a human password, so
 * SQLCipher's password stretching (256,000 PBKDF2 rounds, about 1.5 s at every app start) protects
 * nothing. The same bytes are given as a raw key (`x'…'`), which skips it.
 *
 * Databases created before this change are converted once (`changePassword`), with a marker file.
 * If the conversion was interrupted before the marker was written, both formats are tried, so the
 * data is never lost.
 */
internal class DatabaseKeyFormat(private val databaseFile: File, private val marker: File) {

    /** The key bytes to give SQLCipher for this database, converting it first when needed. */
    fun keyFor(passphrase: ByteArray): ByteArray {
        val raw = rawKey(passphrase)
        if (marker.exists() || !databaseFile.exists()) {
            markRaw()
            return raw
        }
        return try {
            open(passphrase).use { it.changePassword(raw) }
            markRaw()
            raw
        } catch (e: Exception) {
            // Already converted by an interrupted earlier start: the raw key opens it.
            runCatching { open(raw).close() }.getOrElse { throw e }
            markRaw()
            raw
        }
    }

    private fun open(key: ByteArray): SQLiteDatabase =
        SQLiteDatabase.openDatabase(databaseFile.path, key, null, SQLiteDatabase.OPEN_READWRITE, null, null)

    private fun markRaw() {
        if (!marker.exists()) marker.writeText("raw")
    }

    companion object {
        const val MARKER_NAME = "target_db_key_raw"

        /** SQLCipher raw key syntax: `x'` + 64 hex digits + `'`. */
        fun rawKey(passphrase: ByteArray): ByteArray =
            ("x'" + passphrase.joinToString("") { "%02x".format(it) } + "'").toByteArray(Charsets.US_ASCII)
    }
}
