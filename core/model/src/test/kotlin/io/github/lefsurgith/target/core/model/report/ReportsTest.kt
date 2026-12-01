package io.github.lefsurgith.target.core.model.report

import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.model.campaign.LetterTone
import io.github.lefsurgith.target.core.model.mail.ReplyClass
import java.util.zip.ZipInputStream
import org.junit.Test

class ReportsTest {

    private fun row(
        tone: LetterTone,
        reply: ReplyClass?,
        sent: Boolean = true,
        naf: String = "62.01Z",
        campaign: String = "A",
    ) = ReportRow(
        campaign, "EXEMPLE", "552100554", "Aix", naf, "rh@exemple.fr", tone, "SENT",
        if (sent) "2026-12-01" else "", "", reply, "",
    )

    @Test
    fun ratesCountOnlyHumanAnswers() {
        val d = Reports.dashboard(
            listOf(
                row(LetterTone.PRO_SOBRE, ReplyClass.INTERVIEW),
                row(LetterTone.PRO_SOBRE, ReplyClass.AUTO_REPLY),
                row(LetterTone.PRO_SOBRE, ReplyClass.BOUNCE),
                row(LetterTone.PRO_SOBRE, ReplyClass.NEGATIVE),
                row(LetterTone.PRO_SOBRE, null, sent = false),
            ),
        )
        assertThat(d.total.sent).isEqualTo(4)
        assertThat(d.total.answered).isEqualTo(2)
        assertThat(d.total.interviews).isEqualTo(1)
        assertThat(d.suggestedTone).isNull()
    }

    @Test
    fun toneIsSuggestedOnlyWithEnoughMailsOnTwoTones() {
        val pro = List(10) { row(LetterTone.PRO_SOBRE, if (it < 3) ReplyClass.POSITIVE else null) }
        val warm = List(10) { row(LetterTone.CHALEUREUX, if (it < 1) ReplyClass.POSITIVE else null) }
        assertThat(Reports.dashboard(pro + warm).suggestedTone).isEqualTo("Pro sobre")
        assertThat(Reports.dashboard(pro + warm.take(9)).suggestedTone).isNull()
        assertThat(Reports.dashboard(pro).suggestedTone).isNull()
    }

    @Test
    fun csvIsExcelFriendlyAndNeutralisesFormulas() {
        val text =
            String(
                Reports.csv(listOf(row(LetterTone.DIRECT, null).copy(company = "=HYPERLINK(\"x\")"))),
                Charsets.UTF_8,
            )
        assertThat(text).startsWith("\uFEFF\"Campagne\";")
        assertThat(text).contains("\"'=HYPERLINK(\"\"x\"\")\"")
    }

    @Test
    fun xlsxHasTheSheetWithEscapedValues() {
        val bytes = Reports.xlsx(listOf(row(LetterTone.DIRECT, ReplyClass.POSITIVE).copy(company = "A & B <SAS>")))
        val entries = mutableMapOf<String, String>()
        ZipInputStream(bytes.inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.forEach { entries[it.name] = zip.readBytes().toString(Charsets.UTF_8) }
        }
        assertThat(entries.keys).containsAtLeast("[Content_Types].xml", "xl/workbook.xml", "xl/worksheets/sheet1.xml")
        assertThat(entries.getValue("xl/worksheets/sheet1.xml")).contains("A &amp; B &lt;SAS&gt;")
        assertThat(entries.getValue("xl/worksheets/sheet1.xml")).contains("""<c r="L1" t="inlineStr">""")
    }
}
