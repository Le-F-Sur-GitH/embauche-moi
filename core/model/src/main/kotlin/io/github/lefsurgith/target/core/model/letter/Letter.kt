package io.github.lefsurgith.target.core.model.letter

import io.github.lefsurgith.target.core.model.campaign.LetterTone
import kotlinx.serialization.Serializable

/** Letter states (spec 7.6): generated, then READY or BLOCKED after the checks of spec 5.3. */
enum class LetterStatus { READY, BLOCKED }

/** One statement about the company and the excerpt that supports it (spec 5.2). */
@Serializable
data class LetterFact(val claim: String, val excerptId: Long)

/** A generated application: letter, short e-mail and subject (spec 5.4). */
data class Letter(
    val campaignId: Long,
    val siren: String,
    val tone: LetterTone,
    val subject: String,
    val salutation: String,
    val body: String,
    val emailBody: String,
    val facts: List<LetterFact>,
    val status: LetterStatus,
    val blockReasons: List<String>,
    val attempts: Int,
    val generatedAtEpochMillis: Long,
)

/** Default list of AI-sounding phrases never allowed in a letter (spec 2.4, configurable). */
object DefaultBlacklist {
    val PHRASES = listOf(
        "passionné",
        "passionnée",
        "dans un monde en constante évolution",
        "en constante évolution",
        "n'hésitez pas",
        "je me permets",
        "fort de mon expérience",
        "forte de mon expérience",
        "véritable atout",
        "synergie",
        "levier",
        "valeur ajoutée",
        "dynamique et motivé",
        "au sein de votre prestigieuse",
        "votre entreprise renommée",
        "relever de nouveaux défis",
        "je suis convaincu que",
        "je suis convaincue que",
        "pierre à l'édifice",
        "monde du travail",
    )
}
