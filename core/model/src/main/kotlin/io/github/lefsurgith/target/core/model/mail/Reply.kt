package io.github.lefsurgith.target.core.model.mail

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** Classes of spec 7.5. */
enum class ReplyClass(val label: String) {
    POSITIVE("Réponse positive"),
    INTERVIEW("Entretien proposé"),
    NEGATIVE("Refus"),
    AUTO_REPLY("Réponse automatique"),
    OPT_OUT("Opposition"),
    BOUNCE("Adresse invalide"),
    OTHER("Autre"),
    ;

    /** Any real answer stops the follow-up (spec 7.3); an automatic reply does not. */
    val stopsFollowUp: Boolean get() = this != AUTO_REPLY

    val notifies: Boolean get() = this == POSITIVE || this == INTERVIEW
}

/** Interview details written in the reply (spec 7.10). Missing elements stay null. */
data class InterviewSlot(
    val date: LocalDate?,
    val time: LocalTime?,
    val place: String?,
    val videoLink: String?,
    val contactName: String?,
) {
    fun startOrNull(): Instant? = date?.atTime(time ?: LocalTime.of(9, 0))?.atZone(SendSchedule.ZONE)?.toInstant()
}

/** Deterministic rules applied before (and over) the AI (spec 7.5, 10). */
object ReplyRules {
    private val STOP = Regex("(?im)^\\s*(stop|désinscription|desinscription)\\s*[.!]?\\s*$")
    private val OPT_OUT_PHRASES = listOf(
        "ne plus recevoir",
        "ne plus être contacté",
        "ne plus etre contacte",
        "ne plus me contacter",
        "ne plus nous contacter",
        "retirez mon adresse",
        "retirer notre adresse",
    )

    /** The user's own reply rules (no AI needed): STOP or explicit refusal of contact. */
    fun isOptOut(text: String): Boolean {
        val head = ownText(text).take(1_500)
        return STOP.containsMatchIn(head) || OPT_OUT_PHRASES.any { head.lowercase().contains(it) }
    }

    /** The part written by the sender, without the quoted original message (which holds our footer). */
    fun ownText(text: String): String = text.lineSequence()
        .takeWhile { line -> QUOTE_STARTS.none { it.containsMatchIn(line) } }
        .joinToString("\n")
        .trim()

    private val QUOTE_STARTS = listOf(
        Regex("^\\s*>"),
        Regex("a écrit\\s*:\\s*$"),
        Regex("(?i)wrote\\s*:\\s*$"),
        Regex("(?i)^\\s*-{2,}\\s*(message d'origine|original message|message transféré)"),
        Regex("(?i)^\\s*(de|from)\\s*:\\s*.+@"),
    )

    /** Workdays after [from] (spec 7.3 "J+10 ouvrés"). */
    fun addWorkdays(from: Instant, days: Int): Instant {
        var date = from.atZone(SendSchedule.ZONE)
        var left = days
        while (left > 0) {
            date = date.plusDays(1)
            if (date.dayOfWeek != DayOfWeek.SATURDAY && date.dayOfWeek != DayOfWeek.SUNDAY) left--
        }
        return date.toInstant()
    }
}

/** French phone numbers published on a site (spec 7.9), normalised to 10 digits. */
object PhoneNumbers {
    private val FR = Regex("(?<![\\d+])(?:\\+33\\s?\\(?0?\\)?\\s?|0033\\s?|0)([1-9])((?:[\\s.\\-]?\\d{2}){4})(?!\\d)")

    fun extract(text: String): Set<String> = FR.findAll(text).map {
        "0" + it.groupValues[1] +
            it.groupValues[2].filter(Char::isDigit)
    }
        .filter { it.length == 10 }.toSet()

    /** Incoming number in any format to the same 10 digits, or null for foreign or hidden numbers. */
    fun normalize(raw: String?): String? {
        val digits = raw?.filter { it.isDigit() || it == '+' } ?: return null
        val national = when {
            digits.startsWith("+33") -> "0" + digits.removePrefix("+33")
            digits.startsWith("0033") -> "0" + digits.removePrefix("0033")
            else -> digits
        }
        return national.takeIf { it.length == 10 && it.startsWith("0") && it.all(Char::isDigit) }
    }
}
