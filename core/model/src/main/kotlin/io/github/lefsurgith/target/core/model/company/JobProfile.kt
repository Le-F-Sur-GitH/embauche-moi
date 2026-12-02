package io.github.lefsurgith.target.core.model.company

import io.github.lefsurgith.target.core.model.campaign.EmployeeBand
import kotlinx.serialization.Serializable

/**
 * Where a job can really be done: the employers that make sense for it. Built once per search by
 * the AI from the job titles, then applied to every company without any further AI call.
 *
 * Example for a network infrastructure apprentice: IT services and telecoms are the core (the job
 * is their business, from 10 employees); hospitals, casinos, banks, local authorities and head
 * offices host it in-house (from about 100 employees); local shops and restaurants never do,
 * unless they are very large groups.
 */
@Serializable
data class JobProfile(
    /** NAF divisions (2 digits) whose business is this job. */
    val coreDivisions: Set<String>,
    /** Smallest size band where a core company can take this job on. */
    val coreMinBand: String,
    /** NAF divisions that typically run this job in-house when big enough. */
    val hostDivisions: Set<String>,
    /** Smallest size band where any other organisation has this job in-house. */
    val hostMinBand: String,
    /** NAF divisions where this job practically does not exist. */
    val excludedDivisions: Set<String>,
    /** From this size, even an excluded activity has the job (group head office, large chain). */
    val excludedMinBand: String = EmployeeBand.B500_999.code,
) {
    enum class Fit { CORE, HOST, OTHER, EXCLUDED }

    fun fit(naf: String?): Fit {
        val division = naf?.trim()?.take(2) ?: return Fit.OTHER
        return when (division) {
            in coreDivisions -> Fit.CORE
            in excludedDivisions -> Fit.EXCLUDED
            in hostDivisions -> Fit.HOST
            else -> Fit.OTHER
        }
    }

    /** Can this company plausibly employ someone in this job? Unknown size passes only for the core. */
    fun feasible(naf: String?, sizeBand: String?): Boolean = when (fit(naf)) {
        Fit.CORE -> sizeBand == null || sizeBand == EmployeeBand.UNKNOWN.code || atLeast(sizeBand, coreMinBand)
        Fit.HOST, Fit.OTHER -> atLeast(sizeBand, hostMinBand)
        Fit.EXCLUDED -> atLeast(sizeBand, excludedMinBand)
    }

    /** 0 to 1, for the ranking: the job's own trade first, then its usual in-house hosts. */
    fun affinity(naf: String?): Double = when (fit(naf)) {
        Fit.CORE -> 1.0
        Fit.HOST -> 0.75
        Fit.OTHER -> 0.45
        Fit.EXCLUDED -> 0.1
    }

    companion object {
        private val order = EmployeeBand.entries.filter { it != EmployeeBand.UNKNOWN }.map { it.code }

        /** True when [band] is [min] or bigger; unknown sizes never are. */
        fun atLeast(band: String?, min: String): Boolean {
            val b = order.indexOf(band)
            val m = order.indexOf(min)
            return b >= 0 && (m < 0 || b >= m)
        }
    }
}
