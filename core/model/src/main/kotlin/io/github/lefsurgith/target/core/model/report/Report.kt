package io.github.lefsurgith.target.core.model.report

import io.github.lefsurgith.target.core.model.campaign.LetterTone
import io.github.lefsurgith.target.core.model.mail.ReplyClass
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** One line of the tracking export (spec 8): one application. */
data class ReportRow(
    val campaign: String,
    val company: String,
    val siren: String,
    val city: String,
    val naf: String,
    val contact: String,
    val tone: LetterTone,
    val status: String,
    val sentAt: String,
    val followedUpAt: String,
    val reply: ReplyClass?,
    val replySummary: String,
) {
    val sent: Boolean get() = sentAt.isNotEmpty()

    /** A human answer: not automatic, not a bounce. */
    val answered: Boolean get() = reply != null && reply != ReplyClass.AUTO_REPLY && reply != ReplyClass.BOUNCE

    val interview: Boolean get() = reply == ReplyClass.INTERVIEW

    /** Positive outcome used for the tone ranking. */
    val positive: Boolean get() = reply == ReplyClass.INTERVIEW || reply == ReplyClass.POSITIVE
}

data class Rate(val label: String, val sent: Int, val answered: Int, val positive: Int, val interviews: Int) {
    val answerRate: Double get() = if (sent == 0) 0.0 else answered.toDouble() / sent
    val positiveRate: Double get() = if (sent == 0) 0.0 else positive.toDouble() / sent
}

data class Dashboard(
    val total: Rate,
    val byCampaign: List<Rate>,
    val byTone: List<Rate>,
    val bySector: List<Rate>,
    /** Null while no tone has enough mails to compare (spec L10: suggestion only when meaningful). */
    val suggestedTone: String?,
)

object Reports {
    /** Below this many sent mails per tone, no tone is suggested: the difference would be noise. */
    const val MIN_SENT_PER_TONE = 10

    fun dashboard(rows: List<ReportRow>, sectorLabel: (String) -> String = { it }): Dashboard {
        val sent = rows.filter { it.sent }
        fun rate(label: String, list: List<ReportRow>) =
            Rate(label, list.size, list.count { it.answered }, list.count { it.positive }, list.count { it.interview })
        val byTone = sent.groupBy {
            it.tone
        }.map { (tone, list) -> rate(tone.label, list) }.sortedByDescending { it.sent }
        val eligible = byTone.filter { it.sent >= MIN_SENT_PER_TONE }
        val best = eligible.maxByOrNull { it.positiveRate }
        val suggested = best?.takeIf {
            eligible.size >= 2 && it.positive > 0 &&
                eligible.count { e -> e.positiveRate == it.positiveRate } == 1
        }
        return Dashboard(
            total = rate("Total", sent),
            byCampaign = sent.groupBy { it.campaign }.map { (c, list) -> rate(c, list) }.sortedByDescending { it.sent },
            byTone = byTone,
            bySector = sent.groupBy {
                sectorLabel(it.naf.take(2))
            }.map { (s, list) -> rate(s, list) }.sortedByDescending { it.sent },
            suggestedTone = suggested?.label,
        )
    }

    val HEADER = listOf(
        "Campagne", "Entreprise", "SIREN", "Ville", "NAF", "Contact", "Ton", "Statut",
        "Envoyée le", "Relancée le", "Réponse", "Résumé de la réponse",
    )

    private fun ReportRow.cells() = listOf(
        campaign, company, siren, city, naf, contact, tone.label, status, sentAt, followedUpAt,
        reply?.label.orEmpty(), replySummary,
    )

    /** CSV for French Excel: UTF-8 with BOM, semicolons, quoted cells, formula injection neutralised. */
    fun csv(rows: List<ReportRow>): ByteArray {
        val text = buildString {
            append(BOM)
            (listOf(HEADER) + rows.map { it.cells() }).forEach { line ->
                append(line.joinToString(";") { quote(safeCell(it)) })
                append("\r\n")
            }
        }
        return text.toByteArray(Charsets.UTF_8)
    }

    /** Minimal valid XLSX (one sheet, inline strings), no library needed. */
    fun xlsx(rows: List<ReportRow>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun put(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            put(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>""",
            )
            put(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>""",
            )
            put(
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
<sheets><sheet name="Suivi" sheetId="1" r:id="rId1"/></sheets>
</workbook>""",
            )
            put(
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
</Relationships>""",
            )
            val sheet = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
                (listOf(HEADER) + rows.map { it.cells() }).forEachIndexed { r, line ->
                    append("""<row r="${r + 1}">""")
                    line.forEachIndexed { c, value ->
                        append("""<c r="${column(c)}${r + 1}" t="inlineStr"><is><t xml:space="preserve">""")
                        append(xml(value))
                        append("</t></is></c>")
                    }
                    append("</row>")
                }
                append("</sheetData></worksheet>")
            }
            put("xl/worksheets/sheet1.xml", sheet)
        }
        return out.toByteArray()
    }

    /** A cell starting with = + - @ would run as a formula in Excel: prefix it. */
    internal fun safeCell(value: String): String = if (value.firstOrNull() in FORMULA_STARTS) "'$value" else value

    private const val BOM = '\uFEFF'

    private val FORMULA_STARTS = setOf('=', '+', '-', '@', '\t', '\r')

    private fun quote(value: String) = "\"" + value.replace("\"", "\"\"") + "\""

    private fun column(index: Int): String {
        var i = index
        val sb = StringBuilder()
        do {
            sb.insert(0, 'A' + i % 26)
            i = i / 26 - 1
        } while (i >= 0)
        return sb.toString()
    }

    private fun xml(value: String) = value
        .filter { it == '\t' || it == '\n' || it == '\r' || it >= ' ' }
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
