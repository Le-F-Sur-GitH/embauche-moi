package io.github.lefsurgith.target.core.ai.cv

import io.github.lefsurgith.target.core.model.cv.CvParsed
import java.text.Normalizer

/**
 * Flags extracted items that cannot be found in the CV text (spec 2.2, "aucun fait inventé").
 * Purely textual, no AI: accents, case and spacing are ignored. A flag is a warning for the review
 * screen, not proof of invention (the model may have legitimately shortened a phrase).
 */
object CvGroundingCheck {

    data class Warning(val section: String, val value: String)

    fun check(parsed: CvParsed, cvText: String): List<Warning> {
        val haystack = normalize(cvText)
        fun missing(value: String) = value.isNotBlank() && normalize(value) !in haystack

        return buildList {
            parsed.skills.filter(::missing).forEach { add(Warning("Compétences", it)) }
            parsed.tools.filter(::missing).forEach { add(Warning("Outils", it)) }
            parsed.softSkills.filter(::missing).forEach { add(Warning("Qualités", it)) }
            parsed.certifications.filter(::missing).forEach { add(Warning("Certifications", it)) }
            parsed.experiences.forEach { exp ->
                if (missing(exp.company)) add(Warning("Expériences", exp.company))
                if (missing(exp.title)) add(Warning("Expériences", exp.title))
            }
            parsed.education.forEach { edu ->
                if (missing(edu.school)) add(Warning("Formation", edu.school))
            }
        }
    }

    internal fun normalize(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(DIACRITICS, "")
        .lowercase()
        .replace(NON_ALNUM, " ")
        .replace(SPACES, " ")
        .trim()

    private val DIACRITICS = Regex("\\p{Mn}+")
    private val NON_ALNUM = Regex("[^a-z0-9+#]+")
    private val SPACES = Regex("\\s+")
}
