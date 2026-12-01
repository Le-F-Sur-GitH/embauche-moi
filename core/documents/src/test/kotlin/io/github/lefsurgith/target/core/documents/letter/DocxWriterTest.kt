package io.github.lefsurgith.target.core.documents.letter

import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.ZipInputStream
import org.junit.Test

class DocxWriterTest {

    private val layout = LetterLayout(
        senderLines = listOf("Camille Martin", "Aix-en-Provence", "06 00 00 00 00", "camille@example.org"),
        recipientLines = listOf("EXEMPLE LOGICIEL & Cie", "Ressources humaines"),
        placeAndDate = LetterLayout.placeAndDate("Aix-en-Provence", LocalDate.of(2026, 12, 1)),
        subject = "Candidature spontanée - Alternance Développeuse - Camille Martin",
        salutation = "Madame, Monsieur,",
        paragraphs = LetterLayout.paragraphs("Premier <paragraphe>.\n\nSecond\nparagraphe."),
        signatureLines = listOf("Camille Martin"),
    )

    @Test
    fun `writes a valid OOXML package with escaped text`() {
        val out = ByteArrayOutputStream()
        DocxWriter.write(layout, out)

        val entries = mutableMapOf<String, String>()
        ZipInputStream(out.toByteArray().inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.forEach { entries[it.name] = zip.readBytes().toString(Charsets.UTF_8) }
        }
        assertThat(entries.keys).containsExactly(
            "[Content_Types].xml",
            "_rels/.rels",
            "word/styles.xml",
            "word/_rels/document.xml.rels",
            "word/document.xml",
        )
        val doc = entries.getValue("word/document.xml")
        assertThat(doc).contains("EXEMPLE LOGICIEL &amp; Cie")
        assertThat(doc).contains("Premier &lt;paragraphe&gt;.")
        assertThat(doc).contains("Second paragraphe.")
        assertThat(doc).contains("Aix-en-Provence, le 1er décembre 2026")
        assertThat(doc).contains("Objet : Candidature spontanée")
    }

    @Test
    fun `place and date in French`() {
        assertThat(
            LetterLayout.placeAndDate("Marseille", LocalDate.of(2027, 3, 14)),
        ).isEqualTo("Marseille, le 14 mars 2027")
    }
}
