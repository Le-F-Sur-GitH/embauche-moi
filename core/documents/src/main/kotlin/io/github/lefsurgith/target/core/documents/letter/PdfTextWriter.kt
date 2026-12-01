package io.github.lefsurgith.target.core.documents.letter

import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.StaticLayout
import android.text.TextPaint
import java.io.OutputStream

/** Simple Markdown-like document to PDF (headings `#`, `##`, bullets `-`), A4, paginated. Used for briefings. */
object PdfTextWriter {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 48
    private const val WIDTH = PAGE_WIDTH - 2 * MARGIN

    fun write(markdown: String, out: OutputStream) {
        val doc = PdfDocument()
        val body = TextPaint().apply {
            isAntiAlias = true
            textSize = 10.5f
            typeface = Typeface.SANS_SERIF
        }
        val h1 = TextPaint(body).apply {
            textSize = 17f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val h2 = TextPaint(body).apply {
            textSize = 12.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        var number = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, number).create())
        var y = MARGIN.toFloat()
        markdown.lines().forEach { raw ->
            val (text, paint, before) = when {
                raw.startsWith("## ") -> Triple(raw.removePrefix("## "), h2, 10f)
                raw.startsWith("# ") -> Triple(raw.removePrefix("# "), h1, 0f)
                raw.startsWith("- ") -> Triple("•  " + raw.removePrefix("- "), body, 0f)
                raw.isBlank() -> Triple("", body, 0f)
                else -> Triple(raw, body, 0f)
            }
            if (text.isEmpty()) {
                y += 6
                return@forEach
            }
            val layout = StaticLayout.Builder.obtain(
                text,
                0,
                text.length,
                paint,
                WIDTH,
            ).setLineSpacing(1.5f, 1f).build()
            y += before
            if (y + layout.height > PAGE_HEIGHT - MARGIN) {
                doc.finishPage(page)
                number++
                page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, number).create())
                y = MARGIN.toFloat()
            }
            page.canvas.save()
            page.canvas.translate(MARGIN.toFloat(), y)
            layout.draw(page.canvas)
            page.canvas.restore()
            y += layout.height + 3
        }
        doc.finishPage(page)
        doc.writeTo(out)
        doc.close()
    }
}
