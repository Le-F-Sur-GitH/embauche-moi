package io.github.lefsurgith.target.core.documents

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A CV copied into private storage. */
data class StoredCv(val storedFileName: String, val displayName: String, val sizeBytes: Long)

class CvImportException(message: String) : IOException(message)

/**
 * Keeps private, byte-for-byte copies of imported CVs in `filesDir/cv` (excluded from backups).
 * The copy is what gets attached to applications; the user's original file is never touched.
 */
@Singleton
class CvFileStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val dir: File get() = File(context.filesDir, DIR).apply { mkdirs() }

    fun file(storedFileName: String): File = File(dir, storedFileName).also {
        require(it.parentFile == dir) { "Invalid stored file name" }
    }

    suspend fun import(uri: Uri): StoredCv = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val displayName = queryDisplayName(uri) ?: "CV.pdf"
        val target = File(dir, "${UUID.randomUUID()}.pdf")
        val size = try {
            resolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: throw CvImportException("Fichier illisible.")
        } catch (e: IOException) {
            target.delete()
            throw e as? CvImportException ?: CvImportException("Copie du fichier impossible.")
        }
        if (size > MAX_SIZE_BYTES) {
            target.delete()
            throw CvImportException("Fichier trop lourd (10 Mo maximum).")
        }
        if (!target.isPdf()) {
            target.delete()
            throw CvImportException("Ce fichier n'est pas un PDF.")
        }
        StoredCv(target.name, displayName.removeSuffix(".pdf").removeSuffix(".PDF"), size)
    }

    suspend fun delete(storedFileName: String) = withContext(Dispatchers.IO) {
        file(storedFileName).delete()
    }

    private fun queryDisplayName(uri: Uri): String? = context.contentResolver
        .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

    private fun File.isPdf(): Boolean = inputStream().use { stream ->
        val header = ByteArray(PDF_MAGIC.size)
        stream.read(header) == PDF_MAGIC.size && header.contentEquals(PDF_MAGIC)
    }

    companion object {
        const val DIR = "cv"
        const val MAX_SIZE_BYTES = 10L * 1024 * 1024
        private val PDF_MAGIC = "%PDF-".toByteArray(Charsets.US_ASCII)
    }
}
