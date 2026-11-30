package io.github.lefsurgith.target.core.database.crypto

import com.google.common.truth.Truth.assertThat
import java.io.File
import java.security.GeneralSecurityException
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DatabasePassphraseStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    /** Reversible fake: XOR + 4-byte marker so tampering is detectable. */
    private class FakeCipher : PassphraseCipher {
        var encryptCalls = 0
        override fun encrypt(plain: ByteArray): ByteArray {
            encryptCalls++
            return MARKER + plain.map { (it.toInt() xor 0x5A).toByte() }
        }

        override fun decrypt(blob: ByteArray): ByteArray {
            if (blob.size < MARKER.size || !blob.copyOfRange(0, MARKER.size).contentEquals(MARKER)) {
                throw GeneralSecurityException("bad blob")
            }
            return blob.copyOfRange(MARKER.size, blob.size).map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        }

        companion object {
            val MARKER = byteArrayOf(1, 2, 3, 4)
        }
    }

    private fun store(file: File, cipher: PassphraseCipher = FakeCipher()) = DatabasePassphraseStore(file, cipher)

    @Test
    fun `creates a 32-byte passphrase and returns the same one afterwards`() {
        val file = File(tmp.root, "db.key")
        val cipher = FakeCipher()

        val first = store(file, cipher).getOrCreate()
        val second = store(file, cipher).getOrCreate()

        assertThat(first).hasLength(DatabasePassphraseStore.PASSPHRASE_SIZE)
        assertThat(second).isEqualTo(first)
        assertThat(cipher.encryptCalls).isEqualTo(1)
    }

    @Test
    fun `never stores the passphrase in clear`() {
        val file = File(tmp.root, "db.key")
        val passphrase = store(file).getOrCreate()

        assertThat(java.util.Collections.indexOfSubList(file.readBytes().toList(), passphrase.toList()))
            .isEqualTo(-1)
    }

    @Test
    fun `does not leave a temporary file behind`() {
        val file = File(tmp.root, "nested/db.key")
        store(file).getOrCreate()

        assertThat(file.exists()).isTrue()
        assertThat(File(file.parentFile, "db.key.tmp").exists()).isFalse()
    }

    @Test
    fun `fails loudly instead of regenerating when the blob is corrupted`() {
        val file = File(tmp.root, "db.key")
        store(file).getOrCreate()
        file.writeBytes(byteArrayOf(9, 9, 9, 9, 9))

        assertThrows(PassphraseUnavailableException::class.java) { store(file).getOrCreate() }
        // The corrupted file is left untouched for diagnosis / explicit wipe.
        assertThat(file.readBytes()).isEqualTo(byteArrayOf(9, 9, 9, 9, 9))
    }
}
