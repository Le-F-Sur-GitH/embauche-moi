package io.github.lefsurgith.target.core.documents.letter

import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.OutputStream

/** French letter as PDF with the platform `PdfDocument` (spec 5.4), A4, paginated. */
object PdfLetterWriter {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 56
    private const val CONTENT_WIDTH = PAGE_WIDTH - 2 * MARGIN
    private const val FONT_SIZE = 11f
    private const val PARAGRAPH_GAP = 10

    fun write(layout: LetterLayout, out: OutputStream) {
        val doc = PdfDocument()
        val regular = TextPaint().apply {
            isAntiAlias = true
            textSize = FONT_SIZE
            typeface = Typeface.SERIF
        }
        val bold = TextPaint(regular).apply { typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD) }
        val blocks = buildList {
            add(Block(layout.senderLines.joinToString("\n"), regular, Layout.Alignment.ALIGN_NORMAL, gapAfter = 24))
            add(
                Block(
                    layout.recipientLines.joinToString("\n"),
                    regular,
                    Layout.Alignment.ALIGN_OPPOSITE,
                    gapAfter = 24,
                ),
            )
            add(Block(layout.placeAndDate, regular, Layout.Alignment.ALIGN_OPPOSITE, gapAfter = 24))
            add(Block("Objet : ${layout.subject}", bold, Layout.Alignment.ALIGN_NORMAL, gapAfter = 18))
            add(Block(layout.salutation, regular, Layout.Alignment.ALIGN_NORMAL, gapAfter = PARAGRAPH_GAP))
            layout.paragraphs.forEach {
                add(Block(it, regular, Layout.Alignment.ALIGN_NORMAL, gapAfter = PARAGRAPH_GAP, justify = true))
            }
            add(
                Block(
                    layout.signatureLines.joinToString("\n"),
                    regular,
                    Layout.Alignment.ALIGN_OPPOSITE,
                    gapAfter = 0,
                    topGap = 18,
                ),
            )
        }
        var pageNumber = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
        var y = MARGIN.toFloat()
        for (block in blocks) {
            val staticLayout = block.layout()
            y += block.topGap
            if (y + staticLayout.height > PAGE_HEIGHT - MARGIN && y > MARGIN) {
                doc.finishPage(page)
                pageNumber++
                page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
                y = MARGIN.toFloat()
            }
            page.canvas.save()
            page.canvas.translate(MARGIN.toFloat(), y)
            staticLayout.draw(page.canvas)
            page.canvas.restore()
            y += staticLayout.height + block.gapAfter
        }
        doc.finishPage(page)
        doc.writeTo(out)
        doc.close()
    }

    private class Block(
        val text: String,
        val paint: TextPaint,
        val alignment: Layout.Alignment,
        val gapAfter: Int,
        val justify: Boolean = false,
        val topGap: Int = 0,
    ) {
        fun layout(): StaticLayout = StaticLayout.Builder.obtain(text, 0, text.length, paint, CONTENT_WIDTH)
            .setAlignment(alignment)
            .setLineSpacing(2f, 1f)
            .apply {
                if (justify) setJustificationMode(android.graphics.text.LineBreaker.JUSTIFICATION_MODE_INTER_WORD)
            }
            .build()
    }
}
