package io.github.lefsurgith.target.core.model.company

import kotlinx.serialization.Serializable

/** One argument of a score, tied to the page it comes from (spec 3.2 step 5). */
@Serializable
data class SourcedReason(val text: String, val sourceUrl: String)

@Serializable
enum class ScoreVerdict { KEEP, REJECT }

/** AI score of a company for a campaign (spec 3.3), with the cross-check of a second model (3.2 step 6). */
data class CompanyScore(
    val siren: String,
    val score: Int,
    val verdict: ScoreVerdict,
    val reasons: List<SourcedReason>,
    val redFlags: List<String>,
    val targetService: String,
    val reviewConfirmed: Boolean,
    val reviewIssues: List<String>,
    val model: String,
    val reviewerModel: String?,
    val scoredAtEpochMillis: Long,
) {
    /** Shown in the swipe only if every gate agrees (spec 3.2 steps 5 to 7). */
    fun proposable(threshold: Int): Boolean = verdict == ScoreVerdict.KEEP && reviewConfirmed && score >= threshold
}

/** Why a proposed company was swiped left (spec 4.1). Used to suggest criteria changes (13.1). */
enum class DismissReason(val label: String) {
    SECTOR("Secteur pas pour moi"),
    TOO_FAR("Trop loin"),
    SIZE("Taille inadaptée"),
    KNOWN("Je connais déjà"),
    OTHER("Autre"),
}
