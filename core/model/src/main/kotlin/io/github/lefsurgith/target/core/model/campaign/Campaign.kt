package io.github.lefsurgith.target.core.model.campaign

import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

@Serializable
enum class CampaignStatus(val label: String) {
    /** Being edited. Never searched. */
    DRAFT("Brouillon"),

    /** Complete and checked: can be searched (L3). */
    READY("Prête"),

    ARCHIVED("Archivée"),
}

/** Letter tones (spec 2.4). */
@Serializable
enum class LetterTone(val label: String) {
    PRO_SOBRE("Pro sobre"),
    DYNAMIQUE("Dynamique"),
    DIRECT("Direct et percutant"),
    CHALEUREUX("Chaleureux"),
}

/**
 * Scoring weights in percent (spec 3.3, sliders). Stored as entered; [normalized] makes them sum
 * to 100 so that moving one slider never silently changes the meaning of the others.
 */
@Serializable
data class ScoreWeights(
    val activity: Int = 35,
    val stack: Int = 20,
    val hiringSignal: Int = 15,
    val distance: Int = 10,
    val size: Int = 10,
    val dynamism: Int = 10,
) {
    val total: Int get() = activity + stack + hiringSignal + distance + size + dynamism

    fun normalized(): ScoreWeights {
        val sum = total
        if (sum == 0 || sum == 100) return this
        fun n(v: Int) = (v * 100.0 / sum).roundToInt()
        val draft = ScoreWeights(n(activity), n(stack), n(hiringSignal), n(distance), n(size), n(dynamism))
        // Rounding drift goes to the main criterion so the total is exactly 100.
        return draft.copy(activity = draft.activity + (100 - draft.total))
    }
}

@Serializable
data class Campaign(
    val id: Long = 0,
    val name: String,
    val status: CampaignStatus = CampaignStatus.DRAFT,
    val criteria: CampaignCriteria = CampaignCriteria(),
    val weights: ScoreWeights = ScoreWeights(),
    /** Companies scoring below never reach the swipe (spec 3.2, default 70). */
    val threshold: Int = DEFAULT_THRESHOLD,
    val tones: Set<LetterTone> = setOf(LetterTone.PRO_SOBRE),
    /** CV attached and used for letters; `null` means the default CV. */
    val cvId: Long? = null,
    /** One application per SIREN per period (spec O5, default 6 months). */
    val reapplyAfterMonths: Int = DEFAULT_REAPPLY_MONTHS,
    /** AI spending cap for this campaign, in USD of known prices (spec 3.4). */
    val aiBudgetUsd: Double = DEFAULT_AI_BUDGET_USD,
    val createdAtEpochMillis: Long = 0,
    val updatedAtEpochMillis: Long = 0,
) {
    companion object {
        const val DEFAULT_THRESHOLD = 70
        const val MIN_THRESHOLD = 50
        const val DEFAULT_REAPPLY_MONTHS = 6
        const val DEFAULT_AI_BUDGET_USD = 5.0

        /** The official radius search (`near_point`) is capped at 50 km (DECISIONS.md D-031). */
        const val MAX_RADIUS_KM = 50
    }
}
