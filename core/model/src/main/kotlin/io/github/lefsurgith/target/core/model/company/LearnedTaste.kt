package io.github.lefsurgith.target.core.model.company

/**
 * What the user's own choices teach the ranking, per NAF division: activities often turned down
 * sink, activities that answered with interest rise. Never excludes anything by itself.
 */
class LearnedTaste(dismissedNafs: List<String?>, welcomingNafs: List<String>) {
    private val refused: Map<String, Int> = dismissedNafs.mapNotNull { it?.take(2) }.groupingBy { it }.eachCount()
    private val welcomed: Map<String, Int> = welcomingNafs.map { it.take(2) }.groupingBy { it }.eachCount()

    /** Multiplies the job fit: from 0.4 (often refused) to 1.3 (answers came from there). */
    fun factor(naf: String?): Double {
        val division = naf?.take(2) ?: return 1.0
        val down = (refused[division] ?: 0).coerceAtMost(MAX_STEPS) * REFUSAL_STEP
        val up = (welcomed[division] ?: 0).coerceAtMost(MAX_STEPS) * WELCOME_STEP
        return (1.0 - down + up).coerceIn(MIN_FACTOR, MAX_FACTOR)
    }

    private companion object {
        const val REFUSAL_STEP = 0.1
        const val WELCOME_STEP = 0.1
        const val MAX_STEPS = 6
        const val MIN_FACTOR = 0.4
        const val MAX_FACTOR = 1.3
    }
}
