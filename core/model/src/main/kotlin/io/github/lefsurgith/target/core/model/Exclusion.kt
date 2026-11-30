package io.github.lefsurgith.target.core.model

import kotlinx.serialization.Serializable

/** What an [Exclusion] matches against (spec 2.3, "Exclusions"). */
@Serializable
enum class ExclusionType {
    /** A single company, by SIREN. */
    COMPANY,

    /** A whole group (holding or shared directors), by the parent SIREN or group name. */
    GROUP,

    /** A NAF rev. 2 code or code prefix. */
    NAF,

    /** A keyword matched against the legal name and collected excerpts. */
    KEYWORD,

    /** A city, matched on INSEE code or normalized name. */
    CITY,
}

/** Why an exclusion exists. Opt-outs are permanent by law (spec 10). */
@Serializable
enum class ExclusionReason {
    USER,
    OPT_OUT,
    BOUNCE,
}

/**
 * A hard filter entry. Excluded companies are never proposed nor contacted.
 *
 * @property permanent permanent exclusions survive campaign deletion and data purges.
 */
@Serializable
data class Exclusion(
    val id: Long = 0,
    val type: ExclusionType,
    val value: String,
    val reason: ExclusionReason,
    val permanent: Boolean,
    val note: String? = null,
    val createdAtEpochMillis: Long,
)
