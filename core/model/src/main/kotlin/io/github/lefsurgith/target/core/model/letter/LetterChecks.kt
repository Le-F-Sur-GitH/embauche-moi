package io.github.lefsurgith.target.core.model.letter

import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.campaign.startText
import io.github.lefsurgith.target.core.model.campaign.startsImmediately
import java.text.Normalizer
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Blocking checks run on every generated letter, without AI: legal name, salutation, sourced
 * facts, campaign consistency, length, blacklist and dashes. The AI check that every claim is
 * supported, and the spelling check, run separately.
 */
object LetterChecks {

    const val MIN_WORDS = 220
    const val MAX_WORDS = 320
    const val EMAIL_MIN_WORDS = 80
    const val EMAIL_MAX_WORDS = 150
    const val GENERIC_SALUTATION = "Madame, Monsieur,"

    data class Context(
        val legalName: String,
        /** Legal names of the other companies in the database: none may appear. */
        val otherLegalNames: Collection<String>,
        /** Expected salutation: generic, or "Madame X," / "Monsieur X," from the contact (point 2). */
        val expectedSalutation: String,
        val excerptIds: Set<Long>,
        val campaign: Campaign,
        val blacklist: List<String>,
        val candidateFullName: String,
    )

    fun check(letter: Letter, ctx: Context): List<String> = buildList {
        val all = listOf(letter.subject, letter.salutation, letter.body, letter.emailBody).joinToString("\n")
        val body = normalize(letter.body)

        // 1. Exact legal name present, no other company named.
        if (!normalize(letter.body + " " + letter.emailBody).contains(normalize(ctx.legalName))) {
            add("La raison sociale exacte « ${ctx.legalName} » n'apparaît pas.")
        }
        ctx.otherLegalNames.asSequence()
            .filter { it.length >= MIN_OTHER_NAME && normalize(it) != normalize(ctx.legalName) }
            .filter { containsWord(normalize(all), normalize(it)) }
            .take(3)
            .forEach { add("Cite une autre entreprise : « $it ».") }

        // 2. Salutation.
        if (letter.salutation.trim() != ctx.expectedSalutation) {
            add("Formule d'appel attendue : « ${ctx.expectedSalutation} ».")
        }

        // 3. Facts tied to collected excerpts.
        letter.facts.filter { it.excerptId !in ctx.excerptIds }.forEach {
            add("Affirmation sans extrait collecté : « ${it.claim.take(80)} ».")
        }

        // 4. Length.
        val words = wordCount(letter.body)
        if (words !in
            MIN_WORDS..MAX_WORDS
        ) {
            add("Longueur de la lettre : $words mots (attendu $MIN_WORDS à $MAX_WORDS).")
        }
        val emailWords = wordCount(letter.emailBody)
        if (emailWords !in EMAIL_MIN_WORDS..EMAIL_MAX_WORDS) {
            add("Longueur du mail : $emailWords mots (attendu $EMAIL_MIN_WORDS à $EMAIL_MAX_WORDS).")
        }

        // 5. Blacklist and em dash.
        val normalizedAll = normalize(all)
        ctx.blacklist.filter { it.isNotBlank() && normalizedAll.contains(normalize(it)) }
            .forEach { add("Formule interdite : « $it ».") }
        if (all.contains(EM_DASH)) add("Contient un tiret cadratin.")

        // 6. Contract, job and start date consistent with the campaign.
        val criteria = ctx.campaign.criteria
        if (criteria.contracts.none { contractMentioned(body, it.label) }) {
            add("Le type de contrat (${criteria.contracts.joinToString { it.label }}) n'est pas mentionné.")
        }
        val subjectContract = criteria.contracts.any { normalize(letter.subject).contains(normalize(it.label)) }
        if (!subjectContract) add("L'objet ne mentionne pas le contrat.")
        if (!normalize(
                letter.subject,
            ).contains(normalize(ctx.candidateFullName))
        ) {
            add("L'objet ne contient pas le nom du candidat.")
        }
        if (criteria.startsImmediately) {
            if (listOf("immediat", "des maintenant", "des a present", "des que possible").none { it in body }) {
                add("La disponibilité immédiate n'est pas mentionnée.")
            }
        } else if (criteria.startDate.isNotBlank()) {
            val date = runCatching { LocalDate.parse(criteria.startDate) }.getOrNull()
            if (date != null &&
                !mentionsStart(body, date)
            ) {
                add("La date de début (${frenchMonthYear(date)}) n'est pas mentionnée.")
            }
        }
        val jobs = criteria.romeJobs.map { it.label } + criteria.freeJobTitles
        if (jobs.isNotEmpty() && jobs.none { jobMentioned(body, it) }) add("Le poste visé n'est pas mentionné.")
    }

    /** `Candidature spontanée - <Contrat> <Poste> - <Prénom Nom>`. */
    fun subject(contract: String, job: String, fullName: String) =
        "Candidature spontanée - $contract $job - $fullName".replace(Regex("\\s+"), " ").trim()

    fun wordCount(text: String): Int = text.split(Regex("[\\s'’]+")).count { w -> w.any(Char::isLetterOrDigit) }

    fun frenchMonthYear(date: LocalDate): String = date.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.FRENCH))

    private fun mentionsStart(body: String, date: LocalDate): Boolean {
        val month = normalize(date.format(DateTimeFormatter.ofPattern("MMMM", Locale.FRENCH)))
        val numeric = "%02d/%d".format(date.monthValue, date.year)
        return (body.contains(month) && body.contains(date.year.toString())) || body.contains(numeric)
    }

    private fun contractMentioned(body: String, label: String): Boolean {
        val l = normalize(label)
        return body.contains(l) ||
            (l == "alternance" && (body.contains("apprentissage") || body.contains("contrat de professionnalisation")))
    }

    /** A job title counts as mentioned when its main word (first long word of each variant) appears. */
    private fun jobMentioned(body: String, job: String): Boolean = normalize(job)
        .split('/').map { it.trim() }
        .mapNotNull { variant -> variant.split(' ').firstOrNull { it.length >= 5 } }
        .any { body.contains(it.take(it.length - 1)) }

    private fun containsWord(haystack: String, needle: String) =
        Regex("(^|[^a-z0-9])" + Regex.escape(needle) + "($|[^a-z0-9])").containsMatchIn(haystack)

    internal fun normalize(text: String): String = Normalizer.normalize(text.replace('’', '\''), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .lowercase()
        .replace(Regex("\\s+"), " ")

    private const val EM_DASH = '—'
    private const val MIN_OTHER_NAME = 4
}
