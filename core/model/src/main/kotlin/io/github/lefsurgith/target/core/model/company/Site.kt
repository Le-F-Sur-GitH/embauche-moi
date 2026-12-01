package io.github.lefsurgith.target.core.model.company

import io.github.lefsurgith.target.core.model.Siren
import java.text.Normalizer

/** Outcome of the official website identification (spec 3.2, step 3). */
enum class SiteStatus(val label: String) {
    /** Legal notice shows the company's SIREN. */
    VALIDATED_SIREN("Site validé par le SIREN"),

    /** Legal notice shows the exact legal name and no other SIREN. */
    VALIDATED_NAME("Site validé par la raison sociale"),

    /** A candidate's legal notice names another company: never used (spec 11.1 trap). */
    OTHER_COMPANY("Le site appartient à une autre entreprise"),

    /** No candidate could be validated: no site, no guess. */
    NOT_FOUND("Aucun site validé"),
}

/** Page kinds collected on a validated site (spec 3.2, step 4). */
enum class ExcerptCategory(val label: String) {
    HOME("Accueil"),
    ABOUT("À propos"),
    SERVICES("Services"),
    CAREERS("Carrières"),
    NEWS("Actualités"),
    LEGAL("Mentions légales"),
    CONTACT("Contact"),
}

/** Text taken from one page of the validated site, with its source (spec 3.2, 5.2). */
data class CompanyExcerpt(
    val id: Long = 0,
    val siren: String,
    val url: String,
    val category: ExcerptCategory,
    val title: String,
    val text: String,
    val fetchedAtEpochMillis: Long,
)

/**
 * Decides whether a legal notice page belongs to a company (spec 3.2, step 3). Deterministic: the AI
 * may propose candidate sites, only this check validates one.
 */
object LegalNoticeCheck {

    sealed interface Verdict {
        data object SirenMatch : Verdict

        data object NameMatch : Verdict

        data class OtherCompany(val sirens: Set<String>) : Verdict

        data object NoEvidence : Verdict
    }

    fun check(pageText: String, siren: String, legalName: String): Verdict {
        val found = sirensIn(pageText)
        if (siren in found) return Verdict.SirenMatch
        if (found.isNotEmpty()) return Verdict.OtherCompany(found)
        val name = normalize(legalName)
        if (name.length >= MIN_NAME_LENGTH &&
            Regex("(^|[^a-z0-9])" + Regex.escape(name) + "($|[^a-z0-9])").containsMatchIn(normalize(pageText))
        ) {
            return Verdict.NameMatch
        }
        return Verdict.NoEvidence
    }

    /**
     * SIRENs written on a page: 9 digits (spaces, dots or non-breaking spaces allowed) passing the
     * Luhn check, or the first 9 digits of a 14-digit SIRET.
     */
    fun sirensIn(text: String): Set<String> {
        val compact = text.replace(' ', ' ').replace(' ', ' ')
        val result = mutableSetOf<String>()
        SIRET.findAll(compact).forEach { m ->
            val digits = m.value.filter(Char::isDigit)
            Siren.parse(digits.take(9))?.let { result += it.value }
        }
        SIREN.findAll(compact).forEach { m ->
            Siren.parse(m.value.filter(Char::isDigit))?.let { result += it.value }
        }
        return result
    }

    private fun normalize(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(DIACRITICS, "")
        .lowercase()
        .replace(NON_ALNUM, " ")
        .replace(SPACES, " ")
        .trim()

    private const val MIN_NAME_LENGTH = 4
    private val SIRET = Regex("(?<![0-9])\\d{3}[ .]?\\d{3}[ .]?\\d{3}[ .]?\\d{5}(?![0-9])")
    private val SIREN = Regex("(?<![0-9])\\d{3}[ .]?\\d{3}[ .]?\\d{3}(?![0-9 .]?\\d)")
    private val DIACRITICS = Regex("\\p{Mn}+")
    private val NON_ALNUM = Regex("[^a-z0-9]+")
    private val SPACES = Regex("\\s+")
}

/** Candidate domains derived from a company name, to be validated, never trusted (spec 3.2, step 3). */
object DomainCandidates {

    fun fromNames(vararg names: String): List<String> = names
        .flatMap { slugs(it) }
        .flatMap { slug -> listOf("$slug.fr", "$slug.com") }
        .distinct()
        .take(MAX)

    private fun slugs(name: String): List<String> {
        val base = Normalizer.normalize(name, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()
            .replace(Regex("\\(.*?\\)"), " ")
            .replace(LEGAL_FORMS, " ")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
        if (base.length < 3) return emptyList()
        val words = base.split(' ').filter(String::isNotEmpty)
        return listOf(words.joinToString(""), words.joinToString("-")).filter { it.length in 3..40 }.distinct()
    }

    private const val MAX = 6
    private val LEGAL_FORMS = Regex("\\b(sas|sasu|sarl|eurl|sa|sci|snc|scop|selarl|groupe|group|france)\\b")
}
