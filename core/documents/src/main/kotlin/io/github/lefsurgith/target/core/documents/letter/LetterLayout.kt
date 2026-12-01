package io.github.lefsurgith.target.core.documents.letter

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Content of a French cover letter, in reading order (spec 5.4). */
data class LetterLayout(
    val senderLines: List<String>,
    val recipientLines: List<String>,
    val placeAndDate: String,
    val subject: String,
    val salutation: String,
    val paragraphs: List<String>,
    val signatureLines: List<String>,
) {
    companion object {
        /** "Aix-en-Provence, le 1er décembre 2026". */
        fun placeAndDate(city: String, date: LocalDate): String {
            val day = if (date.dayOfMonth == 1) "1er" else date.dayOfMonth.toString()
            val month = date.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.FRENCH))
            return "$city, le $day $month"
        }

        fun paragraphs(body: String): List<String> = body.split(Regex("\\n\\s*\\n")).map {
            it.replace(Regex("\\s*\\n\\s*"), " ").trim()
        }.filter(String::isNotEmpty)
    }
}
