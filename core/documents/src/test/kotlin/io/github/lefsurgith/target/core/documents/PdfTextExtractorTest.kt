package io.github.lefsurgith.target.core.documents

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PdfTextExtractorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val extractor = PdfTextExtractor(context)

    private fun pdf(vararg lines: String): File {
        PDFBoxResourceLoader.init(context)
        val file = tmp.newFile("cv.pdf")
        PDDocument().use { doc ->
            val page = PDPage()
            doc.addPage(page)
            if (lines.isNotEmpty()) {
                PDPageContentStream(doc, page).use { stream ->
                    stream.beginText()
                    stream.setFont(PDType1Font.HELVETICA, 11f)
                    stream.newLineAtOffset(50f, 700f)
                    lines.forEach { line ->
                        stream.showText(line)
                        stream.newLineAtOffset(0f, -14f)
                    }
                    stream.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    @Test
    fun extractsTextFromATextPdf() = runTest {
        val result = extractor.extract(
            pdf(
                "Camille Martin - Developpeuse Android",
                "Experience : Alternance chez Exemple SAS, 2023 - 2025",
                "Competences : Kotlin, Jetpack Compose, Room, tests unitaires",
            ),
        )

        assertThat(result).isInstanceOf(PdfText.Extracted::class.java)
        val text = (result as PdfText.Extracted).text
        assertThat(text).contains("Exemple SAS")
        assertThat(text).contains("Kotlin")
        assertThat(result.pageCount).isEqualTo(1)
    }

    @Test
    fun reportsNoTextForAnEmptyPage() = runTest {
        assertThat(extractor.extract(pdf())).isEqualTo(PdfText.NoText(1))
    }

    @Test
    fun reportsUnreadableFiles() = runTest {
        val file = tmp.newFile("broken.pdf").apply { writeText("%PDF-1.7 not really a pdf") }
        assertThat(extractor.extract(file)).isInstanceOf(PdfText.Unreadable::class.java)
    }

    @Test
    fun cleanCollapsesBlankLines() {
        assertThat(PdfTextExtractor.clean("A B  \r\n\r\n\r\n\r\nC")).isEqualTo("A B\n\nC")
    }
}
