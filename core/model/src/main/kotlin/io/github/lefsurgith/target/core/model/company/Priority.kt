package io.github.lefsurgith.target.core.model.company

import io.github.lefsurgith.target.core.model.campaign.EmployeeBand

/**
 * Free ranking before any AI, from 0 to 100: which companies are the best targets for the job.
 * First the fit between the job and the company's activity (an IT services firm for a network
 * administrator), then closeness, then size (bigger organisations more often have in-house teams
 * and take apprentices), then a hiring signal. The AI scores the companies in this order, 100 at
 * a time.
 */
object Priority {
    private const val AFFINITY_WEIGHT = 40.0
    private const val DISTANCE_WEIGHT = 30.0
    private const val SIZE_WEIGHT = 20.0
    private const val SIGNAL_WEIGHT = 10.0

    /** For an apprenticeship, a company known to take apprentices counts much more. */
    private val ALTERNANCE_WEIGHTS = doubleArrayOf(35.0, 25.0, 15.0, 25.0)

    /** Size scale from 10 employees (0) to 10,000 and more (1); unknown or tiny counts as 0. */
    private val sizeOrder = listOf(
        EmployeeBand.B10_19, EmployeeBand.B20_49, EmployeeBand.B50_99, EmployeeBand.B100_199,
        EmployeeBand.B200_249, EmployeeBand.B250_499, EmployeeBand.B500_999, EmployeeBand.B1000_1999,
        EmployeeBand.B2000_4999, EmployeeBand.B5000_9999, EmployeeBand.B10000_PLUS,
    )

    /**
     * @param affinity 0 to 1: how much the company's activity employs the job (see JobProfile).
     * @param alternance the search is for an apprenticeship: hiring signals (apprentice recruiters
     * from La bonne alternance) weigh more.
     */
    fun of(
        sizeBand: String?,
        distanceKm: Double?,
        maxDistanceKm: Double?,
        hiringSignals: Int,
        affinity: Double = 0.0,
        alternance: Boolean = false,
    ): Int {
        val band = EmployeeBand.fromCode(sizeBand)
        val size = sizeOrder.indexOf(band).takeIf { it >= 0 }?.let { (it + 1).toDouble() / sizeOrder.size } ?: 0.0
        val signal = when {
            hiringSignals >= 2 -> 1.0
            hiringSignals == 1 -> 0.7
            else -> 0.0
        }
        val closeness = if (distanceKm == null || maxDistanceKm == null || maxDistanceKm <= 0) {
            0.5
        } else {
            (1.0 - distanceKm / maxDistanceKm).coerceIn(0.0, 1.0)
        }
        val w = if (alternance) {
            ALTERNANCE_WEIGHTS
        } else {
            doubleArrayOf(AFFINITY_WEIGHT, DISTANCE_WEIGHT, SIZE_WEIGHT, SIGNAL_WEIGHT)
        }
        return (affinity.coerceIn(0.0, 1.0) * w[0] + closeness * w[1] + size * w[2] + signal * w[3])
            .toInt()
            .coerceIn(0, 100)
    }
}
