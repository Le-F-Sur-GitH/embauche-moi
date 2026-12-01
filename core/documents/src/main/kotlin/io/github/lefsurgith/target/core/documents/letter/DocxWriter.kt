package io.github.lefsurgith.target.core.documents.letter

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Minimal Word document (OOXML) written from an internal template, without heavy dependency
 * (spec 5.4). Opens in Word, LibreOffice and Google Docs.
 */
object DocxWriter {

    fun write(layout: LetterLayout, out: OutputStream) {
        ZipOutputStream(out).use { zip ->
            zip.entry("[Content_Types].xml", CONTENT_TYPES)
            zip.entry("_rels/.rels", RELS)
            zip.entry("word/styles.xml", STYLES)
            zip.entry("word/_rels/document.xml.rels", DOCUMENT_RELS)
            zip.entry("word/document.xml", document(layout))
        }
    }

    internal fun document(layout: LetterLayout): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>""")
        layout.senderLines.forEach { line(it, spaceAfter = 0) }
        blank()
        layout.recipientLines.forEach { line(it, spaceAfter = 0, align = "right") }
        blank()
        line(layout.placeAndDate, align = "right")
        blank()
        line("Objet : ${layout.subject}", bold = true)
        blank()
        line(layout.salutation)
        layout.paragraphs.forEach { line(it, justify = true) }
        blank()
        layout.signatureLines.forEach { line(it, spaceAfter = 0, align = "right") }
        append("""<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1134" w:right="1134" w:bottom="1134" """)
        append("""w:left="1134" w:header="708" w:footer="708" w:gutter="0"/></w:sectPr>""")
        append("</w:body></w:document>")
    }

    private fun StringBuilder.line(
        text: String,
        bold: Boolean = false,
        align: String? = null,
        justify: Boolean = false,
        spaceAfter: Int = 160,
    ) {
        append("<w:p><w:pPr>")
        append("""<w:spacing w:after="$spaceAfter"/>""")
        when {
            justify -> append("""<w:jc w:val="both"/>""")
            align != null -> append("""<w:jc w:val="$align"/>""")
        }
        append("</w:pPr><w:r>")
        if (bold) append("<w:rPr><w:b/></w:rPr>")
        append("""<w:t xml:space="preserve">""").append(escape(text)).append("</w:t></w:r></w:p>")
    }

    private fun StringBuilder.blank() = append("<w:p/>")

    internal fun escape(text: String): String = text
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        .filter { it == '\t' || it == '\n' || it >= ' ' }

    private fun ZipOutputStream.entry(name: String, content: String) {
        putNextEntry(ZipEntry(name))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private const val CONTENT_TYPES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
<Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
</Types>"""

    private const val RELS = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

    private const val DOCUMENT_RELS = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

    private const val STYLES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:cs="Calibri"/>
<w:sz w:val="22"/><w:lang w:val="fr-FR"/></w:rPr></w:rPrDefault></w:docDefaults>
</w:styles>"""
}
