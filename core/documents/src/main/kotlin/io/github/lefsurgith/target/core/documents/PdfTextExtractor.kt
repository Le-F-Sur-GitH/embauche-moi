package io.github.lefsurgith.target.core.documents

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface PdfText {
    data class Extracted(val text: String, val pageCount: Int) : PdfText

    /** No text layer (scanned image): OCR is out of scope, the user must export a text PDF. */
    data class NoText(val pageCount: Int) : PdfText

    data object PasswordProtected : PdfText

    data class Unreadable(val reason: String) : PdfText
}

/** Reads the text of a CV with PDFBox-Android (spec 2.2). Never modifies the file. */
@Singleton
class PdfTextExtractor @Inject constructor(@ApplicationContext private val context: Context) {
    @Volatile
    private var initialized = false

    suspend fun extract(file: File): PdfText = withContext(Dispatchers.IO) {
        if (!initialized) {
            PDFBoxResourceLoader.init(context)
            initialized = true
        }
        try {
            PDDocument.load(file).use { document ->
                val stripper = PDFTextStripper().apply { sortByPosition = true }
                val text = clean(stripper.getText(document))
                if (text.count(Char::isLetterOrDigit) < MIN_MEANINGFUL_CHARS) {
                    PdfText.NoText(document.numberOfPages)
                } else {
                    PdfText.Extracted(text, document.numberOfPages)
                }
            }
        } catch (_: InvalidPasswordException) {
            PdfText.PasswordProtected
        } catch (e: IOException) {
            PdfText.Unreadable(e.javaClass.simpleName)
        }
    }

    companion object {
        /** Below this, the "text" is page numbers or headers of a scanned document. */
        const val MIN_MEANINGFUL_CHARS = 80

        internal fun clean(raw: String): String = raw
            .replace("\r\n", "\n")
            .replace(' ', ' ')
            .lines()
            .joinToString("\n") { it.trimEnd() }
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }
}
