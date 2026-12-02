package io.github.lefsurgith.target.core.model.campaign

import io.github.lefsurgith.target.core.model.ExclusionType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Contract types. */
@Serializable
enum class ContractType(val label: String) {
    ALTERNANCE("Alternance"),
    STAGE("Stage"),
    CDI("CDI"),
    CDD("CDD"),
    INTERIM("Intérim"),
    FREELANCE("Freelance"),
}

/**
 * INSEE workforce bands ("tranche d'effectif salarié"), as returned by the company APIs.
 * [code] is the INSEE code, kept as is to filter API results without conversion.
 */
@Serializable
enum class EmployeeBand(val code: String, val label: String) {
    UNKNOWN("NN", "Effectif inconnu"),
    ZERO("00", "0 salarié"),
    B1_2("01", "1 ou 2 salariés"),
    B3_5("02", "3 à 5 salariés"),
    B6_9("03", "6 à 9 salariés"),
    B10_19("11", "10 à 19 salariés"),
    B20_49("12", "20 à 49 salariés"),
    B50_99("21", "50 à 99 salariés"),
    B100_199("22", "100 à 199 salariés"),
    B200_249("31", "200 à 249 salariés"),
    B250_499("32", "250 à 499 salariés"),
    B500_999("41", "500 à 999 salariés"),
    B1000_1999("42", "1 000 à 1 999 salariés"),
    B2000_4999("51", "2 000 à 4 999 salariés"),
    B5000_9999("52", "5 000 à 9 999 salariés"),
    B10000_PLUS("53", "10 000 salariés et plus"),
    ;

    companion object {
        fun fromCode(code: String?): EmployeeBand? = entries.firstOrNull { it.code == code }

        /**
         * Default selection: every band with at least one employee. "Unknown" and "0 employee" are left
         * out: a spontaneous application needs someone to read it (DECISIONS.md D-024).
         */
        val DEFAULT: Set<EmployeeBand> = entries.toSet() - UNKNOWN - ZERO
    }
}

/** Legal nature of the organization. */
@Serializable
enum class OrgKind(val label: String) {
    PRIVATE("Privé"),
    PUBLIC("Public"),
    ASSOCIATION("Associatif"),
}

/** Bonus signals that raise a score, never filter. */
@Serializable
enum class BonusSignal(val label: String) {
    ACTIVE_OFFERS("Offres actives dans le domaine"),
    GROWTH("Croissance"),
    RECENT_HIRING("Recrutements récents"),
}

/** A ROME job sheet, chosen through its own title or one of its job titles ("appellations"). */
@Serializable
data class RomeRef(
    val code: String,
    /** What the user picked: the sheet title or a more specific job title. */
    val label: String,
)

@Serializable
enum class NafLevel { SECTION, DIVISION, SUBCLASS }

/** A NAF rev. 2 node. A section or a division includes every subclass below it. */
@Serializable
data class NafRef(
    val code: String,
    val label: String,
    val level: NafLevel,
    /** `true` when proposed by AI from free text and accepted by the user. */
    val fromAi: Boolean = false,
)

/** Where to look. Several zones can be combined; a company in any of them qualifies. */
@Serializable
sealed interface Zone {
    val label: String

    @Serializable
    @SerialName("radius")
    data class Radius(
        val city: String,
        val inseeCode: String,
        val postalCode: String,
        val latitude: Double,
        val longitude: Double,
        val radiusKm: Int,
    ) : Zone {
        override val label: String get() = "$city ($postalCode) + $radiusKm km"
    }

    @Serializable
    @SerialName("department")
    data class Department(val code: String, val name: String) : Zone {
        override val label: String get() = "$name ($code)"
    }

    @Serializable
    @SerialName("region")
    data class Region(val code: String, val name: String) : Zone {
        override val label: String get() = name
    }

    @Serializable
    @SerialName("france")
    data object France : Zone {
        override val label: String get() = "Toute la France"
    }
}

/** Campaign-level exclusion. Global ones, such as opt-outs, live in the exclusion table. */
@Serializable
data class CampaignExclusion(
    val type: ExclusionType,
    /** Normalized value: SIREN digits, NAF code, lowercase keyword or city name. */
    val value: String,
)

@Serializable
data class CampaignCriteria(
    val contracts: Set<ContractType> = emptySet(),
    /** Free text, e.g. "3 semaines en entreprise / 1 semaine à l'école". Only for alternance. */
    val alternanceRhythm: String = "",
    /** ISO-8601 date (yyyy-MM-dd), [IMMEDIATE_START] for "dès maintenant", or empty. */
    val startDate: String = "",
    val durationMonths: Int? = null,
    val romeJobs: List<RomeRef> = emptyList(),
    /** Job titles typed by the user, outside the ROME list. */
    val freeJobTitles: List<String> = emptyList(),
    val sectors: List<NafRef> = emptyList(),
    /**
     * The job exists in any kind of organisation (IT, network, HR, accounting...): no sector
     * filter, the scorer judges whether the organisation needs the job in house. Sector
     * exclusions still apply.
     */
    val allSectors: Boolean = false,
    /** Sector descriptions typed by the user, kept even after AI mapping. */
    val freeSectorText: String = "",
    val zones: List<Zone> = emptyList(),
    val sizes: Set<EmployeeBand> = EmployeeBand.DEFAULT,
    val orgKinds: Set<OrgKind> = setOf(OrgKind.PRIVATE),
    val exclusions: List<CampaignExclusion> = emptyList(),
    val bonusSignals: Set<BonusSignal> = BonusSignal.entries.toSet(),
)

/** Value of [CampaignCriteria.startDate] for an immediate availability. */
const val IMMEDIATE_START = "immediate"

val CampaignCriteria.startsImmediately: Boolean get() = startDate == IMMEDIATE_START

/** Start as written in letters and prompts: "dès maintenant" or "septembre 2026"; null when not given. */
fun CampaignCriteria.startText(): String? = when {
    startsImmediately -> "dès maintenant (disponibilité immédiate)"

    startDate.isBlank() -> null

    else -> runCatching {
        java.time.LocalDate.parse(startDate)
            .format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.FRENCH))
    }.getOrNull()
}
