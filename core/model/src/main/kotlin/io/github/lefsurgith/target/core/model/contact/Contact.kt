package io.github.lefsurgith.target.core.model.contact

import java.text.Normalizer

/** Confidence levels of spec 6.2. */
enum class ContactLevel(val label: String, val sendable: Boolean) {
    /** HR or recruitment e-mail published on the validated site. */
    A("E-mail RH publié sur le site officiel", true),

    /** Generic e-mail published on the validated site (or in an offer of the same SIREN, L11). */
    B("E-mail générique publié sur le site officiel", true),

    /** Deduced address (rh@, recrutement@...) on the validated domain, MX checked: only if enabled. */
    C("Adresse déduite, domaine vérifié", false),

    /** Nothing usable: application folder or contact form only. */
    D("Pas d'e-mail utilisable", false),
}

enum class ContactKind { HR_EMAIL, GENERIC_EMAIL, DEDUCED_EMAIL, FORM, NONE }

enum class Gender { FEMALE, MALE }

data class Contact(
    val siren: String,
    val email: String?,
    val name: String?,
    val role: String?,
    /** Only set when the role's grammar makes it certain ("Chargée", "Directrice"...). */
    val gender: Gender?,
    val sourceUrl: String?,
    val level: ContactLevel,
    val kind: ContactKind,
    val note: String? = null,
) {
    /** Spec 5.2: named salutation only with a known contact and a certain gender. */
    val salutation: String
        get() = when {
            name != null && gender == Gender.FEMALE -> "Madame ${name.substringAfterLast(' ')},"
            name != null && gender == Gender.MALE -> "Monsieur ${name.substringAfterLast(' ')},"
            else -> "Madame, Monsieur,"
        }
}

/** A person published on the site with a role (spec 6.1: names only from the official site). */
data class PublishedPerson(val name: String, val role: String, val gender: Gender?, val sourceUrl: String)

/** An address found on a page of the validated site. */
data class FoundEmail(val email: String, val sourceUrl: String, val kind: ContactKind, val sameDomain: Boolean)

/**
 * Reads e-mails and named recruiters from the text of the validated site (spec 6.1). Never builds
 * an address from a person's name (`prenom.nom@` is forbidden).
 */
object ContactExtraction {

    fun emails(text: String, sourceUrl: String, siteDomain: String): List<FoundEmail> {
        val deobfuscated = text
            .replace(Regex("\\s*[\\[(]\\s*(at|arobase)\\s*[\\])]\\s*", RegexOption.IGNORE_CASE), "@")
            .replace(Regex("\\s+arobase\\s+", RegexOption.IGNORE_CASE), "@")
            .replace(Regex("\\s*[\\[(]\\s*(dot|point)\\s*[\\])]\\s*", RegexOption.IGNORE_CASE), ".")
        return EMAIL.findAll(deobfuscated)
            .map { it.value.trim('.').lowercase() }
            .filterNot { email -> EXCLUDED.any { email.substringBefore('@').contains(it) } }
            .filterNot { it.endsWith(".png") || it.endsWith(".jpg") || it.endsWith(".webp") }
            .distinct()
            .map { email ->
                val domain = email.substringAfter('@')
                FoundEmail(
                    email = email,
                    sourceUrl = sourceUrl,
                    kind = if (isHr(email, deobfuscated)) ContactKind.HR_EMAIL else ContactKind.GENERIC_EMAIL,
                    sameDomain = sameDomain(domain, siteDomain),
                )
            }
            .toList()
    }

    /** "Camille Martin, Chargée de recrutement" style mentions near an HR role. */
    fun people(text: String, sourceUrl: String): List<PublishedPerson> = PERSON.findAll(text).mapNotNull { m ->
        val name = m.groupValues[1].trim()
        val role = m.groupValues[2].trim().trimEnd('.', ',')
        val normalizedRole = normalize(role)
        if (HR_ROLE_WORDS.none { normalizedRole.contains(it) }) return@mapNotNull null
        PublishedPerson(name, role, genderOf(normalizedRole), sourceUrl)
    }.distinctBy { it.name }.toList()

    fun sameDomain(a: String, b: String): Boolean =
        a.removePrefix("www.").lowercase() == b.removePrefix("www.").lowercase()

    private fun isHr(email: String, text: String): Boolean {
        val local = normalize(email.substringBefore('@'))
        if (HR_LOCAL_PARTS.any { local.contains(it) }) return true
        // An address written right after a recruitment mention counts as the recruitment address.
        val index = text.lowercase().indexOf(email)
        if (index < 0) return false
        val before = normalize(text.substring(maxOf(0, index - CONTEXT_CHARS), index))
        return HR_CONTEXT_WORDS.any { before.contains(it) }
    }

    private fun genderOf(role: String): Gender? = when {
        FEMININE.any { Regex("\\b$it\\b").containsMatchIn(role) } -> Gender.FEMALE
        MASCULINE.any { Regex("\\b$it\\b").containsMatchIn(role) } -> Gender.MALE
        else -> null
    }

    private fun normalize(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "").lowercase()

    private const val CONTEXT_CHARS = 80
    private val EMAIL = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val EXCLUDED =
        listOf(
            "noreply", "no-reply", "nepasrepondre", "ne-pas-repondre", "dpo", "rgpd", "gdpr", "privacy",
            "webmaster", "abuse", "postmaster",
        )
    private val HR_LOCAL_PARTS =
        listOf(
            "rh", "drh", "recrut", "job", "carriere", "career", "talent", "hr", "emploi", "candidat",
            "ressources-humaines", "ressourceshumaines",
        )
    private val HR_CONTEXT_WORDS =
        listOf("recrutement", "candidature", "ressources humaines", "rejoindre", "postuler", "cv")
    private val HR_ROLE_WORDS =
        listOf("rh", "recrut", "ressources humaines", "talent", "drh", "people", "human resources")
    private val FEMININE =
        listOf(
            "chargee",
            "directrice",
            "responsable rh f",
            "assistante",
            "gestionnaire rh f",
            "coordinatrice",
            "recruteuse",
        )
    private val MASCULINE = listOf("charge", "directeur", "assistant", "coordinateur", "recruteur")
    private val PERSON =
        Regex("([A-ZÉÈ][a-zéèëêïîôç-]+(?: [A-ZÉÈ][A-Za-zéèëêïîôç-]+){1,2})\\s*[,:\\-]\\s*((?:[A-Za-zéèêàç'/]+ ?){1,6})")
}
